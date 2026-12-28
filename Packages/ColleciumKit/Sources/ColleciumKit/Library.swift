import Foundation
import GRDB
import SyncKit

/// The collection, in one SQLite file. docs/SCHEMA.md is the page this and Android's Library.kt both follow.
public final class Library: Sendable {
    public static let version = 5

    public enum Failure: Error, Equatable {
        /// Made by a later Collecium, which may keep things this one would lose.
        case tooNew
    }

    /// In the order they refer to each other.
    static let kept = ["item", "copy", "value", "barcode"]

    private let database: DatabaseQueue

    /// Opens the file, or makes it. One that can't be read throws, and is left as it is.
    public init(at url: URL) throws {
        try FileManager.default.createDirectory(at: url.deletingLastPathComponent(), withIntermediateDirectories: true)
        database = try DatabaseQueue(path: url.path)
        try database.write(Self.upgrade)
    }

    /// Only ever adds. Each step stays as it was released, here and on Android.
    private static func upgrade(_ db: Database) throws {
        let made = try Int.fetchOne(db, sql: "PRAGMA user_version") ?? 0
        if made > version { throw Failure.tooNew }
        if made < 1 { try schema.forEach { try db.execute(sql: $0) } }
        if made < 2 { try scanning.forEach { try db.execute(sql: $0) } }
        if made < 3 { try db.execute(sql: reviewing) }
        if made < 4 { try books.forEach { try db.execute(sql: $0) } }
        if made < 5 { try facts.forEach { try db.execute(sql: $0) } }
        if made < version { try db.execute(sql: "PRAGMA user_version = \(version)") }
    }

    /// Every copy, by title.
    public func shelf() throws -> [ShelfCopy] {
        let copies = try database.read { db in
            try Row.fetchAll(db, sql: """
                SELECT copy.id, item.id AS itemId, item.kind, item.title, item.platform, copy.status, item.cover, item.catalogId,
                copy.completeness, copy.addedOn, copy.paidCents, copy.currency,
                (SELECT cents || ' ' || currency FROM value WHERE value.itemId = item.id AND value.completeness = copy.completeness
                 AND value.deletedAt IS NULL ORDER BY value.asOf DESC, value.createdAt DESC LIMIT 1) AS worth,
                copy.tags, copy.place, (SELECT GROUP_CONCAT(code, ' ') FROM barcode WHERE barcode.itemId = item.id) AS codes, item.isLeft, item.author
                FROM copy JOIN item ON item.id = copy.itemId WHERE copy.deletedAt IS NULL AND item.deletedAt IS NULL
                ORDER BY item.id, copy.createdAt
                """).map(Self.shelfCopy)
        }
        return copies.enumerated().sorted { a, b in
            let order = a.element.title.localizedStandardCompare(b.element.title)
            return order == .orderedSame ? a.offset < b.offset : order == .orderedAscending
        }.map(\.element)
    }

    private static func shelfCopy(_ row: Row) -> ShelfCopy {
        let worth = (row["worth"] as String?)?.split(separator: " ") ?? []
        return ShelfCopy(
            id: row["id"], itemId: row["itemId"], kind: kind(row), title: row["title"], platform: row["platform"], status: status(row),
            cover: row["cover"], isMatched: (row["catalogId"] as Int64?) != nil, completeness: completeness(row), addedOn: day(row, "addedOn"),
            paid: paid(row), value: worth.count == 2 ? Int64(worth[0]).map { Money($0, String(worth[1])) } : nil,
            tags: row["tags"], place: row["place"], codes: (row["codes"] as String?)?.split(separator: " ").map(String.init) ?? [],
            isLeft: row["isLeft"] == 1, author: row["author"]
        )
    }

    /// An item's page. Nil when it's gone.
    public func item(_ id: String) throws -> ItemDetail? {
        try database.read { db in
            guard let item = try Row.fetchOne(db, sql: "SELECT * FROM item WHERE id = ? AND deletedAt IS NULL", arguments: [id]) else { return nil }
            let copies = try Row.fetchAll(db, sql: "SELECT * FROM copy WHERE itemId = ? AND deletedAt IS NULL ORDER BY status, createdAt", arguments: [id])
            let values = try Row.fetchAll(db, sql: "SELECT * FROM value WHERE itemId = ? AND deletedAt IS NULL ORDER BY asOf, createdAt", arguments: [id])
            return ItemDetail(
                id: id, kind: Self.kind(item), title: item["title"], platform: item["platform"], cover: item["cover"], year: item["year"],
                developer: item["developer"], publisher: item["publisher"], genres: item["genres"],
                copies: copies.map { row in
                    CopyDetail(id: row["id"], status: Self.status(row), completeness: Self.completeness(row),
                               conditions: Conditions(item: row["conditionItem"], box: row["conditionBox"], manual: row["conditionManual"], other: row["conditionOther"]),
                               paid: Self.paid(row), addedOn: Self.day(row, "addedOn"), place: row["place"], tags: row["tags"], notes: row["notes"])
                },
                // The last of each: they are in order.
                values: values.reduce(into: [:]) { all, row in
                    guard let completeness = Self.completeness(row) else { return }
                    all[completeness] = ItemValue(money: Money(row["cents"], row["currency"]), isImported: row["source"] == "import", asOf: Self.day(row, "asOf"))
                },
                author: item["author"], series: item["series"], pages: item["pages"], summary: item["summary"]
            )
        }
    }

    // A word a later version adds is read as the plainest one, as on Android.
    private static func kind(_ row: Row) -> ItemKind { ItemKind(rawValue: row["kind"]) ?? .accessory }
    private static func status(_ row: Row) -> CopyStatus { CopyStatus(rawValue: row["status"]) ?? .owned }
    private static func completeness(_ row: Row) -> Completeness? { (row["completeness"] as String?).flatMap(Completeness.init) }
    private static func day(_ row: Row, _ column: String) -> Day? { (row[column] as String?).flatMap { Day($0) } }
    private static func paid(_ row: Row) -> Money? { (row["paidCents"] as Int64?).map { Money($0, row["currency"] ?? "USD") } }

    // MARK: Adding

    /// The copy of something added. isNew is false when it was already there: nothing was added.
    public struct Added: Equatable, Sendable {
        public let copy: String
        public let isNew: Bool
    }

    /// Found online, or by hand when isByHand: then the person knows the catalog doesn't have it, and it isn't to review.
    /// Something already here isn't added twice, but what's owned can be wanted again, and what was sold isn't here anymore. The rules are Android's.
    public func add(_ new: NewItem, isByHand: Bool, status: CopyStatus = .owned, country: String? = nil) throws -> Added {
        try database.write { db in
            let item = try Self.known(new, isByHand: isByHand, db) ?? Self.insert("item", [
                "kind": new.kind.rawValue, "title": new.title, "platform": new.platform, "author": new.author, "series": new.series, "publisher": new.publisher,
                "year": new.year, "cover": new.cover, "country": isByHand ? country : nil, "isLeft": isByHand ? 1 : 0,
            ], db)
            let copy = try String.fetchOne(db, sql: "SELECT id FROM copy WHERE itemId = ? AND deletedAt IS NULL AND (status = ? OR (? = 'owned' AND status = 'wanted')) LIMIT 1",
                                           arguments: [item, status.rawValue, status.rawValue])
            if let copy { return Added(copy: copy, isNew: false) }
            let today = Date.now.formatted(Date.ISO8601FormatStyle(timeZone: .current).year().month().day())
            return Added(copy: try Self.insert("copy", ["itemId": item, "status": status.rawValue, "addedOn": status == .owned ? today : nil], db), isNew: true)
        }
    }

    /// The same thing, already here: one with a copy before one left without.
    private static func known(_ new: NewItem, isByHand: Bool, _ db: Database) throws -> String? {
        var isIt = "kind = ? AND title = ? COLLATE NOCASE"
        var arguments: StatementArguments = [new.kind.rawValue, new.title]
        if isByHand || new.kind != .movie {
            isIt += " AND IFNULL(author, '') = ? COLLATE NOCASE"
            arguments += [new.author ?? ""]
        }
        if isByHand || new.kind == .movie {
            isIt += " AND IFNULL(platform, '') = ?"
            arguments += [new.platform ?? ""]
        }
        if !isByHand, new.kind == .movie, let year = new.year {
            isIt += " AND (year IS NULL OR year = ?)"
            arguments += [year]
        }
        return try String.fetchOne(db, sql: """
            SELECT item.id FROM item LEFT JOIN copy ON copy.itemId = item.id AND copy.deletedAt IS NULL
            WHERE \(isIt) AND item.deletedAt IS NULL ORDER BY copy.id IS NULL, copy.status, item.createdAt LIMIT 1
            """, arguments: arguments)
    }

    private static func insert(_ table: String, _ values: [String: (any DatabaseValueConvertible)?], _ db: Database) throws -> String {
        let id = UUID().uuidString.lowercased()
        let cells = (values.compactMapValues(\.self).merging(["id": id, "createdAt": moment, "updatedAt": moment]) { old, _ in old }).sorted { $0.key < $1.key }
        try db.execute(sql: "INSERT INTO \(table) (\(cells.map(\.key).joined(separator: ", "))) VALUES (\(cells.map { _ in "?" }.joined(separator: ", ")))",
                       arguments: StatementArguments(cells.map(\.value.databaseValue)))
        return id
    }

    /// A photo's name, or a catalog's cover. Without one, the phone finds the catalog's again.
    public func setCover(_ item: String, _ name: String?) throws {
        try database.write { db in
            try db.execute(sql: "UPDATE item SET cover = ?, updatedAt = ? WHERE id = ?", arguments: [name, Self.moment, item])
            // Without the person's own, a book's comes back.
            if name == nil { try db.execute(sql: "DELETE FROM lookup WHERE itemId = ?", arguments: [item]) }
        }
    }

    // MARK: What's known of a book

    /// Books that lack something Open Library may have, the last added first. Not those asked about since then.
    public func booksToComplete(since: Date) throws -> [IncompleteBook] {
        try books("\(Self.findable) AND (summary IS NULL OR genres IS NULL OR cover IS NULL OR (pages IS NULL AND isbn IS NOT NULL)) AND \(Self.notAsked)", [Self.text(since)])
    }

    /// Every book that can be asked about and wasn't since then, whatever is known of it.
    public func booksToRefresh(since: Date) throws -> [IncompleteBook] { try books("\(Self.findable) AND \(Self.notAsked)", [Self.text(since)]) }

    public func book(_ id: String) throws -> IncompleteBook? { try books("id = ?", [id]).first }

    /// How far a lookup of every book is, started at that moment, and what's left without a description.
    public func bookDetails(since: Date?) throws -> BookDetails {
        let all = try books("1", [])
        return BookDetails(all: all.count, findable: all.count(where: \.canBeFound), left: try since.map { try booksToRefresh(since: $0).count } ?? 0,
                           without: try books("summary IS NULL", []).sorted { $0.title.localizedStandardCompare($1.title) == .orderedAscending })
    }

    private static let findable = "(isbn IS NOT NULL OR author IS NOT NULL)"
    private static let notAsked = "id NOT IN (SELECT itemId FROM lookup WHERE askedAt > ?)"

    private func books(_ which: String, _ values: [String]) throws -> [IncompleteBook] {
        try database.read { db in
            try Row.fetchAll(db, sql: """
                SELECT id, title, author, isbn FROM (SELECT item.*, (SELECT code FROM barcode WHERE itemId = item.id AND LENGTH(code) = 13
                AND SUBSTR(code, 1, 3) IN ('978', '979') ORDER BY code LIMIT 1) AS isbn FROM item WHERE kind = 'book' AND deletedAt IS NULL)
                WHERE id IN (SELECT itemId FROM copy WHERE deletedAt IS NULL) AND \(which) ORDER BY createdAt DESC, id
                """, arguments: StatementArguments(values))
                .map { IncompleteBook(id: $0["id"], title: $0["title"], author: $0["author"], isbn: $0["isbn"]) }
        }
    }

    /// Fills what the book lacks, and only that. When it replaces, what was found takes the place of what was there, but
    /// never of a cover. One whose title or author was corrected meanwhile is asked about again. True when something changed.
    public func complete(_ book: IncompleteBook, with facts: BookFacts, replaces: Bool = false) throws -> Bool {
        try database.write { db in
            guard try Bool.fetchOne(db, sql: "SELECT 1 FROM item WHERE id = ? AND title = ? AND IFNULL(author, '') = ? AND deletedAt IS NULL",
                                    arguments: [book.id, book.title, book.author ?? ""]) == true else { return false }
            try db.execute(sql: "INSERT OR REPLACE INTO lookup (itemId, askedAt) VALUES (?, ?)", arguments: [book.id, Self.moment])
            var hasChanged = false
            for (column, value) in [("pages", facts.pages), ("genres", facts.genres), ("summary", facts.summary), ("cover", facts.cover)] as [(String, (any DatabaseValueConvertible)?)] {
                guard let value else { continue }
                let old: DatabaseValue = try DatabaseValue.fetchOne(db, sql: "SELECT \(column) FROM item WHERE id = ?", arguments: [book.id]) ?? .null
                guard old.isNull || (replaces && column != "cover" && old != value.databaseValue) else { continue }
                try db.execute(sql: "UPDATE item SET \(column) = ?, updatedAt = ? WHERE id = ?", arguments: [value, Self.moment, book.id])
                hasChanged = true
            }
            return hasChanged
        }
    }

    /// Puts back what was known before a lookup replaced it.
    public func setFacts(_ item: String, _ facts: BookFacts) throws {
        try database.write { db in
            try db.execute(sql: "UPDATE item SET pages = ?, genres = ?, summary = ?, cover = ?, updatedAt = ? WHERE id = ?",
                           arguments: [facts.pages, facts.genres, facts.summary, facts.cover, Self.moment, item])
        }
    }

    /// A deleted copy stays in the file, so it can come back, and so other devices can know.
    public func setDeleted(_ copy: String, _ isDeleted: Bool) throws {
        try database.write { db in
            try db.execute(sql: "UPDATE copy SET deletedAt = ?, updatedAt = ? WHERE id = ?", arguments: [isDeleted ? Self.moment : nil, Self.moment, copy])
        }
    }

    private static var moment: String { text(.now) }
    private static func text(_ date: Date) -> String { date.formatted(Date.ISO8601FormatStyle(includingFractionalSeconds: true)) }

    // MARK: Backups

    /// Everything but the scans, which are each phone's own.
    public func backup() throws -> Backup {
        Backup(createdAt: .now, version: Self.version, tables: try database.read(Self.tables))
    }

    private static func tables(_ db: Database) throws -> [String: [Backup.Row]] {
        var tables: [String: [Backup.Row]] = [:]
        for table in kept {
            tables[table] = try Row.fetchAll(db, sql: "SELECT * FROM \(table) ORDER BY createdAt, id").map { row in
                var cells: Backup.Row = [:]
                for (column, value) in row {
                    switch value.storage {
                    case .int64(let number): cells[column] = .number(number)
                    case .string(let text): cells[column] = .text(text)
                    default: break
                    }
                }
                return cells
            }
        }
        return tables
    }

    /// `backup` instead of what's here: all of it, or nothing changes.
    public func restore(_ backup: Backup) throws {
        try database.write { db in
            try db.execute(sql: "DELETE FROM scan; DELETE FROM lookup")
            try Self.replace(with: backup.tables, db)
        }
    }

    private static func replace(with tables: [String: [Backup.Row]], _ db: Database) throws {
        for table in kept.reversed() { try db.execute(sql: "DELETE FROM \(table)") }
        for table in kept {
            let columns = Set(try db.columns(in: table).map(\.name))
            for row in tables[table] ?? [] {
                let cells = row.filter { columns.contains($0.key) }.sorted { $0.key < $1.key }
                let marks = Array(repeating: "?", count: cells.count).joined(separator: ", ")
                try db.execute(sql: "INSERT INTO \(table) (\(cells.map(\.key).joined(separator: ", "))) VALUES (\(marks))",
                               arguments: StatementArguments(cells.map(\.value.databaseValue)))
            }
        }
    }

    // MARK: Sync

    /// This device's first sync. Gives what can't be kept yet, as `apply` does.
    func join(_ remote: SyncRecords) throws -> Set<String> {
        try database.write { db in
            let joined = Merging.join(try Self.tables(db), remote)
            try Self.replace(with: joined.tables, db)
            for (column, ids) in [("itemId", joined.items), ("copyId", joined.copies)] {
                for (old, new) in ids { try db.execute(sql: "UPDATE scan SET \(column) = ? WHERE \(column) = ?", arguments: [new, old]) }
            }
            return joined.held
        }
    }

    func apply(_ incoming: SyncRecords, sent: SyncRecords, known: SyncRecords) throws -> Set<String> {
        try database.write { db in
            let applied = Merging.apply(try Self.tables(db), incoming: incoming, sent: sent, known: known, now: Self.moment)
            for code in applied.forgotten { try db.execute(sql: "DELETE FROM barcode WHERE code = ?", arguments: [code]) }
            for write in applied.writes {
                // Every column: one that's empty now has to be emptied.
                let cells = try db.columns(in: write.table).map(\.name).map { ($0, write.row[$0]?.databaseValue ?? .null) }
                let names = cells.map(\.0).joined(separator: ", "), marks = cells.map { _ in "?" }.joined(separator: ", ")
                let changes = cells.map { "\($0.0) = excluded.\($0.0)" }.joined(separator: ", ")
                try db.execute(sql: "INSERT INTO \(write.table) (\(names)) VALUES (\(marks)) ON CONFLICT(id) DO UPDATE SET \(changes)",
                               arguments: StatementArguments(cells.map(\.1)))
            }
            return applied.held
        }
    }

    // MARK: Schema

    private static let record = "id TEXT PRIMARY KEY NOT NULL, createdAt TEXT NOT NULL, updatedAt TEXT NOT NULL, deletedAt TEXT, importBatch TEXT"
    private static let books = ["ALTER TABLE item ADD COLUMN author TEXT", "ALTER TABLE item ADD COLUMN series TEXT"]
    private static let facts = [
        "ALTER TABLE item ADD COLUMN pages INTEGER", "ALTER TABLE item ADD COLUMN summary TEXT",
        "CREATE TABLE lookup(itemId TEXT PRIMARY KEY NOT NULL, askedAt TEXT NOT NULL)",
    ]
    private static let schema = [
        """
        CREATE TABLE item(\(record), kind TEXT NOT NULL, title TEXT NOT NULL, platform TEXT, country TEXT, year INTEGER,
        developer TEXT, publisher TEXT, genres TEXT, catalogId INTEGER, cover TEXT)
        """,
        """
        CREATE TABLE copy(\(record), itemId TEXT NOT NULL REFERENCES item(id), status TEXT NOT NULL, completeness TEXT,
        conditionItem INTEGER, conditionBox INTEGER, conditionManual INTEGER, conditionOther INTEGER,
        paidCents INTEGER, soldCents INTEGER, currency TEXT, addedOn TEXT, place TEXT, tags TEXT, notes TEXT, importKey TEXT)
        """,
        """
        CREATE TABLE value(\(record), itemId TEXT NOT NULL REFERENCES item(id), completeness TEXT NOT NULL,
        cents INTEGER NOT NULL, currency TEXT NOT NULL, source TEXT NOT NULL, asOf TEXT NOT NULL)
        """,
        "CREATE UNIQUE INDEX copyImport ON copy(importKey) WHERE deletedAt IS NULL",
        "CREATE INDEX copyItem ON copy(itemId)",
        "CREATE INDEX valueItem ON value(itemId, asOf)",
    ]
    private static let scanning = [
        "CREATE TABLE barcode(\(record), code TEXT NOT NULL UNIQUE, name TEXT, itemId TEXT REFERENCES item(id), isRefused INTEGER NOT NULL DEFAULT 0)",
        "CREATE TABLE scan(\(record), code TEXT NOT NULL, state TEXT NOT NULL, itemId TEXT, copyId TEXT)",
    ]
    private static let reviewing = "ALTER TABLE item ADD COLUMN isLeft INTEGER NOT NULL DEFAULT 0"
}

extension Backup.Cell {
    var databaseValue: DatabaseValue {
        switch self {
        case .number(let number): number.databaseValue
        case .text(let text): text.databaseValue
        }
    }
}
