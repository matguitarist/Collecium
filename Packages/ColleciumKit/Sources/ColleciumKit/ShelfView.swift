import Foundation

/// What the collection is ordered by. The raw value is what's remembered.
public enum ShelfSort: String, Sendable, CaseIterable {
    case title, added, value, paid

    /// By title, or from the latest or highest down. What isn't known comes last. `copies` are by title already.
    public func of(_ copies: [ShelfCopy]) -> [ShelfCopy] {
        switch self {
        case .title: copies
        case .added: Self.stable(copies) { a, b in Self.unknownLast(a.addedOn, b.addedOn) { $0 > $1 } }
        case .value: byMoney(copies, \.value)
        case .paid: byMoney(copies, \.paid)
        }
    }

    private func byMoney(_ copies: [ShelfCopy], _ money: KeyPath<ShelfCopy, Money?>) -> [ShelfCopy] {
        let ranks = CurrencyRanks(copies.compactMap { $0[keyPath: money] })
        return Self.stable(copies) { a, b in
            Self.unknownLast(a[keyPath: money], b[keyPath: money]) { ranks.comesFirst($0, $1, ascending: false) }
        }
    }

    private static func unknownLast<T>(_ a: T?, _ b: T?, _ comesFirst: (T, T) -> Bool) -> Bool {
        switch (a, b) {
        case let (a?, b?): comesFirst(a, b)
        case (_?, nil): true
        default: false
        }
    }

    private static func stable(_ copies: [ShelfCopy], _ comesFirst: (ShelfCopy, ShelfCopy) -> Bool) -> [ShelfCopy] {
        copies.enumerated().sorted { a, b in
            if comesFirst(a.element, b.element) { return true }
            return !comesFirst(b.element, a.element) && a.offset < b.offset
        }.map(\.element)
    }
}

/// Amounts in two currencies can't be compared: the one used most comes first, then the next.
public struct CurrencyRanks: Hashable, Sendable {
    private let order: [String: Int]

    public init(_ amounts: [Money]) {
        let uses = Dictionary(grouping: amounts, by: \.currency).mapValues(\.count)
        let sorted = uses.sorted { ($1.value, $0.key) < ($0.value, $1.key) }.map(\.key)
        order = Dictionary(uniqueKeysWithValues: sorted.enumerated().map { ($1, $0) })
    }

    public func comesFirst(_ a: Money, _ b: Money, ascending: Bool) -> Bool {
        let (rankA, rankB) = (order[a.currency] ?? .max, order[b.currency] ?? .max)
        if rankA != rankB { return rankA < rankB }
        return ascending ? a.cents < b.cents : a.cents > b.cents
    }
}

/// Finds copies by a few letters of anything on them, whatever the accents, capitals and punctuation, or by barcode.
public struct ShelfSearch: Sendable {
    private struct Entry { let copy: ShelfCopy, key: String, words: [String] }

    private let entries: [Entry]

    public init(_ copies: [ShelfCopy]) {
        entries = copies.map { copy in
            let platform = copy.platform.map { "\($0) \(Platform.named($0)?.label ?? "")" }
            return Entry(copy: copy, key: TitleKey.of(copy.title),
                         words: Self.words([copy.title, platform, copy.author, copy.tags, copy.place].compactMap(\.self).joined(separator: " ")))
        }
    }

    public func find(_ text: String) -> [ShelfCopy] {
        let all = Self.words(text)
        let named = all.filter { $0 != "the" }
        let asked = named.isEmpty ? all : named
        if asked.isEmpty { return entries.map(\.copy) }
        // "spiderman" is Spider-Man. A few letters only count at the start: "art" isn't in Smart.
        let key = TitleKey.of(text)
        let digits = text.filter { ("0"..."9").contains($0) }
        let code = Gtin.normalized(text) ?? (digits.count >= 6 && !text.contains(where: \.isLetter) ? digits : nil)
        return entries.filter { entry in
            asked.allSatisfy { word in entry.words.contains { $0.hasPrefix(word) } }
                || (key.count >= 2 && entry.key.hasPrefix(key)) || (key.count >= 5 && entry.key.contains(key))
                || (code.map { code in entry.copy.codes.contains { $0.hasPrefix(code) } } ?? false)
        }.map(\.copy)
    }

    private static func words(_ text: String) -> [String] {
        var plain = ""
        for scalar in text.lowercased().decomposedStringWithCanonicalMapping.unicodeScalars {
            if scalar.isLetterOrNumber {
                plain.unicodeScalars.append(scalar)
            } else if scalar.properties.generalCategory != .nonspacingMark, scalar != "'", scalar != "\u{2019}" {
                // Not the accent a letter had, or the apostrophe inside a word.
                plain += " "
            }
        }
        return plain.split(separator: " ").map(String.init)
    }
}

/// What the copies are worth together. A digital copy can't be sold, so it isn't counted (S-016).
public enum ShelfTotal {
    /// One amount for each currency, the one used most first.
    public static func of(_ copies: [ShelfCopy]) -> [Money] {
        let values = copies.filter { $0.status == .owned && $0.completeness != .digital }.compactMap(\.value)
        let ranks = CurrencyRanks(values)
        return Dictionary(grouping: values, by: \.currency).map { Money($1.reduce(0) { $0 + $1.cents }, $0) }
            .sorted { ranks.comesFirst($0, $1, ascending: false) }
    }
}
