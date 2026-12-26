import Foundation
import SyncKit
import Testing
@testable import ColleciumKit

/// The Mac's side of tools/test-sync.sh, against a real bucket on this Mac. Made-up collections only.
/// SYNC_STEP: `start` puts shared/library there. `check` joins with nothing and compares with what the
/// phone wrote in SYNC_PHONE, then deletes a copy and adds one. `end` compares again.
@Suite(.enabled(if: ProcessInfo.processInfo.environment["SYNC_BUCKET"] != nil)) struct LiveSyncTests {
    private static let environment = ProcessInfo.processInfo.environment
    private var step: String { Self.environment["SYNC_STEP"] ?? "" }

    @Test func meetsThePhone() async throws {
        let key = try #require(SyncBucketKey(text: Self.environment["SYNC_BUCKET"] ?? "")), phrase = "made up for a test"
        let bucket = SyncBucket(key: key), folder = Shared.scratch()
        let library = try Library(at: folder.appending(path: "library.db")), covers = Covers(folder: folder, fetch: nil)
        let store = LibrarySync(library: library, covers: covers, safety: folder.appending(path: "Before Sync.json"))
        if step == "start" {
            let backup = try Backup(reading: Shared.data("library/backup.json"))
            try await covers.keepPhotos(of: backup)
            try library.restore(backup)
            try SyncVault.create(passphrase: phrase, app: "collecium").0.write(in: bucket)
        }
        let vault = try #require(try SyncVault.read(in: bucket))
        var engine = SyncEngine(state: SyncState(device: "Mac-\(step)"), key: try vault.unlock(passphrase: phrase, app: "collecium"), folder: bucket)
        #expect(try engine.run(store) == nil)
        #expect(engine.state.held.isEmpty)
        guard step != "start" else { return }

        let phone = try Backup(reading: Data(contentsOf: URL(filePath: try #require(Self.environment["SYNC_PHONE"])).appending(path: "phone.json")))
        let here = try store.records(), there = Merging.records(phone.tables)
        #expect(here.count == there.count)
        for (record, fields) in here where there[record] != fields { Issue.record("\(record): \(fields) is on the phone \(there[record] ?? [:])") }
        let titles = try library.shelf().map(\.title)
        print("SYNCED \(titles.count) copies: \(titles.joined(separator: ", "))")
        #expect(try store.files.allSatisfy { store.readFile($0) != nil }, "photos come too")
        guard step == "check" else { return }
        let gone = try #require(try library.shelf().first)
        try library.setDeleted(gone.id, true)
        _ = try library.add(NewItem(kind: .movie, title: "Willow Station", platform: "DVD", author: "Ana Blé", year: 1998), isByHand: true)
        #expect(try engine.run(store) == nil)
        print("DELETED \(gone.title)")
    }
}
