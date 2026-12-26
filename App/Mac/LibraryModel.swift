import ColleciumKit
import Foundation
import Observation

/// What the window shows, and what the person chose to see of it.
@Observable
final class LibraryModel {
    enum Place: Hashable {
        case games, books, movies, wishlist, review
        /// By its catalog name, empty for what has none.
        case platform(String)

        /// Everything owned of one type. They are never mixed in one list.
        static let collections: [Place] = [.games, .books, .movies]

        /// What's remembered of it. Only for a collection.
        var savedName: String? {
            switch self {
            case .games: "games"
            case .books: "books"
            case .movies: "movies"
            default: nil
            }
        }
    }

    /// Copies shown together, under the name of their place when a search looked in several.
    struct Group: Identifiable {
        let place: Place
        let copies: [ShelfCopy]
        var id: Place { place }
    }

    enum Look: String { case covers, list }

    /// A backup that was read, waiting for a yes.
    struct Opened: Identifiable {
        let id = UUID()
        let backup: Backup
    }

    enum Trouble: Identifiable {
        case notABackup, tooNew, notRestored
        var id: Self { self }
    }

    let library: Library
    let covers: Covers
    /// What was here before the last restore, in case the app is closed before Undo.
    private let safety: URL
    private let defaults: UserDefaults?

    private(set) var shelf: [ShelfCopy] = []
    private(set) var platforms: [(name: String, count: Int)] = []
    @ObservationIgnored private var search = ShelfSearch([])

    var place = Place.games {
        didSet {
            guard place != oldValue else { return }
            text = ""
            if let kind, !kinds.contains(kind) { self.kind = nil }
            if let name = place.savedName { defaults?.set(name, forKey: "collection") }
        }
    }
    var text = ""
    var kind: ItemKind?
    var sort: ShelfSort { didSet { defaults?.set(sort.rawValue, forKey: "shelfSort") } }
    var look: Look { didSet { defaults?.set(look.rawValue, forKey: "look") } }
    var tableOrder: [KeyPathComparator<ShelfCopy>] = []
    /// The chosen copy.
    var selected: String?
    var isInspecting = true
    var isSearching = false
    var isChoosing = false
    var opened: Opened?
    var trouble: Trouble?

    /// Without `defaults`, nothing is remembered: a test's choices aren't the person's.
    init(library: Library, covers: Covers, safety: URL, defaults: UserDefaults?) {
        self.library = library
        self.covers = covers
        self.safety = safety
        self.defaults = defaults
        sort = defaults?.string(forKey: "shelfSort").flatMap(ShelfSort.init) ?? .title
        look = defaults?.string(forKey: "look").flatMap(Look.init) ?? .covers
        if let name = defaults?.string(forKey: "collection"), let last = Place.collections.first(where: { $0.savedName == name }) { place = last }
        reload()
    }

    func reload() {
        shelf = (try? library.shelf()) ?? []
        search = ShelfSearch(shelf)
        platforms = Dictionary(grouping: shelf.filter { $0.status == .owned && $0.kind != .book && $0.kind != .movie }) { $0.platform ?? "" }
            .map { (name: $0, count: $1.count) }.sorted { ($1.count, $0.name) < ($0.count, $1.name) }
        if !shelf.contains(where: { $0.id == selected }) { selected = nil }
        if case .platform(let name) = place, !platforms.contains(where: { $0.name == name }) { place = home }
        if Place.collections.contains(place), count(place) == 0 { place = home }
    }

    /// The collections there are.
    var collections: [Place] { Place.collections.filter { count($0) > 0 } }
    private var home: Place { collections.first ?? .games }

    /// What the place can be filtered by. Books and movies are all of one kind.
    var kinds: [ItemKind] {
        switch place {
        case .books, .movies: []
        case .wishlist: [.game, .console, .accessory, .book, .movie]
        case .games, .review, .platform: [.game, .console, .accessory]
        }
    }

    var hasBooks: Bool { count(.books) > 0 }
    var hasMovies: Bool { count(.movies) > 0 }

    func count(_ place: Place) -> Int { shelf.count { isIn(place, $0) } }

    private func isIn(_ place: Place, _ copy: ShelfCopy) -> Bool {
        switch place {
        case .games: copy.status == .owned && copy.kind != .book && copy.kind != .movie
        case .wishlist: copy.status == .wanted
        case .review: copy.isToReview
        case .platform(let name): copy.status == .owned && copy.kind != .book && copy.kind != .movie && (copy.platform ?? "") == name
        case .books: copy.status == .owned && copy.kind == .book
        case .movies: copy.status == .owned && copy.kind == .movie
        }
    }

    /// From a collection, a search looks in all of them.
    var isSearchingAll: Bool { !text.isEmpty && Place.collections.contains(place) && collections.count > 1 }

    /// The place's copies, as searched, filtered and sorted. In a search of all the collections, the one on screen comes first.
    var groups: [Group] {
        let found = (text.isEmpty ? shelf : search.find(text)).filter { kind == nil || $0.kind == kind }
        let places = isSearchingAll ? [place] + collections.filter { $0 != place } : [place]
        return places.compactMap { place in
            let copies = found.filter { isIn(place, $0) }
            return copies.isEmpty ? nil : Group(place: place, copies: sorted(copies))
        }
    }

    var shown: [ShelfCopy] { groups.flatMap(\.copies) }

    private func sorted(_ copies: [ShelfCopy]) -> [ShelfCopy] {
        look == .list ? (tableOrder.isEmpty ? copies : copies.sorted(using: tableOrder)) : sort.of(copies)
    }

    // MARK: Backups

    func open(_ url: URL) async {
        let isOurs = url.startAccessingSecurityScopedResource()
        defer { if isOurs { url.stopAccessingSecurityScopedResource() } }
        do {
            let backup = try await Task.detached { try Backup(reading: Data(contentsOf: url)) }.value
            opened = Opened(backup: backup)
        } catch Backup.Failure.tooNew {
            trouble = .tooNew
        } catch {
            trouble = .notABackup
        }
    }

    /// All of it, or nothing changes. ⌘Z brings back what was here.
    func restore(_ backup: Backup, undo: UndoManager?) async {
        do {
            let before = await covers.withPhotos(try library.backup())
            if before.copies > 0 { try before.data().write(to: safety, options: .atomic) }
            try await replace(with: backup)
            if let undo { offer(before, insteadOf: backup, undo) }
        } catch {
            trouble = .notRestored
        }
    }

    private func replace(with backup: Backup) async throws {
        try await covers.keepPhotos(of: backup)
        try library.restore(backup)
        reload()
    }

    /// The way back is told before the work starts: told later, ⇧⌘Z wouldn't know it.
    private func offer(_ other: Backup, insteadOf now: Backup, _ undo: UndoManager) {
        undo.registerUndo(withTarget: self) { model in
            model.offer(now, insteadOf: other, undo)
            Task { do { try await model.replace(with: other) } catch { model.trouble = .notRestored } }
        }
        undo.setActionName(String(localized: "Restore Backup"))
    }
}
