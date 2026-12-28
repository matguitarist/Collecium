import Foundation
import SyncKit

/// How two devices' collections become one. Android's Merging.kt does the same: shared/sync.json holds both to it.
/// Nothing here touches a file: it takes rows and gives rows.
public enum Merging {
    public typealias Tables = [String: [Backup.Row]]

    /// In the order they refer to each other. `needed` columns are never empty.
    private struct Table {
        let name: String
        let needed: Set<String>
        let columns: [String]
    }

    private static let tables = [
        Table(name: "item", needed: ["kind", "title"], columns: ["createdAt", "updatedAt", "kind", "title", "platform", "country", "year", "developer", "publisher",
                                                                "genres", "catalogId", "cover", "isLeft", "author", "series",
                                                                "pages", "summary"]),
        Table(name: "copy", needed: ["itemId", "status"], columns: ["createdAt", "updatedAt", "itemId", "status", "completeness", "conditionItem", "conditionBox", "conditionManual",
                                                                   "conditionOther", "paidCents", "soldCents", "currency", "addedOn", "place", "tags", "notes", "importKey"]),
        Table(name: "value", needed: ["itemId", "completeness", "cents", "currency", "source", "asOf"],
              columns: ["createdAt", "updatedAt", "itemId", "completeness", "cents", "currency", "source", "asOf"]),
        // One row a code, so its code is its name everywhere: two phones that scan one box agree.
        Table(name: "barcode", needed: [], columns: ["createdAt", "updatedAt", "name", "itemId", "isRefused"]),
    ]

    private static func key(_ table: String, _ row: Backup.Row) -> String { row[table == "barcode" ? "code" : "id"]?.text ?? "" }
    private static func isLive(_ row: Backup.Row) -> Bool { row["deletedAt"] == nil }

    // MARK: To sync

    /// What isn't deleted, with the empty columns said to be empty. What's this device's own stays out: scans, imports.
    public static func records(_ here: Tables) -> SyncRecords {
        var records: SyncRecords = [:]
        for table in tables {
            for row in here[table.name] ?? [] where isLive(row) {
                records["\(table.name)/\(key(table.name, row))"] = Dictionary(uniqueKeysWithValues: table.columns.map { ($0, JSONValue(row[$0])) })
            }
        }
        return records
    }

    private static func isGone(_ fields: [String: JSONValue]) -> Bool { fields[SyncEngine.deletedField] == .bool(true) }

    /// A row from another device's record, nil when it says too little to be one.
    private static func row(_ table: Table, _ key: String, _ fields: [String: JSONValue]) -> Backup.Row? {
        var row: Backup.Row = ["id": .text(key)]
        for column in table.columns { row[column] = fields[column].flatMap(Backup.Cell.init) }
        if table.name == "item", row["isLeft"] == nil { row["isLeft"] = .number(0) }
        if table.name == "barcode" {
            row["code"] = .text(key)
            if row["isRefused"] == nil { row["isRefused"] = .number(0) }
        }
        return table.needed.union(["createdAt", "updatedAt"]).allSatisfy { row[$0] != nil } ? row : nil
    }

    // MARK: The first time

    public struct Joined: Equatable, Sendable {
        /// All of it, instead of what was here.
        public var tables: Tables
        /// What took another id, by its old one: this device's scans still point there.
        public var items: [String: String]
        public var copies: [String: String]
        public var held: Set<String>
    }

    /// This device's first sync. The same row on both sides (one of them came from the other's backup) is taken as it was
    /// last changed. The same thing under two ids becomes the other side's, which gets what it didn't know from here.
    public static func join(_ here: Tables, _ remote: SyncRecords) -> Joined {
        var there: [String: [String: Backup.Row]] = [:], gone: [String: Set<String>] = [:]
        var joined = Joined(tables: [:], items: [:], copies: [:], held: [])
        for (record, fields) in remote {
            let (name, key) = split(record)
            guard let table = tables.first(where: { $0.name == name }) else { joined.held.insert(record); continue }
            if isGone(fields) { gone[name, default: []].insert(key) }
            else if let row = row(table, key, fields) { there[name, default: [:]][key] = row }
            else { joined.held.insert(record) }
        }
        func rows(_ table: String) -> [Backup.Row] { inOrder(here[table] ?? []) }

        // Items
        let copied = Set(rows("copy").filter { isLive($0) && !(gone["copy"] ?? []).contains(key("copy", $0)) }.compactMap { $0["itemId"]?.text })
        var items: [String: Backup.Row] = [:]
        let known = Set(rows("item").map { key("item", $0) })
        for mine in rows("item") {
            let id = key("item", mine)
            if let theirs = there["item"]?[id] { items[id] = newer(mine, theirs); continue }
            // Deleted there, but a copy made here since still needs it.
            if gone["item"]?.contains(id) == true, !copied.contains(id) { continue }
            let match = isLive(mine) ? inOrder((there["item"] ?? [:]).values).first { !known.contains(key("item", $0)) && isSame(mine, $0) } : nil
            guard let match else { items[id] = mine; continue }
            let other = key("item", match)
            joined.items[id] = other
            items[other] = filled(items[other] ?? match, from: mine)
        }
        for (id, theirs) in there["item"] ?? [:] where items[id] == nil { items[id] = theirs }

        func moved(_ row: Backup.Row) -> Backup.Row {
            guard let id = row["itemId"]?.text, let other = joined.items[id] else { return row }
            return row.merging(["itemId": .text(other)]) { _, new in new }
        }
        func hasItem(_ row: Backup.Row) -> Bool { row["itemId"]?.text.map { items[$0] != nil } ?? true }

        // Copies: one here is one there when an import says so, or else one for one, in the order they came.
        var copies: [String: Backup.Row] = [:], taken: Set<String> = []
        let mineIds = Set(rows("copy").map { key("copy", $0) })
        let free = inOrder((there["copy"] ?? [:]).values.filter { !mineIds.contains(key("copy", $0)) })
        for mine in rows("copy").map(moved) {
            let id = key("copy", mine)
            if let theirs = there["copy"]?[id] { copies[id] = newer(mine, theirs); continue }
            if gone["copy"]?.contains(id) == true { continue }
            let was = (here["copy"] ?? []).first { key("copy", $0) == id }?["itemId"]?.text ?? ""
            let match = !isLive(mine) ? nil : free.first { theirs in
                guard !taken.contains(key("copy", theirs)) else { return false }
                if let line = mine["importKey"], let other = theirs["importKey"] { return line == other }
                return joined.items[was] != nil && theirs["itemId"] == mine["itemId"] && theirs["status"] == mine["status"]
            }
            guard let match else { copies[id] = mine; continue }
            let other = key("copy", match)
            taken.insert(other)
            joined.copies[id] = other
            copies[other] = filled(match, from: mine)
        }
        for (id, theirs) in there["copy"] ?? [:] where copies[id] == nil {
            if hasItem(theirs) { copies[id] = theirs } else { joined.held.insert("copy/\(id)") }
        }

        // Values: the same one said twice is one.
        var values: [String: Backup.Row] = [:]
        let told = ["itemId", "completeness", "cents", "currency", "source", "asOf"]
        for mine in rows("value").map(moved) {
            let id = key("value", mine)
            if let theirs = there["value"]?[id] { values[id] = newer(mine, theirs); continue }
            if gone["value"]?.contains(id) == true { continue }
            if (there["value"] ?? [:]).values.contains(where: { theirs in told.allSatisfy { theirs[$0] == mine[$0] } }) { continue }
            values[id] = mine
        }
        for (id, theirs) in there["value"] ?? [:] where values[id] == nil {
            if hasItem(theirs) { values[id] = theirs } else { joined.held.insert("value/\(id)") }
        }

        // Barcodes: one that knows its item before one that doesn't, then the last change.
        var barcodes: [String: Backup.Row] = [:]
        for mine in rows("barcode").map(moved) {
            let code = key("barcode", mine)
            guard var theirs = there["barcode"]?[code] else { barcodes[code] = mine; continue }
            theirs["id"] = mine["id"]
            barcodes[code] = (mine["itemId"] == nil) == (theirs["itemId"] == nil) ? newer(mine, theirs) : mine["itemId"] == nil ? theirs : mine
        }
        for (code, theirs) in there["barcode"] ?? [:] where barcodes[code] == nil { barcodes[code] = theirs }
        for (code, row) in barcodes where !hasItem(row) {
            barcodes[code] = nil
            if there["barcode"]?[code] != nil { joined.held.insert("barcode/\(code)") }
        }

        joined.tables = ["item": items, "copy": copies.filter { hasItem($0.value) }, "value": values.filter { hasItem($0.value) }, "barcode": barcodes]
            .mapValues { inOrder($0.values) }
        return joined
    }

    /// The one changed last. The other side's when it can't be told.
    private static func newer(_ mine: Backup.Row, _ theirs: Backup.Row) -> Backup.Row {
        if moment(mine["updatedAt"]) > moment(theirs["updatedAt"]) { return mine }
        return theirs.merging(mine.filter { $0.key == "importBatch" }) { a, _ in a }
    }

    /// Devices write a moment with none, three or up to nine decimals: without the Z they sort as they should.
    private static func moment(_ cell: Backup.Cell?) -> String { String((cell?.text ?? "").prefix { $0 != "Z" }) }
    /// In the order they were made.
    private static func inOrder(_ rows: some Sequence<Backup.Row>) -> [Backup.Row] {
        rows.sorted { (moment($0["createdAt"]), $0["id"]?.text ?? "") < (moment($1["createdAt"]), $1["id"]?.text ?? "") }
    }

    /// What `theirs` doesn't say, from here. A price goes with its currency.
    private static func filled(_ theirs: Backup.Row, from mine: Backup.Row) -> Backup.Row {
        let money = ["paidCents", "soldCents", "currency"]
        let hasMoney = theirs["paidCents"] != nil || theirs["soldCents"] != nil
        var row = theirs
        for (column, value) in mine where row[column] == nil && column != "importBatch" && !money.contains(column) { row[column] = value }
        if !hasMoney, mine["paidCents"] != nil || mine["soldCents"] != nil { for column in money { row[column] = mine[column] } }
        return row
    }

    /// The same thing: the same game of the catalog, or the same names.
    private static func isSame(_ a: Backup.Row, _ b: Backup.Row) -> Bool {
        func text(_ row: Backup.Row, _ column: String) -> String { (row[column]?.text ?? "").lowercased() }
        func agree(_ column: String) -> Bool { a[column] == nil || b[column] == nil || a[column] == b[column] }
        guard a["kind"] == b["kind"], agree("country") else { return false }
        if a["catalogId"] != nil, b["catalogId"] != nil { return a["catalogId"] == b["catalogId"] }
        guard text(a, "title") == text(b, "title") else { return false }
        switch a["kind"]?.text {
        case "book": return text(a, "author") == text(b, "author")
        case "movie": return text(a, "platform") == text(b, "platform") && agree("year")
        default: return text(a, "platform") == text(b, "platform") && text(a, "author") == text(b, "author")
        }
    }

    // MARK: Every time

    public struct Applied: Equatable, Sendable {
        public struct Write: Equatable, Sendable {
            public let table: String
            /// Whole. One with its id is replaced.
            public let row: Backup.Row
        }
        /// In the order to write them.
        public var writes: [Write] = []
        /// Barcodes to forget, by their code.
        public var forgotten: [String] = []
        public var held: Set<String> = []
    }

    /// What other devices changed, as rows to write. `SyncStore.apply` says what each part is.
    public static func apply(_ here: Tables, incoming: SyncRecords, sent: SyncRecords, known: SyncRecords, now: String) -> Applied {
        var applied = Applied()
        var all = here.reduce(into: [String: [String: Backup.Row]]()) { all, table in
            all[table.key] = Dictionary(table.value.map { (key(table.key, $0), $0) }) { a, _ in a }
        }
        func write(_ table: String, _ row: Backup.Row) {
            all[table, default: [:]][key(table, row)] = row
            applied.writes.append(.init(table: table, row: row))
        }
        func hasItem(_ row: Backup.Row) -> Bool { row["itemId"]?.text.map { all["item"]?[$0] != nil } ?? true }

        for table in tables {
            for record in incoming.keys.filter({ split($0).0 == table.name }).sorted() {
                let key = split(record).1, whole = known[record] ?? [:], mine = all[table.name]?[key]
                if isGone(whole) {
                    guard var mine else { continue }
                    if table.name == "barcode" {
                        all["barcode"]?[key] = nil
                        applied.forgotten.append(key)
                    } else if isLive(mine) {
                        mine["deletedAt"] = .text(now)
                        write(table.name, mine)
                    }
                    continue
                }
                var row: Backup.Row
                if let mine {
                    row = mine
                    let isBack = incoming[record]?[SyncEngine.deletedField] == .bool(false)
                    if isBack { row["deletedAt"] = nil }
                    let before = sent[record]
                    for column in table.columns {
                        guard let value = (isBack ? whole : incoming[record] ?? [:])[column] else { continue }
                        // Edited here while the sync ran: the next one sends it.
                        if let before, before[column] != JSONValue(mine[column]) { continue }
                        let cell = Backup.Cell(value)
                        if cell == nil, table.needed.contains(column) { continue }
                        row[column] = cell
                    }
                    if row == mine { continue }
                } else {
                    guard let made = self.row(table, key, whole) else { applied.held.insert(record); continue }
                    row = made
                }
                guard hasItem(row) else { applied.held.insert(record); continue }
                // The same row of an export, imported on two devices: one stays, the same one everywhere.
                if table.name == "copy", isLive(row), let line = row["importKey"],
                   var other = all["copy"]?.values.first(where: { isLive($0) && $0["importKey"] == line && $0["id"] != row["id"] }) {
                    if (other["id"]?.text ?? "") < key { row["deletedAt"] = .text(now) } else {
                        other["deletedAt"] = .text(now)
                        write("copy", other)
                    }
                }
                write(table.name, row)
            }
        }
        applied.held.formUnion(incoming.keys.filter { record in !tables.contains { $0.name == split(record).0 } })
        return applied
    }

    private static func split(_ record: String) -> (String, String) {
        let parts = record.split(separator: "/", maxSplits: 1).map(String.init)
        return (parts.first ?? "", parts.count > 1 ? parts[1] : "")
    }
}

extension Backup.Cell {
    var text: String? { if case .text(let text) = self { text } else { nil } }

    /// Nil for an empty one, and for what a column can't hold.
    init?(_ value: JSONValue) {
        switch value {
        case .string(let text): self = .text(text)
        case .number(let number): self = .number(Int64(number))
        default: return nil
        }
    }
}

extension JSONValue {
    init(_ cell: Backup.Cell?) {
        switch cell {
        case .text(let text): self = .string(text)
        case .number(let number): self = .number(Double(number))
        case nil: self = .null
        }
    }
}
