import ColleciumKit
import Foundation
import Observation
import SyncKit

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

    /// What the Add sheet is for.
    struct Adding: Identifiable {
        let id = UUID()
        let kind: ItemKind
        var platform: String?
        /// Already typed.
        var text = ""
    }

    enum Trouble: Identifiable {
        case notABackup, tooNew, notRestored, notSaved, notDeleted, notAPicture
        var id: Self { self }
    }

    let library: Library
    let covers: Covers
    let sync: SyncKeeper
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
    var adding: Adding?
    /// A backup on its way to a file.
    var saving: BackupFile?
    /// Collections started here that may have nothing yet, by their saved name.
    private var started: Set<String> { didSet { defaults?.set(started.sorted(), forKey: "startedCollections") } }
    /// The disc or tape of the last movie added: a shelf is mostly of one.
    var movieFormat: String { didSet { defaults?.set(movieFormat, forKey: "movieFormat") } }
    /// Finds books and movies online. A test's are made up.
    @ObservationIgnored var find: @Sendable (ItemKind, String, String) async throws -> [NewItem] = { try await Online.search($0, $1, language: $2) }

    /// What's known of a book. Nil in a test, which never goes online.
    @ObservationIgnored var facts: (@Sendable (IncompleteBook, String) async throws -> BookFacts)?
    @ObservationIgnored private var completing: Task<Void, Never>?
    @ObservationIgnored private var restsUntil = Date.distantPast

    /// Without `defaults`, nothing is remembered: a test's choices aren't the person's.
    init(library: Library, covers: Covers, sync: SyncKeeper, safety: URL, defaults: UserDefaults?) {
        self.library = library
        self.covers = covers
        self.sync = sync
        self.safety = safety
        self.defaults = defaults
        sort = defaults?.string(forKey: "shelfSort").flatMap(ShelfSort.init) ?? .title
        look = defaults?.string(forKey: "look").flatMap(Look.init) ?? .covers
        started = Set(defaults?.stringArray(forKey: "startedCollections") ?? [])
        movieFormat = defaults?.string(forKey: "movieFormat") ?? "DVD"
        if let name = defaults?.string(forKey: "collection"), let last = Place.collections.first(where: { $0.savedName == name }) { place = last }
        reload()
        sync.onArrival = { [weak self] in self?.reload() }
    }

    func reload() {
        shelf = (try? library.shelf()) ?? []
        search = ShelfSearch(shelf)
        platforms = Dictionary(grouping: shelf.filter { $0.status == .owned && $0.kind != .book && $0.kind != .movie }) { $0.platform ?? "" }
            .map { (name: $0, count: $1.count) }.sorted { ($1.count, $0.name) < ($0.count, $1.name) }
        if !shelf.contains(where: { $0.id == selected }) { selected = nil }
        if case .platform(let name) = place, !platforms.contains(where: { $0.name == name }) { place = home }
        if Place.collections.contains(place), !collections.contains(place) { place = home }
        completeBooks()
    }

    /// Fills in the books that lack a description, their pages, genres or a cover, one by one. What nobody knew is asked
    /// again a month later; without a network, a minute later at the soonest.
    func completeBooks() {
        guard let facts, completing == nil, restsUntil < .now, !waitingBooks.isEmpty else { return }
        completing = Task {
            let language = Bundle.main.preferredLocalizations.first?.prefix(2) == "fr" ? "fr" : "en"
            // One that can't be read doesn't hold up the others. Several in a row, and it's the network.
            var failed: Set<String> = [], inARow = 0
            // Read again each time: books are added meanwhile.
            while inARow < 3, let book = waitingBooks.first(where: { !failed.contains($0.id) }) {
                do {
                    let hasChanged = try library.complete(book, with: try await facts(book, language))
                    inARow = 0
                    guard hasChanged else { continue }
                    reload()
                    sync.changed()
                } catch {
                    failed.insert(book.id)
                    inARow += 1
                }
            }
            if !failed.isEmpty { restsUntil = .now + 60 }
            completing = nil
        }
    }

    private var waitingBooks: [IncompleteBook] { (try? library.booksToComplete(since: .now - 30 * 24 * 3600)) ?? [] }

    /// The collections there are: with something in them, or started here.
    var collections: [Place] { Place.collections.filter { count($0) > 0 || started.contains($0.savedName ?? "") } }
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

    // MARK: Collections

    /// A new collection, on screen at once, or the one there already is of that type.
    func start(_ collection: Place) {
        if let name = collection.savedName { started.insert(name) }
        place = collection
    }

    /// Only while it's empty: nothing owned goes with it.
    func canRemove(_ collection: Place) -> Bool { collections.contains(collection) && count(collection) == 0 }

    func remove(_ collection: Place) {
        guard canRemove(collection), let name = collection.savedName else { return }
        started.remove(name)
        if place == collection { place = home }
    }

    // MARK: Adding

    /// Something is added to the collection on screen, or to its platform.
    var canAdd: Bool {
        if case .platform = place { return true }
        return collections.contains(place)
    }

    func startAdding() {
        guard canAdd else { return }
        switch place {
        case .books: adding = Adding(kind: .book)
        case .movies: adding = Adding(kind: .movie)
        case .platform(let name): adding = Adding(kind: .game, platform: name.isEmpty ? nil : name)
        default: adding = Adding(kind: .game)
        }
    }

    /// False when it was already here: nothing is added twice. The copy is chosen either way.
    func add(_ new: NewItem, isByHand: Bool, undo: UndoManager?) throws -> Bool {
        let country = Locale.current.region.flatMap { Locale(identifier: "en").localizedString(forRegionCode: $0.identifier) }
        let added = try library.add(new, isByHand: isByHand, country: country)
        text = ""
        kind = nil
        reload()
        if added.isNew { sync.changed() }
        selected = added.copy
        if added.isNew, let undo { offerDeleted(true, added.copy, String(localized: "Add"), undo) }
        return added.isNew
    }

    func delete(_ copy: String, undo: UndoManager?) {
        guard setDeleted(copy, true) else { return }
        if let undo { offerDeleted(false, copy, String(localized: "Delete"), undo) }
    }

    private func setDeleted(_ copy: String, _ isDeleted: Bool) -> Bool {
        do {
            try library.setDeleted(copy, isDeleted)
            reload()
            sync.changed()
            return true
        } catch {
            trouble = .notDeleted
            return false
        }
    }

    private func offerDeleted(_ isDeleted: Bool, _ copy: String, _ name: String, _ undo: UndoManager) {
        undo.registerUndo(withTarget: self) { model in
            if model.setDeleted(copy, isDeleted) { model.offerDeleted(!isDeleted, copy, name, undo) }
        }
        undo.setActionName(name)
    }

    // MARK: Covers

    /// The person's own picture for an item, from a file, the pasteboard or the web.
    func setCover(_ item: String, picture: Data?, undo: UndoManager?) async {
        guard let picture, let name = try? await covers.keep(picture) else { return trouble = .notAPicture }
        setCover(item, to: name, undo: undo)
    }

    func setCover(_ item: String, to name: String?, undo: UndoManager?) {
        do {
            let before = try library.item(item)?.cover
            try library.setCover(item, name)
            reload()
            sync.changed()
            undo?.registerUndo(withTarget: self) { $0.setCover(item, to: before, undo: undo) }
            undo?.setActionName(String(localized: "Change Cover"))
        } catch {
            trouble = .notDeleted
        }
    }

    // MARK: Backups

    /// The same file as the phone's, which the phone can restore.
    func save() async {
        do { saving = BackupFile(data: try await covers.withPhotos(try library.backup()).data()) } catch { trouble = .notSaved }
    }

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
        sync.changed()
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
