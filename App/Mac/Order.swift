import ColleciumKit
import Foundation

/// By a column that may be empty: what isn't known comes last, whichever way it's sorted.
nonisolated struct UnknownLast<Value: Comparable & Hashable & Sendable>: SortComparator {
    var order = SortOrder.forward

    func compare(_ a: Value?, _ b: Value?) -> ComparisonResult {
        guard let a, let b else { return a == nil && b == nil ? .orderedSame : a == nil ? .orderedDescending : .orderedAscending }
        if a == b { return .orderedSame }
        return (a < b) == (order == .forward) ? .orderedAscending : .orderedDescending
    }
}

/// Amounts of the currency used most first, then the next, then what isn't known.
nonisolated struct MoneyOrder: SortComparator {
    var order = SortOrder.forward
    private let ranks: CurrencyRanks

    init(_ amounts: [Money]) { ranks = CurrencyRanks(amounts) }

    func compare(_ a: Money?, _ b: Money?) -> ComparisonResult {
        guard let a, let b else { return a == nil && b == nil ? .orderedSame : a == nil ? .orderedDescending : .orderedAscending }
        if a == b { return .orderedSame }
        return ranks.comesFirst(a, b, ascending: order == .forward) ? .orderedAscending : .orderedDescending
    }
}

nonisolated extension ShelfCopy {
    var platformName: String? { platform.map(platformLabel) }
    /// Under a title: what a game runs on, a movie's disc, who wrote a book.
    var origin: String? { kind == .book ? author : platformName }
    /// Loose, complete, new, digital.
    var completenessRank: Int? { completeness.flatMap(Completeness.allCases.firstIndex) }
}
