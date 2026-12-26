import Foundation
import GRDB
import Testing
@testable import ColleciumKit

struct LibraryTests {
    /// Made by the Android app from shared/import/gameye.csv.
    @Test func aLibraryMadeOnAndroidOpens() throws {
        let file = Shared.scratch().appending(path: "library.db")
        try FileManager.default.createDirectory(at: file.deletingLastPathComponent(), withIntermediateDirectories: true)
        try FileManager.default.copyItem(at: Shared.folder.appending(path: "library/android.db"), to: file)
        let library = try Library(at: file)
        let shelf = try library.shelf()
        #expect(shelf.count == 6)
        #expect(shelf.first?.title == "Blue Controller")
        let lantern = try #require(shelf.first { $0.title.hasPrefix("The Lantern") })
        #expect(lantern.completeness == .new && lantern.paid == Money(4999, "CAD") && lantern.value == Money(7013, "CAD") && lantern.addedOn == Day("2024-07-23"))
        let item = try #require(try library.item(lantern.itemId))
        #expect(item.copies.count == 1 && item.values.count == 3 && item.publisher == "Tin Press")
    }

    @Test func anAndroidBackupComesBackTheSame() async throws {
        let folder = Shared.scratch()
        let backup = try Backup(reading: try Shared.data("library/backup.json"))
        #expect(backup.copies == 6 && backup.photos.count == 1)
        let library = try Library(at: folder.appending(path: "library.db"))
        let covers = Covers(folder: folder, fetch: nil)
        try await covers.keepPhotos(of: backup)
        try library.restore(backup)
        let again = await covers.withPhotos(try library.backup())
        #expect(again.tables == backup.tables)
        #expect(again.photos == backup.photos)
        #expect(try Backup(reading: again.data()).tables == backup.tables)
        #expect(try library.shelf().first { $0.title.hasPrefix("The Lantern") }?.codes == ["045496592172"])
        // Android's WebP shows here.
        #expect(await covers.image(try #require(backup.photos.keys.first), maxPixels: 40)?.height == 40)
    }

    @Test func aBadBackupChangesNothing() throws {
        let good = try Shared.data("library/backup.json")
        let text = try #require(String(data: good, encoding: .utf8))
        for bad in ["", "{}", "[]", String(text.dropLast(20)), text.replacing("\"collecium\"", with: "\"other\""), text.replacing("\"id\":", with: "\"x\":")] {
            #expect(throws: Backup.Failure.notABackup) { try Backup(reading: Data(bad.utf8)) }
        }
        #expect(throws: Backup.Failure.tooNew) { try Backup(reading: Data(text.replacing("\"version\":3", with: "\"version\":4").utf8)) }

        let library = try Library(at: Shared.scratch().appending(path: "library.db"))
        try library.restore(try Backup(reading: good))
        // A copy of an item that isn't there.
        let row: Backup.Row = ["id": .text("c"), "createdAt": .text(""), "updatedAt": .text(""), "itemId": .text("nobody"), "status": .text("owned")]
        #expect(throws: (any Error).self) { try library.restore(Backup(createdAt: .now, version: 3, tables: ["copy": [row]])) }
        #expect(try library.shelf().count == 6)
    }

    /// Android's versions 1 and 2, before barcodes and before the review list.
    @Test(arguments: [1, 2]) func anOlderLibraryIsBroughtUpToDate(version: Int) throws {
        let file = Shared.scratch().appending(path: "library.db")
        do {
            _ = try Library(at: file)
            let queue = try DatabaseQueue(path: file.path)
            try queue.write { db in
                try db.execute(sql: "ALTER TABLE item DROP COLUMN isLeft")
                if version == 1 { try db.execute(sql: "DROP TABLE barcode; DROP TABLE scan") }
                try db.execute(sql: "INSERT INTO item (id, createdAt, updatedAt, kind, title) VALUES ('i', '', '', 'game', 'Kept')")
                try db.execute(sql: "INSERT INTO copy (id, createdAt, updatedAt, itemId, status) VALUES ('c', '', '', 'i', 'owned')")
                try db.execute(sql: "PRAGMA user_version = \(version)")
            }
        }
        #expect(try Library(at: file).shelf().map(\.title) == ["Kept"])
        #expect(try Library(at: file).shelf().first?.isToReview == true)
    }

    @Test func aLibraryFromALaterVersionIsLeftAlone() throws {
        let file = Shared.scratch().appending(path: "library.db")
        do { _ = try Library(at: file); try DatabaseQueue(path: file.path).write { try $0.execute(sql: "PRAGMA user_version = 9") } }
        #expect(throws: Library.Failure.tooNew) { try Library(at: file) }
    }

    @Test func aCoverIsFetchedOnceAndItsNameCantLeaveTheFolder() async throws {
        let asked = Counter()
        let picture = try #require(try Backup(reading: try Shared.data("library/backup.json")).photos.values.first)
        let covers = Covers(folder: Shared.scratch()) { url in await asked.add(url); return picture }
        for _ in 0..<2 { #expect(await covers.image("0a1b-2c.png", maxPixels: 40) != nil) }
        #expect(await asked.urls.map(\.absoluteString) == ["https://images.launchbox-app.com/0a1b-2c.png"])
        for bad in ["../library.db", "a/b.png", "..png", "https://x.example/a.png"] { #expect(await covers.image(bad, maxPixels: 40) == nil, "\(bad)") }
        #expect(await asked.urls.count == 1)
    }

    private actor Counter {
        var urls: [URL] = []
        func add(_ url: URL) { urls.append(url) }
    }
}
