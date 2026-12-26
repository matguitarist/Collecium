import ColleciumKit
import Foundation
import Observation

/// What the window shows, and what the person chose to see of it.
@Observable
final class LibraryModel {
    enum Place: Hashable {
        case collection, wishlist, review, books, movies
        /// By its catalog name, empty for what has none.
        case platform(String)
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

    var place = Place.collection { didSet { if place != oldValue { text = "" } } }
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
        reload()
    }

    func reload() {
        shelf = (try? library.shelf()) ?? []
        search = ShelfSearch(shelf)
        platforms = Dictionary(grouping: shelf.filter { $0.status == .owned && $0.kind != .book && $0.kind != .movie }) { $0.platform ?? "" }
            .map { (name: $0, count: $1.count) }.sorted { ($1.count, $0.name) < ($0.count, $1.name) }
        if !shelf.contains(where: { $0.id == selected }) { selected = nil }
        if case .platform(let name) = place, !platforms.contains(where: { $0.name == name }) { place = .collection }
        if place == .books, !hasBooks { place = .collection }
        if place == .movies, !hasMovies { place = .collection }
    }

    var hasBooks: Bool { count(.books) > 0 }
    var hasMovies: Bool { count(.movies) > 0 }

    func count(_ place: Place) -> Int { shelf.count { isIn(place, $0) } }

    private func isIn(_ place: Place, _ copy: ShelfCopy) -> Bool {
        switch place {
        case .collection: copy.status == .owned
        case .wishlist: copy.status == .wanted
        case .review: copy.isToReview
        case .platform(let name): copy.status == .owned && copy.kind != .book && copy.kind != .movie && (copy.platform ?? "") == name
        case .books: copy.status == .owned && copy.kind == .book
        case .movies: copy.status == .owned && copy.kind == .movie
        }
    }

    /// The place's copies, as searched, filtered and sorted.
    var shown: [ShelfCopy] {
        let found = (text.isEmpty ? shelf : search.find(text)).filter { isIn(place, $0) && (kind == nil || $0.kind == kind) }
        return look == .list ? (tableOrder.isEmpty ? found : found.sorted(using: tableOrder)) : sort.of(found)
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
