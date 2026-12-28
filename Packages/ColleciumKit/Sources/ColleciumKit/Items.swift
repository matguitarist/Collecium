import Foundation

/// The raw values are what the database keeps, on Android too: they never change.
public enum ItemKind: String, Sendable, CaseIterable { case game, console, accessory, book, movie }

/// A sold copy is out of the collection and its value.
public enum CopyStatus: String, Sendable { case owned, wanted, sold }

/// What came with the copy.
public enum Completeness: String, Sendable, CaseIterable { case loose, complete, new, digital }

/// Whole cents, and an ISO 4217 currency.
public struct Money: Hashable, Sendable {
    public let cents: Int64
    public let currency: String

    public init(_ cents: Int64, _ currency: String) {
        self.cents = cents
        self.currency = currency
    }

    public var amount: Decimal { Decimal(cents) / 100 }

    public func text(_ locale: Locale) -> String {
        amount.formatted(.currency(code: currency).presentation(.narrow).locale(locale))
    }
}

/// A day with no time and no time zone, as the database keeps it: 2026-12-25.
public struct Day: Hashable, Comparable, Sendable {
    public let text: String

    public init?(_ text: String) {
        guard text.count == 10, (try? Date(text, strategy: Self.style)) != nil else { return nil }
        self.text = text
    }

    public static func < (a: Day, b: Day) -> Bool { a.text < b.text }

    public func text(_ locale: Locale) -> String {
        guard let date = try? Date(text, strategy: Self.style) else { return text }
        var style = Date.FormatStyle(date: .abbreviated, time: .omitted, locale: locale)
        style.timeZone = .gmt
        return date.formatted(style)
    }

    private static let style = Date.ISO8601FormatStyle(timeZone: .gmt).year().month().day()
}

/// One copy as the collection shows it, with its item's facts.
public struct ShelfCopy: Identifiable, Hashable, Sendable {
    public var id: String
    public var itemId: String
    public var kind: ItemKind
    public var title: String
    public var platform: String?
    public var status: CopyStatus
    public var cover: String?
    public var isMatched: Bool
    public var completeness: Completeness?
    public var addedOn: Day?
    public var paid: Money?
    /// The last one known for a copy as complete as this one.
    public var value: Money?
    public var tags: String?
    public var place: String?
    public var codes: [String]
    /// The person said the catalog doesn't have it: no longer to review.
    public var isLeft: Bool
    /// Who wrote a book, or directed a movie.
    public var author: String?

    public init(id: String, itemId: String, kind: ItemKind = .game, title: String, platform: String? = nil, status: CopyStatus = .owned,
                cover: String? = nil, isMatched: Bool = true, completeness: Completeness? = nil, addedOn: Day? = nil, paid: Money? = nil,
                value: Money? = nil, tags: String? = nil, place: String? = nil, codes: [String] = [], isLeft: Bool = false, author: String? = nil) {
        self.id = id
        self.itemId = itemId
        self.kind = kind
        self.title = title
        self.platform = platform
        self.status = status
        self.cover = cover
        self.isMatched = isMatched
        self.completeness = completeness
        self.addedOn = addedOn
        self.paid = paid
        self.value = value
        self.tags = tags
        self.place = place
        self.codes = codes
        self.isLeft = isLeft
        self.author = author
    }

    /// A game the catalog doesn't know, which the person hasn't settled.
    public var isToReview: Bool { kind == .game && !isMatched && !isLeft && status != .sold }
}

/// How worn each part is, from 1 to 5.
public struct Conditions: Hashable, Sendable {
    public var item: Int?
    public var box: Int?
    public var manual: Int?
    public var other: Int?
}

public struct ItemValue: Hashable, Sendable {
    public let money: Money
    public let isImported: Bool
    public let asOf: Day?
}

public struct CopyDetail: Identifiable, Hashable, Sendable {
    public let id: String
    public let status: CopyStatus
    public let completeness: Completeness?
    public let conditions: Conditions
    public let paid: Money?
    public let addedOn: Day?
    public let place: String?
    public let tags: String?
    public let notes: String?
}

/// Everything known of an item, and its copies.
public struct ItemDetail: Identifiable, Hashable, Sendable {
    public let id: String
    public let kind: ItemKind
    public let title: String
    public let platform: String?
    public let cover: String?
    public let year: Int?
    public let developer: String?
    public let publisher: String?
    public let genres: String?
    public let copies: [CopyDetail]
    public let values: [Completeness: ItemValue]
    public let author: String?
    public let series: String?
    /// A book's, from Open Library or Wikipedia: see BookFacts.
    public let pages: Int?
    public let summary: String?
}
