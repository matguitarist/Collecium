import CryptoKit
import Foundation
import SyncKit
import Testing
@testable import ColleciumKit

/// shared/sync.json. A row or a record that doesn't say when it was made was made, and last changed, on the first of
/// January; an item that doesn't say isLeft says 0. "NOW" is when the sync runs.
struct SyncCases: Decodable {
    struct Case: Decodable, Sendable, CustomTestStringConvertible {
        var name: String
        var here, after: Merging.Tables
        var remote, incoming, sent, known: SyncRecords?
        var items, copies: [String: String]?
        var held: Set<String>?
        var testDescription: String { name }
    }
    var join, apply: [Case]
    static let all: SyncCases = try! Shared.json("sync.json")

    static let now = "2026-06-01T00:00:00Z", first = "2026-01-01T00:00:00Z"

    static func rows(_ tables: Merging.Tables) -> Merging.Tables {
        var all: Merging.Tables = ["item": [], "copy": [], "value": [], "barcode": []]
        for (table, rows) in tables {
            all[table] = rows.map { row in
                var row = row.merging(["createdAt": .text(first), "updatedAt": .text(first)]) { a, _ in a }
                if table == "item", row["isLeft"] == nil { row["isLeft"] = .number(0) }
                if row["deletedAt"] == .text("NOW") { row["deletedAt"] = .text(now) }
                return row
            }.sorted { ($0["id"]?.text ?? "") < ($1["id"]?.text ?? "") }
        }
        return all
    }

    static func records(_ records: SyncRecords) -> SyncRecords {
        records.mapValues { $0["_deleted"] == .bool(true) ? $0 : $0.merging(["createdAt": .string(first), "updatedAt": .string(first)]) { a, _ in a } }
    }
}

struct MergingTests {
    @Test(arguments: SyncCases.all.join) func joins(_ test: SyncCases.Case) {
        let joined = Merging.join(SyncCases.rows(test.here), SyncCases.records(test.remote ?? [:]))
        #expect(SyncCases.rows(joined.tables) == SyncCases.rows(test.after))
        #expect(joined.items == test.items ?? [:] && joined.copies == test.copies ?? [:] && joined.held == test.held ?? [])
    }

    @Test(arguments: SyncCases.all.apply) func applies(_ test: SyncCases.Case) {
        let here = SyncCases.rows(test.here), incoming = test.incoming ?? [:]
        let applied = Merging.apply(here, incoming: test.known == nil ? SyncCases.records(incoming) : incoming, sent: test.sent ?? Merging.records(here),
                                    known: SyncCases.records(test.known ?? incoming), now: SyncCases.now)
        var after = here
        after["barcode"]?.removeAll { applied.forgotten.contains($0["code"]?.text ?? "") }
        for write in applied.writes {
            after[write.table]?.removeAll { $0["id"] == write.row["id"] }
            after[write.table, default: []].append(write.row)
        }
        #expect(SyncCases.rows(after) == SyncCases.rows(test.after))
        #expect(applied.held == test.held ?? [])
    }
}

/// Whole libraries, through a folder.
struct LibrarySyncTests {
    private final class Device {
        let library: Library
        let sync: LibrarySync
        let folder: URL
        var engine: SyncEngine

        init(_ name: String, _ place: URL, _ key: SymmetricKey, from backup: Backup? = nil) async throws {
            folder = Shared.scratch()
            library = try Library(at: folder.appending(path: "library.db"))
            let covers = Covers(folder: folder, fetch: nil)
            if let backup {
                try await covers.keepPhotos(of: backup)
                try library.restore(backup)
            }
            sync = LibrarySync(library: library, covers: covers, safety: folder.appending(path: "Before Sync.json"))
            engine = SyncEngine(state: SyncState(device: name), key: key, folder: SyncFileFolder(root: place))
        }
        func run() throws { #expect(try engine.run(sync) == nil) }
        var titles: [String] { get throws { try library.shelf().map(\.title) } }
        var all: SyncRecords { get throws { try sync.records() } }
    }

    private let place = Shared.scratch(), key = SymmetricKey(size: .bits256)

    @Test func aCollectionReachesAnEmptyDeviceWithItsPhoto() async throws {
        let backup = try Backup(reading: Shared.data("library/backup.json"))
        let phone = try await Device("P", place, key, from: backup), mac = try await Device("M", place, key)
        try phone.run(); try mac.run(); try phone.run()
        #expect(try mac.titles == phone.titles && mac.titles.count == 6)
        #expect(try mac.all == phone.all)
        let photo = try #require(backup.photos.first)
        #expect(mac.sync.readFile(photo.key) == photo.value)
        let count = phone.engine.state.nextSeq
        try phone.run(); try mac.run()
        #expect(phone.engine.state.nextSeq == count && mac.engine.state.nextSeq == 1, "nothing left to say")
    }

    @Test func offlineWorkOnBothSidesMergesAndADeletedCopyStaysGone() async throws {
        let backup = try Backup(reading: Shared.data("library/backup.json"))
        // The Mac had the phone's backup restored on it.
        let phone = try await Device("P", place, key, from: backup), mac = try await Device("M", place, key, from: backup)
        try phone.run(); try mac.run()
        #expect(try mac.titles.count == 6 && mac.engine.state.nextSeq == 1, "it had nothing to add")
        #expect(FileManager.default.fileExists(atPath: mac.folder.appending(path: "Before Sync.json").path))

        let gone = try #require(try phone.library.shelf().first)
        try phone.library.setDeleted(gone.id, true)
        let added = try mac.library.add(NewItem(kind: .movie, title: "Willow Station", platform: "DVD", author: "Ana Blé", year: 1998), isByHand: false)
        _ = try phone.library.add(NewItem(kind: .game, title: "Tin Whistle", platform: "Nintendo Switch"), isByHand: true)
        for _ in 0..<2 { try phone.run(); try mac.run() }
        #expect(try mac.all == phone.all)
        #expect(try mac.titles.count == 7 && !mac.library.shelf().contains { $0.id == gone.id })
        #expect(try phone.titles.contains("Willow Station") && mac.titles.contains("Tin Whistle"))

        // Taken back, long after.
        try phone.library.setDeleted(gone.id, false)
        try mac.library.setDeleted(added.copy, true)
        for _ in 0..<2 { try phone.run(); try mac.run() }
        #expect(try mac.all == phone.all)
        #expect(try mac.library.shelf().contains { $0.id == gone.id } && !phone.titles.contains("Willow Station"))
    }

    @Test func theSameThingAddedOnEachBeforeSyncIsNotDoubled() async throws {
        let phone = try await Device("P", place, key), mac = try await Device("M", place, key)
        let book = NewItem(kind: .book, title: "Willow Almanac", author: "Tom Quai")
        _ = try phone.library.add(book, isByHand: false)
        _ = try mac.library.add(book, isByHand: false)
        _ = try mac.library.add(NewItem(kind: .book, title: "Only Here"), isByHand: true)
        try phone.run(); try mac.run(); try phone.run()
        #expect(try phone.titles == ["Only Here", "Willow Almanac"])
        #expect(try mac.all == phone.all)
    }
}
