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
        for each in try all("googleBooks") {
            let finds = try #require(each["finds"] as? [[String: Any]]).map {
                NewItem(kind: .book, title: $0["title"] as? String ?? "", author: $0["author"] as? String, publisher: $0["publisher"] as? String,
                        year: $0["year"] as? Int, cover: $0["cover"] as? String)
            }
            #expect(try BookSearch.readGoogle(try data(each["answer"])) == finds)
        }
    }

    @Test func bookFactsFollowTheSharedCases() throws {
        func rows(_ name: String) throws -> [[Any]] { try #require(cases[name] as? [[Any]]) }
        for each in try rows("descriptions") { #expect(BookFactsSearch.clean(try #require(each[0] as? String)) == each[1] as? String) }
        for each in try rows("languages") { #expect(BookFactsSearch.language(of: try #require(each[0] as? String)) == each[1] as? String) }
        for each in try rows("genres") { #expect(BookFactsSearch.genres(in: try #require(each[0] as? [String])) == each[1] as? String) }
        for each in try rows("sources") {
            let parts = BookFacts.parts(try #require(each[0] as? String))
            #expect(parts.text == each[1] as? String && parts.page?.absoluteString == each[2] as? String)
        }
        for each in try all("facts") {
            let finds = try #require(each["finds"] as? [String: Any])
            let facts = BookFacts(pages: finds["pages"] as? Int, genres: finds["genres"] as? String, summary: finds["summary"] as? String, cover: finds["cover"] as? String)
            #expect(BookFactsSearch.read(edition: each["edition"] as? [String: Any], work: each["work"] as? [String: Any], language: try #require(each["language"] as? String)) == facts,
                    "\(each["about"] ?? "")")
        }
        for each in try all("works") {
            #expect(try BookFactsSearch.work(in: try data(each["answer"]), title: try #require(each["title"] as? String), author: try #require(each["author"] as? String)) == each["finds"] as? String)
        }
        for each in try all("articles") {
            let found = try BookFactsSearch.article(in: try data(each["answer"]), title: try #require(each["title"] as? String), author: try #require(each["author"] as? String),
                                                    language: try #require(each["language"] as? String))
            #expect(found == each["finds"] as? String, "\(each["about"] ?? "")")
        }
        for each in try all("googleFacts") {
            let finds = try #require(each["finds"] as? [String: Any])
            let facts = BookFacts(pages: finds["pages"] as? Int, genres: finds["genres"] as? String, summary: finds["summary"] as? String, cover: finds["cover"] as? String)
            #expect(try BookFactsSearch.readGoogle(try data(each["answer"]), title: try #require(each["title"] as? String), author: each["author"] as? String,
                                                   byIsbn: try #require(each["byIsbn"] as? Bool), language: try #require(each["language"] as? String)) == facts,
                    "\(each["about"] ?? "")")
        }
        for each in try all("appleBooks") {
            let finds = try #require(each["finds"] as? [String: Any])
            let facts = BookFacts(pages: finds["pages"] as? Int, genres: finds["genres"] as? String, summary: finds["summary"] as? String, cover: finds["cover"] as? String)
            #expect(try BookFactsSearch.readApple(try data(each["answer"]), title: try #require(each["title"] as? String), author: each["author"] as? String,
                                                  byIsbn: try #require(each["byIsbn"] as? Bool), language: try #require(each["language"] as? String)) == facts,
                    "\(each["about"] ?? "")")
        }
    }

    @Test func coverAddressesForGoogleAndAppleBooks() throws {
        #expect(Covers.address("googlebooks-Ab_12-c.jpg").absoluteString == "https://books.google.com/books/content?id=Ab_12-c&printsec=frontcover&img=1&zoom=1")
        #expect(Covers.address("applebooks-987654.jpg").absoluteString == "https://itunes.apple.com/lookup?id=987654&country=CA")
        let art = try Covers.appleArtwork(in: Data(#"{"results":[{"artworkUrl100":"https://is1-ssl.mzstatic.com/image/thumb/100x100bb.jpg"}]}"#.utf8))
        #expect(art?.absoluteString == "https://is1-ssl.mzstatic.com/image/thumb/600x600bb.jpg")
        let apple = try BookSearch.readApple(Data(#"{"results":[{"trackId":42,"trackName":"Été de papier","artistName":"Ana Blé","releaseDate":"2020-01-30T08:00:00Z","artworkUrl100":"https://example.com/100x100bb.jpg"}]}"#.utf8))
        #expect(apple == [NewItem(kind: .book, title: "Été de papier", author: "Ana Blé", year: 2020, cover: "applebooks-42.jpg")])
    }

    /// By its number, then its work, then Wikipedia for the language. What isn't there isn't an error; no network is.
    @Test func aBookIsAskedAboutStepByStep() async throws {
        let asked = LibraryTests.Counter()
        let search = BookFactsSearch(fetch: { url in
            await asked.add(url)
            switch url.path() {
            case "/isbn/9780000000002.json": return Data(#"{"works":[{"key":"/works/OL7W"}],"number_of_pages":212}"#.utf8)
            case "/works/OL7W.json": return Data(#"{"location":"/works/OL8W"}"#.utf8)
            case "/works/OL8W.json": return Data(#"{"subjects":["Fantasy"],"covers":[5]}"#.utf8)
            case "/w/api.php": return Data("{}".utf8)
            default: throw url.path().hasPrefix("/isbn/") ? Online.Failure.missing as any Error : URLError(.notConnectedToInternet)
            }
        }, pace: .zero)
        let facts = try await search.find(IncompleteBook(id: "i", title: "Zinc Tides", author: "Ana Blé", isbn: "9780000000002"), language: "fr")
        #expect(facts == BookFacts(pages: 212, genres: "Fantasy", cover: "openlibrary-5.jpg"))
        #expect(await asked.urls.map { $0.host() }.suffix(1) == ["fr.wikipedia.org"])
        #expect(try await search.find(IncompleteBook(id: "i", title: "Seul", author: nil, isbn: "9780000000019"), language: "en") == BookFacts())
        await #expect(throws: URLError.self) { try await search.find(IncompleteBook(id: "i", title: "Seul", author: "Ana Blé", isbn: nil), language: "en") }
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

    @Test func aBookGetsWhatItLacksAndNothingElse() throws {
        let copy = try library.add(NewItem(kind: .book, title: "Zinc Tides", author: "Ana Blé", cover: "photo-1.heic"), isByHand: true)
        let item = try #require(try library.shelf().first { $0.id == copy.copy }?.itemId), month = Date.now - 30 * 24 * 3600
        let book = try #require(try library.booksToComplete(since: month).first)
        #expect(try library.complete(book, with: BookFacts(pages: 212, summary: "A map.", cover: "openlibrary-5.jpg")))
        let filled = try #require(try library.item(item))
        #expect(filled.pages == 212 && filled.summary == "A map." && filled.genres == nil && filled.cover == "photo-1.heic")
        // Its genres aren't known: asked again in a month, not before.
        #expect(try library.booksToComplete(since: month).isEmpty)
        #expect(try library.booksToComplete(since: .now + 60).count == 1)
        #expect(try library.complete(book, with: BookFacts()) == false)
        // A cover taken off comes back.
        try library.setCover(item, nil)
        #expect(try library.booksToComplete(since: month).count == 1)
        let backup = try library.backup()
        try library.restore(backup)
        #expect(try library.item(item)?.summary == "A map.")
    }

    @Test func lookedUpAgainItIsReplacedButNotItsCover() throws {
        _ = try library.add(NewItem(kind: .book, title: "Zinc Tides", author: "Ana Blé", cover: "photo-1.heic"), isByHand: true)
        _ = try library.add(NewItem(kind: .book, title: "Seul"), isByHand: true)
        let start = Date.now, book = try #require(try library.booksToRefresh(since: start).first)
        #expect(try library.bookDetails(since: start) == BookDetails(all: 2, findable: 1, left: 1, without: try ["Seul", "Zinc Tides"].map { title in try #require(try library.bookDetails(since: nil).without.first { $0.title == title }) }))
        let facts = BookFacts(pages: 212, genres: "Fantasy", summary: "A map.", cover: "openlibrary-5.jpg")
        #expect(try library.complete(book, with: facts))
        #expect(try library.booksToRefresh(since: start).isEmpty)
        #expect(try library.complete(book, with: facts, replaces: true) == false)
        #expect(try library.complete(book, with: BookFacts(summary: "Une carte.", cover: "openlibrary-9.jpg"), replaces: true))
        let item = try #require(try library.item(book.id))
        // What wasn't found stays.
        #expect(item.pages == 212 && item.genres == "Fantasy" && item.summary == "Une carte." && item.cover == "photo-1.heic")
        #expect(try library.bookDetails(since: start).without.map(\.title) == ["Seul"])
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
