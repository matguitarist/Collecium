import Foundation

/// The whole collection at one moment, deleted rows too, in the file Android writes every day. The catalog's covers
/// aren't in it: they are fetched again. `photos` are the person's own, by their name.
public struct Backup: Sendable, Equatable {
    /// A row as the database keeps it. A column that isn't there is empty.
    public typealias Row = [String: Cell]

    public enum Cell: Sendable, Hashable, Codable {
        case text(String), number(Int64)

        public init(from decoder: any Decoder) throws {
            let value = try decoder.singleValueContainer()
            if let number = try? value.decode(Int64.self) { self = .number(number) } else { self = .text(try value.decode(String.self)) }
        }

        public func encode(to encoder: any Encoder) throws {
            var value = encoder.singleValueContainer()
            switch self {
            case .number(let number): try value.encode(number)
            case .text(let text): try value.encode(text)
            }
        }
    }

    public enum Failure: Error, Equatable { case notABackup, tooNew }

    public let createdAt: Date
    public let version: Int
    public let tables: [String: [Row]]
    public var photos: [String: Data]

    public init(createdAt: Date, version: Int, tables: [String: [Row]], photos: [String: Data] = [:]) {
        self.createdAt = createdAt
        self.version = version
        self.tables = tables
        self.photos = photos
    }

    public var copies: Int { (tables["copy"] ?? []).count { $0["deletedAt"] == nil } }

    /// How many of these copies it knows nothing of, not even that they were deleted: restoring it loses them.
    public func missing(from shelf: [ShelfCopy]) -> Int {
        let known = Set((tables["copy"] ?? []).compactMap { $0["id"] })
        return shelf.count { !known.contains(.text($0.id)) }
    }

    private struct File: Codable {
        var app: String
        var version: Int
        var createdAt: String
        var tables: [String: [[String: Cell?]]]
        var photos: [String: Data]?
    }

    /// A damaged file is not a backup: half of one is never restored.
    public init(reading data: Data) throws {
        guard let file = try? JSONDecoder().decode(File.self, from: data), file.app == "collecium", let day = Self.date(file.createdAt)
        else { throw Failure.notABackup }
        if file.version > Library.version { throw Failure.tooNew }
        let tables = file.tables.mapValues { $0.map { $0.compactMapValues(\.self) } }
        guard tables.values.joined().allSatisfy({ $0["id"] != nil }) else { throw Failure.notABackup }
        self.init(createdAt: day, version: file.version, tables: tables, photos: file.photos ?? [:])
    }

    public func data() throws -> Data {
        let encoder = JSONEncoder()
        encoder.outputFormatting = [.sortedKeys, .withoutEscapingSlashes]
        let moment = createdAt.formatted(Date.ISO8601FormatStyle(includingFractionalSeconds: true))
        return try encoder.encode(File(app: "collecium", version: version, createdAt: moment, tables: tables.mapValues { $0.map { $0.mapValues { $0 } } }, photos: photos))
    }

    /// Android writes up to nine decimals, and none for a whole second.
    private static func date(_ text: String) -> Date? {
        let whole = text.replacing(/\.[0-9]+Z$/, with: "Z")
        return try? Date(whole, strategy: .iso8601)
    }
}
