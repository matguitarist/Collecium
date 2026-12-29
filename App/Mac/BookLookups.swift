import ColleciumKit
import FileKit
import Foundation
import Observation

/// Fills in what books lack, one by one, and looks up again the ones the person asks for.
@Observable
final class BookLookups {
    enum Answer { case updated, same, nothing, noAuthor, offline }

    /// What's known of a book. Nil in a test, which never goes online.
    @ObservationIgnored var find: (@Sendable (IncompleteBook, String) async throws -> BookFacts)?
    /// Multiple matching editions/covers for the person to choose from.
    @ObservationIgnored var findCandidates: (@Sendable (IncompleteBook, String) async throws -> [BookCandidate])?
    @ObservationIgnored var onChange: () -> Void = {}

    private(set) var details = BookDetails()
    /// When the person asked for all the books, until each was asked about. Goes on the next time Collecium opens.
    private(set) var askedAt: Date? { didSet { defaults?.set(askedAt, forKey: "booksAskedAt") } }
    /// Open Library couldn't be reached: tried again a minute later.
    private(set) var isWaiting = false
    /// The items being looked up one by one, and what came of the last ones.
    private(set) var running: Set<String> = []
    private(set) var answers: [String: Answer] = [:]

    private let library: Library
    private let defaults: UserDefaults?
    private let keychain: Keychain
    /// Optional Google Books API key stored in the Keychain.
    private(set) var googleBooksKey: String
    @ObservationIgnored private var filling: Task<Void, Never>?
    @ObservationIgnored private var retrying: Task<Void, Never>?
    @ObservationIgnored private var restsUntil = Date.distantPast
    @ObservationIgnored private var tries = 0

    init(library: Library, defaults: UserDefaults?, keychain: Keychain = Keychain.forCurrentRun(service: "\(Bundle.main.bundleIdentifier ?? "Collecium").books", label: "Collecium Books", accessible: .afterFirstUnlockThisDeviceOnly)) {
        self.library = library
        self.defaults = defaults
        self.keychain = keychain
        googleBooksKey = keychain.string(for: "googleBooksKey") ?? ""
        askedAt = defaults?.object(forKey: "booksAskedAt") as? Date
    }

    func saveGoogleBooksKey(_ value: String) {
        let trimmed = value.trimmingCharacters(in: .whitespacesAndNewlines)
        try? keychain.set(trimmed.isEmpty ? nil : trimmed, for: "googleBooksKey")
        googleBooksKey = trimmed
    }

    private var language: String { Bundle.main.preferredLocalizations.first?.prefix(2) == "fr" ? "fr" : "en" }

    private func read() { details = (try? library.bookDetails(since: askedAt)) ?? BookDetails() }

    /// The next book to ask about, and whether what's found replaces what's there. What nobody knew is asked again a month later.
    private func next(without failed: Set<String>) -> (book: IncompleteBook, replaces: Bool)? {
        if let askedAt, let book = (try? library.booksToRefresh(since: askedAt))?.first(where: { !failed.contains($0.id) }) { return (book, true) }
        return (try? library.booksToComplete(since: .now - 30 * 24 * 3600))?.first { !failed.contains($0.id) }.map { ($0, false) }
    }

    func fill() {
        read()
        guard let find, filling == nil, restsUntil < .now else { return }
        guard next(without: []) != nil else { return askedAt = nil }
        isWaiting = false
        filling = Task {
            // One that can't be read doesn't hold up the others. Several in a row, and it's the network.
            var failed: Set<String> = [], inARow = 0
            // Read again each time: books are added meanwhile, and the person can stop it.
            while inARow < 3, let (book, replaces) = next(without: failed) {
                do {
                    let hasChanged = try library.complete(book, with: try await find(book, language), replaces: replaces)
                    inARow = 0
                    if hasChanged { onChange() } else { read() }
                } catch {
                    failed.insert(book.id)
                    inARow += 1
                }
            }
            filling = nil
            // The last ones may only have met a bad connection, but one that never answers isn't waited for forever.
            if inARow == 0 || (inARow < 3 && tries >= 3) { askedAt = nil }
            tries = askedAt == nil ? 0 : tries + 1
            if !failed.isEmpty { rest() }
            read()
        }
    }

    private func rest() {
        restsUntil = .now + 60
        guard askedAt != nil else { return }
        isWaiting = true
        retrying = Task {
            try? await Task.sleep(for: .seconds(61))
            if !Task.isCancelled { fill() }
        }
    }

    /// Every book, now: one waiting to try again doesn't hold it up.
    func startAll() {
        retrying?.cancel()
        restsUntil = .distantPast
        tries = 0
        askedAt = .now
        fill()
    }

    /// What was found stays.
    func stopAll() {
        retrying?.cancel()
        askedAt = nil
        isWaiting = false
        read()
    }

    /// One book, now. What's found replaces what was there, but never a cover.
    func lookUp(_ item: String, undo: UndoManager?) async {
        guard !running.contains(item), let book = try? library.book(item) else { return }
        guard book.canBeFound else { return say(.noAuthor, item) }
        guard let find else { return say(.offline, item) }
        running.insert(item)
        answers[item] = nil
        defer { running.remove(item) }
        do {
            let facts = try await find(book, language)
            let before = try library.item(item).map { BookFacts(pages: $0.pages, genres: $0.genres, summary: $0.summary, cover: $0.cover) }
            guard try library.complete(book, with: facts, replaces: true) else { return say(facts == BookFacts() ? .nothing : .same, item) }
            if let before { offer(before, item, undo) }
            onChange()
            say(.updated, item)
        } catch {
            say(.offline, item)
        }
    }

    /// Matching editions and covers for the person to choose from.
    func candidates(for item: String) async throws -> [BookCandidate] {
        guard let findCandidates, let book = try? library.book(item) else { return [] }
        return try await findCandidates(book, language)
    }

    /// Applies a chosen edition's details and/or cover.
    func apply(_ candidate: BookCandidate, to item: String, coverOnly: Bool, model: LibraryModel, undo: UndoManager?) {
        if coverOnly {
            if let cover = candidate.cover { model.setCover(item, to: cover, undo: undo) }
            return
        }
        guard let book = try? library.book(item) else { return }
        let before = try? library.item(item).map { BookFacts(pages: $0.pages, genres: $0.genres, summary: $0.summary, cover: $0.cover) }
        let changed = (try? library.complete(book, with: candidate.facts, replaces: true)) ?? false
        if changed, let before { offer(before, item, undo) }
        if let cover = candidate.cover { model.setCover(item, to: cover, undo: undo) }
        if changed { onChange() }
    }

    private func say(_ answer: Answer, _ item: String) {
        answers[item] = answer
        Task {
            try? await Task.sleep(for: .seconds(8))
            answers[item] = nil
        }
    }

    private func offer(_ facts: BookFacts, _ item: String, _ undo: UndoManager?) {
        undo?.registerUndo(withTarget: self) { books in
            guard let now = try? books.library.item(item), (try? books.library.setFacts(item, facts)) != nil else { return }
            books.offer(BookFacts(pages: now.pages, genres: now.genres, summary: now.summary, cover: now.cover), item, undo)
            books.onChange()
        }
        undo?.setActionName(String(localized: "Look Up Again"))
    }
}
