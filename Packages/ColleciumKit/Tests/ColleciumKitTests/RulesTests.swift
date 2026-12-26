import Foundation
import Testing
@testable import ColleciumKit

struct RulesTests {
    @Test func titlesFollowTheSharedCases() throws {
        struct Case: Decodable { let title, key, bare: String }
        let cases: [Case] = try Shared.json("title-keys.json")
        #expect(cases.count >= 10)
        for each in cases {
            #expect(TitleKey.of(each.title) == each.key, "\(each.title)")
            #expect(TitleKey.bare(each.title) == each.bare, "\(each.title)")
        }
    }

    @Test func platformsAreTheSameOnBothSides() throws {
        struct Case: Decodable, Equatable { let catalogName, label, symbol, color: String }
        let cases: [Case] = try Shared.json("platforms.json")
        #expect(Platform.all.map { Case(catalogName: $0.catalogName, label: $0.label, symbol: $0.symbol, color: String(format: "%06X", $0.color)) } == cases)
    }

    private struct Shelf: Decodable {
        struct Amount: Decodable {
            let money: Money
            init(from decoder: any Decoder) throws {
                var list = try decoder.unkeyedContainer()
                money = Money(try list.decode(Int64.self), try list.decode(String.self))
            }
        }
        struct Copy: Decodable { let title: String; let platform, author, addedOn, tags: String?; let paid, value: Amount?; let codes: [String]? }
        struct Search: Decodable { let text: String; let finds: [Int] }
        struct Sort: Decodable { let by: String; let order: [Int] }
        let copies: [Copy], searches: [Search], sorts: [Sort]

        var shelf: [ShelfCopy] {
            copies.enumerated().map { index, copy in
                ShelfCopy(id: "\(index)", itemId: "\(index)", title: copy.title, platform: copy.platform, addedOn: copy.addedOn.flatMap { Day($0) },
                          paid: copy.paid?.money, value: copy.value?.money, tags: copy.tags, codes: copy.codes ?? [], author: copy.author)
            }
        }
    }

    @Test func searchAndSortFollowTheSharedCases() throws {
        let cases: Shelf = try Shared.json("shelf.json")
        let search = ShelfSearch(cases.shelf)
        for each in cases.searches { #expect(search.find(each.text).map(\.id) == each.finds.map(String.init), "\(each.text)") }
        #expect(cases.sorts.count == ShelfSort.allCases.count)
        for each in cases.sorts { #expect(ShelfSort(rawValue: each.by)?.of(cases.shelf).map(\.id) == each.order.map(String.init), "\(each.by)") }
    }

    @Test func theTotalLeavesOutDigitalAndWantedCopies() {
        func copy(_ id: String, _ value: Money, _ completeness: Completeness = .new, _ status: CopyStatus = .owned) -> ShelfCopy {
            ShelfCopy(id: id, itemId: id, title: id, status: status, completeness: completeness, value: value)
        }
        let shelf = [copy("a", Money(1000, "CAD")), copy("b", Money(250, "CAD")), copy("c", Money(900000, "JPY")),
                     copy("d", Money(5000, "CAD"), .digital), copy("e", Money(7000, "CAD"), .new, .wanted)]
        #expect(ShelfTotal.of(shelf) == [Money(1250, "CAD"), Money(900000, "JPY")])
    }

    @Test func amountsAndDaysReadAsTheyDoHere() {
        let quebec = Locale(identifier: "fr_CA")
        #expect(Money(10522, "CAD").text(quebec).filter { !$0.isWhitespace } == "105,22$")
        #expect(Day("2026-12-25")?.text(Locale(identifier: "en_CA")).contains("25") == true)
        #expect(Day("yesterday") == nil)
    }
}
