#if DEBUG
import AppTestKit
import ColleciumKit
import FileKit
import PictureKit
import SwiftUI
import SyncKit

/// The window's own checks, on made-up data: tools/selftest.sh.
extension SelfTest {
    static func runIfRequested(model: LibraryModel) {
        run(refusal: "set APP_STORE to a file in /tmp so the test never touches a real library") {
            check("the library opens", model.shelf.count == 22, "\(model.shelf.count) copies")
            check("the games leave out the wishlist, the books and the movies", model.place == .games && model.shown.count == 18 && model.count(.wishlist) == 2, "\(model.shown.count) shown")

            model.text = "lantern"
            check("search finds by a word", model.shown.map(\.title) == ["Amber Lantern"], "\(model.shown.map(\.title))")
            model.text = "ana ble"
            check("search finds a book by its author, from the games", model.shown.map(\.title) == ["Ochre Citadel"], "\(model.shown.map(\.title))")
            model.text = "qu"
            check("and says which collection each is in", model.groups.map(\.place) == [.games, .movies], "\(model.groups.map(\.place))")
            model.text = ""
            model.place = .books
            check("the books have their own page", model.shown.map(\.title) == ["Ochre Citadel"], "\(model.shown.map(\.title))")
            model.place = .movies
            check("and the movies theirs", model.shown.map(\.title) == ["Umber Quarry"], "\(model.shown.map(\.title))")
            model.kind = nil
            model.place = .games
            model.kind = .console
            model.place = .movies
            check("a kind the movies don't have isn't kept", model.kind == nil && model.shown.count == 1)
            model.place = .games

            // Each way of each column, with what isn't known last.
            model.look = .list
            let columns: [(String, KeyPathComparator<ShelfCopy>, (ShelfCopy) -> Bool)] = [
                ("title", KeyPathComparator(\.title, comparator: .localizedStandard), { _ in true }),
                ("platform or author", KeyPathComparator(\.origin, comparator: UnknownLast<String>()), { $0.origin != nil }),
                ("completeness", KeyPathComparator(\.completenessRank, comparator: UnknownLast<Int>()), { $0.completeness != nil }),
                ("added", KeyPathComparator(\.addedOn, comparator: UnknownLast<Day>()), { $0.addedOn != nil }),
                ("paid", KeyPathComparator(\.paid, comparator: MoneyOrder(model.shelf.compactMap(\.paid))), { $0.paid != nil }),
                ("value", KeyPathComparator(\.value, comparator: MoneyOrder(model.shelf.compactMap(\.value))), { $0.value != nil }),
            ]
            for (name, comparator, isKnown) in columns {
                model.tableOrder = [comparator]
                let up = model.shown
                var backwards = comparator
                backwards.order = .reverse
                model.tableOrder = [backwards]
                let down = model.shown
                let known = up.filter(isKnown).count
                check("the list sorts by \(name)", up.map(\.id) != down.map(\.id) && up.prefix(known).allSatisfy(isKnown) && down.prefix(known).allSatisfy(isKnown))
            }
            model.tableOrder = []
            model.look = .covers

            await check("the window is open", within: .seconds(5)) { NSApp.windows.contains(where: \.isVisible) }
            let press = NSEvent.keyEvent(with: .keyDown, location: .zero, modifierFlags: .command, timestamp: 0, windowNumber: 0, context: nil,
                                         characters: "f", charactersIgnoringModifiers: "f", isARepeat: false, keyCode: 3)
            check("⌘F is in the menu", press.map { NSApp.mainMenu?.performKeyEquivalent(with: $0) == true } ?? false)
            await check("⌘F goes to the search field", within: .seconds(3)) { NSApp.windows.contains { ($0.firstResponder as? NSTextView)?.isFieldEditor == true } }

            await adding(model)
            await covering(model)
            await describing(model)
            await syncing(model)
            await restoring(model)
        }
    }

    /// A device that syncs in a folder instead of Google Drive. Nothing goes online, or in the Keychain.
    static func keeper(_ store: LibrarySync, _ name: String, place: URL) -> SyncKeeper {
        let keychain = Keychain.inMemory(service: "SelfTest \(name)")
        let configuration = SyncKeeper.Configuration(app: "collecium", googleClient: nil, keychain: keychain, folder: place.appending(path: "Collecium-sync/\(name)"))
        let meeting = place.appending(path: "Collecium-sync/Drive")
        return SyncKeeper(configuration, store: store, google: GoogleAccount(clientID: "test", keychain: keychain)) { _ in SyncFileFolder(root: meeting) }
    }

    /// With a phone that has two books, one of them also here.
    private static func syncing(_ model: LibraryModel) async {
        let place = FileManager.default.temporaryDirectory.appending(path: "Collecium-self-\(UUID().uuidString)")
        defer { try? FileManager.default.removeItem(at: place) }
        do {
            let library = try Library(at: place.appending(path: "library.db"))
            let covers = Covers(folder: place, fetch: nil)
            _ = try library.add(NewItem(kind: .book, title: "ochre citadel", author: "Ana Blé"), isByHand: false)
            _ = try library.add(NewItem(kind: .book, title: "Willow Almanac", author: "Tom Quai"), isByHand: false)
            let phone = keeper(LibrarySync(library: library, covers: covers, safety: place.appending(path: "Before Sync.json")), "Phone", place: URL(filePath: "/tmp"))
            try await phone.startDrive()
            try await model.sync.startDrive()
            await check("the phone's books come here, and one on both isn't doubled", within: .seconds(5)) { model.shelf.count == 23 && model.count(.books) == 2 }
            await check("sync says it's up to date", within: .seconds(5)) { if case .upToDate = model.sync.status { true } else { false } }
            await phone.sync()
            let onPhone = try library.shelf().count
            check("and this collection goes to the phone", onPhone == 23, "\(onPhone) copies")
            model.delete(model.shelf.first { $0.title == "Willow Almanac" }?.id ?? "", undo: nil)
            for _ in 0..<16 where try library.shelf().count == 23 {
                try await Task.sleep(for: .milliseconds(500))
                await phone.sync()
            }
            let left = try library.shelf().count
            check("a copy deleted here goes from the phone, by itself", left == 22, "\(left) copies")
            phone.turnOff()
            model.sync.turnOff()
            check("turned off, everything stays", model.shelf.count == 22 && !model.sync.isOn)
        } catch {
            check("sync runs", false, "\(error)")
        }
    }

    /// Ends as it began: every step is undone.
    private static func adding(_ model: LibraryModel) async {
        let undo = UndoManager()
        undo.groupsByEvent = false
        func step(_ change: () -> Void) {
            undo.beginUndoGrouping()
            change()
            undo.endUndoGrouping()
        }
        model.place = .movies
        check("a collection with something in it can't be removed", !model.canRemove(.movies))
        step { model.delete("copy-20", undo: undo) }
        check("one left with nothing goes, and the games show", model.place == .games && !model.collections.contains(.movies), "\(model.place)")
        model.start(.movies)
        model.reload()
        check("a new collection is on screen, with nothing in it", model.place == .movies && model.collections == [.games, .books, .movies] && model.shown.isEmpty)
        model.remove(.movies)
        check("it can be removed while it's empty", model.place == .games && model.collections == [.games, .books])
        model.start(.movies)

        let press = NSEvent.keyEvent(with: .keyDown, location: .zero, modifierFlags: .command, timestamp: 0, windowNumber: 0, context: nil,
                                     characters: "n", charactersIgnoringModifiers: "n", isARepeat: false, keyCode: 45)
        check("⌘N is in the menu", press.map { NSApp.mainMenu?.performKeyEquivalent(with: $0) == true } ?? false)
        await check("⌘N opens the Add sheet for movies", within: .seconds(3)) { model.adding?.kind == .movie && NSApp.windows.contains { $0.attachedSheet != nil } }
        model.adding = nil
        await check("and it closes", within: .seconds(3)) { !NSApp.windows.contains { $0.attachedSheet != nil } }

        guard var movie = try? await model.find(.movie, "willow", "en").first else {
            check("a movie is found", false)
            return
        }
        movie.platform = "DVD"
        step { check("a movie found by its title is added", (try? model.add(movie, isByHand: false, undo: undo)) == true) }
        check("it's in the collection, and chosen", model.shown.map(\.title) == ["Willow Station"] && model.selected == model.shown.first?.id)
        check("the same one isn't added twice", (try? model.add(movie, isByHand: false, undo: undo)) == false && model.shown.count == 1)
        model.place = .platform("Nintendo Switch")
        let switchGames = model.shown.count
        step { _ = try? model.add(NewItem(kind: .game, title: "Tin Whistle", platform: "Nintendo Switch"), isByHand: true, undo: undo) }
        check("a game is added by hand, and isn't to review", model.shown.count == switchGames + 1 && model.shelf.first { $0.title == "Tin Whistle" }?.isToReview == false)
        undo.undo()
        check("⌘Z takes it back", model.shown.count == switchGames)
        undo.redo()
        check("⇧⌘Z adds it again", model.shown.count == switchGames + 1)
        for _ in 0..<3 { undo.undo() }
        check("all of it can be undone", model.shelf.count == 22 && model.shelf.contains { $0.id == "copy-20" }, "\(model.shelf.count) copies")
        model.place = .games
    }

    /// The one game with no cover gets another's picture, then is as it was.
    private static func covering(_ model: LibraryModel) async {
        let undo = UndoManager()
        guard let game = model.shelf.first(where: { $0.itemId == "item-5" }), let other = model.shelf.first(where: { $0.itemId == "item-0" })?.cover,
              let image = await model.covers.image(other, maxPixels: 300), let picture = Pictures.encode(image, as: .png) else { return _ = check("there is a game with no cover", false) }
        let board = NSPasteboard(name: .init("Collecium self-test"))
        board.clearContents()
        board.setData(picture, forType: .png)
        await model.setCover(game.itemId, picture: CoverEditor.pasted(board), undo: undo)
        let name = model.shelf.first { $0.id == game.id }?.cover ?? ""
        let shown = await model.covers.image(name, maxPixels: 80)
        check("a pasted picture becomes the cover", Covers.isPhoto(name) && shown != nil, name)
        undo.undo()
        check("⌘Z takes the picture off", model.shelf.first { $0.id == game.id }?.cover == nil)
        await model.setCover(game.itemId, picture: Data("a page".utf8), undo: undo)
        check("what isn't a picture is refused", model.trouble == .notAPicture && model.shelf.first { $0.id == game.id }?.cover == nil)
        model.trouble = nil
        board.releaseGlobally()
        let page = (try? model.library.item(game.itemId)).flatMap { $0 }.flatMap(CoverEditor.search)?.absoluteString ?? ""
        check("the web is searched for its title", page.hasPrefix("https://www.google.com/search?udm=2&q=Frozen%20Orchard"), page)
    }

    /// What a book lacks is filled in, and one that can't be read doesn't hold up the next. Ends as it began.
    private static func describing(_ model: LibraryModel) async {
        let undo = UndoManager()
        undo.groupsByEvent = false
        undo.beginUndoGrouping()
        for title in ["Willow Tides", "Broken Tides"] { _ = try? model.add(NewItem(kind: .book, title: title, author: "Tom Quai"), isByHand: true, undo: undo) }
        undo.endUndoGrouping()
        model.books.find = { book, _ in
            if book.title == "Broken Tides" { throw URLError(.cannotParseResponse) }
            return BookFacts(pages: 96, summary: "About \(book.title).")
        }
        model.books.fill()
        func summary() -> String? { model.shelf.first { $0.title == "Willow Tides" }.flatMap { try? model.library.item($0.itemId) }?.summary }
        await check("a book gets its description, past one that can't be read", within: .seconds(3)) { summary() == "About Willow Tides." }
        // Asked for again: what's found replaces it, and ⌘Z puts it back.
        guard let willow = model.shelf.first(where: { $0.title == "Willow Tides" })?.itemId else { return _ = check("the book is there", false) }
        let again = UndoManager()
        model.books.find = { book, _ in BookFacts(summary: "\(book.title), again.") }
        await model.books.lookUp(willow, undo: again)
        check("a book looked up again gets the new description, and keeps its pages", summary() == "Willow Tides, again." && model.books.answers[willow] == .updated && (try? model.library.item(willow))??.pages == 96)
        again.undo()
        check("⌘Z puts the old one back", summary() == "About Willow Tides.")
        let old = model.shelf.filter { $0.kind == .book }.map { ($0.itemId, try? model.library.item($0.itemId)) }
        model.books.startAll()
        await check("all the books are looked up, then it ends", within: .seconds(3)) { model.books.askedAt == nil && summary() == "Willow Tides, again." }
        model.books.find = nil
        for case (let id, let item??) in old { try? model.library.setFacts(id, BookFacts(pages: item.pages, genres: item.genres, summary: item.summary, cover: item.cover)) }
        undo.undo()
        check("and what was added is undone", model.shelf.count == 22, "\(model.shelf.count) copies")
    }

    /// With the file the Android tests check too: tools/selftest.sh says where it is.
    private static func restoring(_ model: LibraryModel) async {
        guard let path = ProcessInfo.processInfo.environment["APP_BACKUP"] else { return skip("restoring: set APP_BACKUP") }
        let undo = UndoManager()
        await model.open(URL(filePath: path))
        guard check("a backup from Android is read", model.opened?.backup.copies == 6), let backup = model.opened?.backup else { return }
        model.opened = nil
        await model.restore(backup, undo: undo)
        check("it replaces what was here", model.shelf.count == 6 && model.trouble == nil, "\(model.shelf.count) copies")
        let photo = model.shelf.compactMap(\.cover).first ?? ""
        let picture = await model.covers.image(photo, maxPixels: 80)
        check("its photo shows", picture != nil, photo)
        undo.undo()
        await check("⌘Z brings back what was here", within: .seconds(5)) { model.shelf.count == 22 }
        undo.redo()
        await check("and ⇧⌘Z restores it again", within: .seconds(5)) { model.shelf.count == 6 }
        await model.open(URL(filePath: #filePath))
        check("another file is refused", model.opened == nil && model.trouble == .notABackup)
        model.trouble = nil
    }
}
#endif
