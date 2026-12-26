import Foundation
import Testing
@testable import ColleciumKit

/// Reading Open Library's and Wikipedia's answers, on the cases the Kotlin side passes too.
struct OnlineTests {
    private let cases: [String: Any]

    init() throws { cases = try Online.json(try Shared.data("online.json")) }

    private func all(_ name: String) throws -> [[String: Any]] { try #require(cases[name] as? [[String: Any]]) }
    private func data(_ value: Any?) throws -> Data { try JSONSerialization.data(withJSONObject: try #require(value)) }

    @Test func booksFollowTheSharedCases() throws {
        for each in try all("books") {
            let typed = try #require(each["typed"] as? String)
            let finds = try #require(each["finds"] as? [[String: Any]]).map {
                NewItem(kind: .book, title: $0["title"] as? String ?? "", author: $0["author"] as? String, publisher: $0["publisher"] as? String,
                        year: $0["year"] as? Int, cover: $0["cover"] as? String)
            }
            #expect(try BookSearch.read(try data(each["answer"]), typed: typed) == finds)
        }
    }

    @Test func moviesFollowTheSharedCases() throws {
        for each in try all("movies") {
            let finds = try #require(each["finds"] as? [[String: Any]]).map {
                MovieSearch.Film(title: $0["title"] as? String ?? "", director: $0["director"] as? String, year: $0["year"] as? Int, cover: $0["cover"] as? String,
                                 english: $0["english"] as? String, isSeries: $0["isSeries"] as? Bool ?? false)
            }
            #expect(try MovieSearch.read(try data(each["answer"]), site: try #require(each["site"] as? String)) == finds)
        }
        for each in try #require(cases["directors"] as? [[Any]]) {
            #expect(MovieSearch.director(in: try #require(each[0] as? String), site: try #require(each[1] as? String)) == each[2] as? String)
        }
        for each in try #require(cases["titles"] as? [[String]]) { #expect(MovieSearch.title(in: each[0]) == each[1]) }
    }

    @Test func anAnswerThatCantBeReadIsAnError() {
        #expect(throws: Online.Failure.unreadable) { try BookSearch.read(Data("<html>".utf8), typed: "") }
        #expect(throws: Online.Failure.unreadable) { try MovieSearch.read(Data(#"{"error":{"code":"search-backend-error"}}"#.utf8), site: "en") }
    }

    /// French first, the very title before the others, and the poster from the English page.
    @Test func aFrenchSearchTakesThePosterFromTheEnglishPage() async throws {
        let french = #"{"query":{"pages":[{"pageid":1,"index":1,"title":"Autre port","description":"film sorti en 1999"},{"pageid":2,"index":2,"title":"Le Port","description":"film sorti en 2005","langlinks":[{"title":"The Harbor"}]}]}}"#
        let english = #"{"query":{"pages":[{"pageid":7,"title":"The Harbor","description":"2005 film by Ana Blé","thumbnail":{"width":2,"height":3}}]}}"#
        let search = MovieSearch { url in
            #expect(url.absoluteString.contains("Le%20Port") || url.host() == "en.wikipedia.org")
            return Data((url.host() == "fr.wikipedia.org" ? french : english).utf8)
        }
        #expect(try await search.search("Le Port", language: "fr") == [
            NewItem(kind: .movie, title: "Le Port", author: "Ana Blé", year: 2005, cover: "wikipedia-7.jpg"), NewItem(kind: .movie, title: "Autre port", year: 1999),
        ])
    }

    @Test func aSearchThatFailedOnWikipediasSideIsAskedAgain() async throws {
        let answers = Answers([#"{"error":{"code":"search-backend-error"}}"#, #"{"query":{"pages":[{"pageid":1,"index":1,"title":"The Harbor","description":"2005 film"}]}}"#])
        #expect(try await MovieSearch { _ in await answers.next() }.search("The Harbor", language: "en").map(\.title) == ["The Harbor"])
    }

    private actor Answers {
        private var left: [String]
        init(_ all: [String]) { left = all }
        func next() -> Data { Data(left.removeFirst().utf8) }
    }
}

struct AddingTests {
    private let library: Library

    init() throws { library = try Library(at: Shared.scratch().appending(path: "library.db")) }

    @Test func whatsAddedIsThereOnce() throws {
        let movie = NewItem(kind: .movie, title: "Paper Harbor", platform: "DVD", author: "Ana Blé", year: 2007, cover: "wikipedia-10.jpg")
        let first = try library.add(movie, isByHand: false)
        #expect(first.isNew)
        #expect(try library.add(movie, isByHand: false) == Library.Added(copy: first.copy, isNew: false))
        // Another format is another thing, and so is a remake.
        for change in [\NewItem.platform as WritableKeyPath] { var other = movie; other[keyPath: change] = "Blu-ray"; #expect(try library.add(other, isByHand: false).isNew) }
        var remake = movie
        remake.year = 1950
        #expect(try library.add(remake, isByHand: false).isNew)
        let copy = try #require(try library.shelf().first { $0.id == first.copy })
        #expect(copy.kind == .movie && copy.author == "Ana Blé" && copy.status == .owned && copy.addedOn != nil && !copy.isToReview)
        #expect(try library.item(copy.itemId)?.year == 2007)
    }

    @Test func aGameAddedByHandIsntToReview() throws {
        let game = NewItem(kind: .game, title: "Tin Keeper", platform: "Nintendo Switch")
        let added = try library.add(game, isByHand: true, country: "Canada")
        #expect(try library.shelf().map(\.isToReview) == [false])
        #expect(try library.add(NewItem(kind: .game, title: "TIN KEEPER", platform: "Nintendo Switch"), isByHand: true).copy == added.copy)
    }

    @Test func whatsOwnedCanBeWantedAgain() throws {
        let book = NewItem(kind: .book, title: "Été de papier", author: "Ana Blé")
        let owned = try library.add(book, isByHand: false)
        let wanted = try library.add(book, isByHand: false, status: .wanted)
        #expect(wanted.isNew && wanted.copy != owned.copy)
        #expect(try library.add(book, isByHand: false, status: .wanted).isNew == false)
        #expect(try library.shelf().first { $0.id == wanted.copy }?.addedOn == nil)
    }

    /// Android sells: here the copy leaves the collection, and the same book can be added again.
    @Test func whatWasSoldIsntHereAnymore() throws {
        let book = NewItem(kind: .book, title: "Été de papier", author: "Ana Blé")
        let first = try library.add(book, isByHand: false, status: .sold).copy
        #expect(try library.shelf().map(\.status) == [.sold])
        let again = try library.add(book, isByHand: false)
        #expect(again.isNew && again.copy != first)
        #expect(try library.add(book, isByHand: false).isNew == false)
    }

    @Test func aDeletedCopyComesBack() throws {
        let copy = try library.add(NewItem(kind: .book, title: "Seul"), isByHand: true).copy
        try library.setDeleted(copy, true)
        #expect(try library.shelf().isEmpty)
        try library.setDeleted(copy, false)
        #expect(try library.shelf().map(\.id) == [copy])
    }

    /// What the restore alert warns of.
    @Test func aBackupKnowsWhatItWouldLose() throws {
        _ = try library.add(NewItem(kind: .book, title: "Seul"), isByHand: true)
        let backup = try library.backup()
        _ = try library.add(NewItem(kind: .book, title: "Alone"), isByHand: true)
        #expect(backup.missing(from: try library.shelf()) == 1)
        #expect(try library.backup().missing(from: try library.shelf()) == 0)
        #expect(try Backup(reading: try library.backup().data()).copies == 2)
    }
}
