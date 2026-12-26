#if DEBUG
import AppTestKit
import ColleciumKit
import SwiftUI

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

            await restoring(model)
        }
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
