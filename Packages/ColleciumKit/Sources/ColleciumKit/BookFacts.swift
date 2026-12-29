import Foundation

/// What's known of a book besides its name. The summary can end with the page it's from: see parts.
public struct BookFacts: Equatable, Sendable {
    public var pages: Int?
    public var genres: String?
    public var summary: String?
    public var cover: String?

    public init(pages: Int? = nil, genres: String? = nil, summary: String? = nil, cover: String? = nil) {
        self.pages = pages
        self.genres = genres
        self.summary = summary
        self.cover = cover
    }

    var isComplete: Bool { pages != nil && genres != nil && summary != nil && cover != nil }

    func merging(_ other: BookFacts) -> BookFacts {
        BookFacts(pages: pages ?? other.pages, genres: genres ?? other.genres, summary: summary ?? other.summary, cover: cover ?? other.cover)
    }

    /// A summary's text, and the Wikipedia page to name under it when it's from there.
    public static func parts(_ summary: String) -> (text: String, page: URL?) {
        guard let cut = summary.range(of: "\n\n", options: .backwards), Pattern(#"^https://[a-z]+\.wikipedia\.org/\S+$"#).matches(String(summary[cut.upperBound...])),
              let page = URL(string: String(summary[cut.upperBound...])) else { return (summary, nil) }
        return (String(summary[..<cut.lowerBound]), page)
    }
}

/// A book something isn't known of. isbn when its barcode was scanned or typed.
public struct IncompleteBook: Equatable, Sendable {
    public let id: String
    public let title: String
    public let author: String?
    public let isbn: String?

    /// A title alone is the name of too many books.
    public var canBeFound: Bool { isbn != nil || author != nil }
}

/// One matching edition or cover from an online source, so the person can pick the one they own.
public struct BookCandidate: Equatable, Hashable, Identifiable, Sendable {
    public let id: String
    public let title: String
    public let author: String?
    public let publisher: String?
    public let year: Int?
    public let pages: Int?
    public let genres: String?
    public let summary: String?
    public let cover: String?
    public let source: String

    public init(id: String, title: String, author: String? = nil, publisher: String? = nil, year: Int? = nil, pages: Int? = nil,
                genres: String? = nil, summary: String? = nil, cover: String? = nil, source: String) {
        self.id = id
        self.title = title
        self.author = author
        self.publisher = publisher
        self.year = year
        self.pages = pages
        self.genres = genres
        self.summary = summary
        self.cover = cover
        self.source = source
    }

    public var facts: BookFacts { BookFacts(pages: pages, genres: genres, summary: summary, cover: cover) }
}

/// The books there are, those that can be looked up, those still to be, and the ones without a description, by title.
public struct BookDetails: Equatable, Sendable {
    public var all = 0, findable = 0, left = 0
    public var without: [IncompleteBook] = []

    public init() {}
    init(all: Int, findable: Int, left: Int, without: [IncompleteBook]) { (self.all, self.findable, self.left, self.without) = (all, findable, left, without) }
}

/// A book's description, page count, genres and a cover: Open Library's, then Wikipedia's description when that one isn't
/// in the person's language. Only the book's number, or its title and author, are sent. Throws when a service can't be
/// reached. Android's BookFacts.kt reads the answers the same way: shared/online.json holds both to it.
public actor BookFactsSearch {
    public static let shared = BookFactsSearch(fetch: Online.get)

    private let fetch: Online.Fetch
    private let pace: Duration
    private var next = ContinuousClock.now

    init(fetch: @escaping Online.Fetch, pace: Duration = .seconds(1)) {
        self.fetch = fetch
        self.pace = pace
    }

    public func find(_ book: IncompleteBook, language: String, googleBooksKey: String? = nil) async throws -> BookFacts {
        var facts = BookFacts()
        if let key = googleBooksKey?.trimmingCharacters(in: .whitespacesAndNewlines), !key.isEmpty {
            if let address = Self.googleAddress(book, language: language, key: key), let data = try? await get(address) {
                if let found = try? Self.readGoogle(data, title: book.title, author: book.author, byIsbn: book.isbn != nil, language: language) {
                    facts = facts.merging(found)
                }
            }
        }
        if !facts.isComplete {
            var edition: [String: Any]?, key: String?
            if let isbn = book.isbn, let data = try await get("\(Self.library)/isbn/\(isbn).json") {
                edition = try Online.json(data)
                key = Self.work(of: edition)
            }
            // Without a number, the title and the author have to be the book's.
            if key == nil, let author = book.author, let data = try await get(Self.searchAddress(book.title, author)) { key = try Self.work(in: data, title: book.title, author: author) }
            var work: [String: Any]?
            if let key { work = try await get("\(Self.library)\(key).json").map(Online.json) }
            // Two works that were made one.
            if let moved = work?["location"] as? String, moved.hasPrefix("/works/") { work = try await get("\(Self.library)\(moved).json").map(Online.json) }
            facts = facts.merging(Self.read(edition: edition, work: work, language: language))
        }
        if facts.summary == nil || facts.cover == nil || facts.genres == nil {
            if let isbn = book.isbn, let data = try? await get(Self.appleIsbnAddress(isbn)),
               let found = try? Self.readApple(data, title: book.title, author: book.author, byIsbn: true, language: language) {
                facts = facts.merging(found)
            }
            if (facts.summary == nil || facts.cover == nil || facts.genres == nil), let author = book.author,
               let data = try? await get(Self.appleSearchAddress(book.title, author)),
               let found = try? Self.readApple(data, title: book.title, author: author, byIsbn: false, language: language) {
                facts = facts.merging(found)
            }
        }
        if facts.summary == nil, let author = book.author, let data = try await get(Self.articleAddress(book.title, author, language)) {
            facts.summary = try Self.article(in: data, title: book.title, author: author, language: language)
        }
        return facts
    }

    /// Matching editions and covers across Google Books, Apple Books and Open Library, for the person to pick from.
    public func candidates(for book: IncompleteBook, language: String, googleBooksKey: String? = nil) async throws -> [BookCandidate] {
        var found: [BookCandidate] = []
        var anySucceeded = false
        var lastError: Error?

        if let key = googleBooksKey?.trimmingCharacters(in: .whitespacesAndNewlines), !key.isEmpty,
           let address = Self.googleAddress(book, language: language, key: key) {
            do {
                if let data = try await get(address) {
                    found += try Self.googleCandidates(in: data, language: language)
                    anySucceeded = true
                }
            } catch { lastError = error }
        }

        if let isbn = book.isbn {
            do {
                if let data = try await get(Self.appleIsbnAddress(isbn)) {
                    found += try Self.appleCandidates(in: data, language: language)
                    anySucceeded = true
                }
            } catch { lastError = error }
        }
        if let author = book.author {
            do {
                if let data = try await get(Self.appleSearchAddress(book.title, author)) {
                    found += try Self.appleCandidates(in: data, language: language)
                    anySucceeded = true
                }
            } catch { lastError = error }
        } else if book.isbn == nil {
            do {
                if let data = try await get(BookSearch.appleAddress(book.title).absoluteString) {
                    found += try Self.appleCandidates(in: data, language: language)
                    anySucceeded = true
                }
            } catch { lastError = error }
        }

        do {
            let query = book.isbn ?? [book.title, book.author.map(Self.first(of:))].compactMap(\.self).joined(separator: " ")
            if let data = try await get(BookSearch.address(query, language: language).absoluteString) {
                found += try Self.openLibraryCandidates(in: data, typed: book.title)
                anySucceeded = true
            }
        } catch { lastError = error }

        if !anySucceeded, let lastError { throw lastError }
        return found.uniqued()
    }

    private static let library = "https://openlibrary.org"

    static func googleAddress(_ book: IncompleteBook, language: String, key: String) -> String? {
        if let isbn = book.isbn {
            return "https://www.googleapis.com/books/v1/volumes?q=isbn:\(Online.encoded(isbn))&maxResults=5&key=\(Online.encoded(key))"
        }
        guard let author = book.author else { return nil }
        let query = "intitle:\(book.title) inauthor:\(first(of: author))"
        return "https://www.googleapis.com/books/v1/volumes?q=\(Online.encoded(query))&langRestrict=\(site(language))&maxResults=5&key=\(Online.encoded(key))"
    }

    static func appleIsbnAddress(_ isbn: String) -> String {
        "https://itunes.apple.com/lookup?isbn=\(Online.encoded(isbn))&country=CA"
    }

    static func appleSearchAddress(_ title: String, _ author: String) -> String {
        "https://itunes.apple.com/search?term=\(Online.encoded("\(title) \(first(of: author))"))&country=CA&media=ebook&limit=5"
    }

    private static func searchAddress(_ title: String, _ author: String) -> String {
        "\(library)/search.json?title=\(Online.encoded(title))&author=\(Online.encoded(first(of: author)))&limit=5&fields=key,title,author_name,editions,editions.title"
    }

    private static func articleAddress(_ title: String, _ author: String, _ language: String) -> String {
        "https://\(site(language)).wikipedia.org/w/api.php?action=query&format=json&formatversion=2&generator=search&gsrnamespace=0&gsrlimit=20"
            + "&gsrsearch=\(Online.encoded("intitle:\"\(title.replacing("\"", with: " "))\" \(first(of: author))"))&prop=extracts%7Cdescription%7Cinfo&exintro=1&explaintext=1&exlimit=20&inprop=url"
    }

    private static func site(_ language: String) -> String { language == "fr" ? "fr" : "en" }
    private static func first(of author: String) -> String { (author.split(separator: ",").first.map(String.init) ?? "").trimmingCharacters(in: .whitespaces) }

    /// Nil when there's nothing at that address. One request a second: these services are free, and ask for it.
    private func get(_ address: String) async throws -> Data? {
        guard let url = URL(string: address) else { return nil }
        for _ in 0..<3 {
            let turn = max(next, .now)
            next = turn + pace
            try await Task.sleep(until: turn)
            do { return try await fetch(url) } catch Online.Failure.missing { return nil } catch Online.Failure.busy(let seconds) {
                try await Task.sleep(for: .seconds(min(max(seconds, 1), 20)))
            }
        }
        throw Online.Failure.busy(20)
    }

    // MARK: Reading the answers

    static func work(of edition: [String: Any]?) -> String? {
        ((edition?["works"] as? [Any])?.first as? [String: Any]).flatMap { text($0["key"]) }.flatMap { $0.hasPrefix("/works/") ? $0 : nil }
    }

    /// The work of that title, by that author.
    static func work(in search: Data, title: String, author: String) throws -> String? {
        let works = (try Online.json(search)["docs"] as? [Any] ?? []).compactMap { $0 as? [String: Any] }
        let work = works.first { work in
            let editions = (work["editions"] as? [String: Any])?["docs"] as? [Any] ?? []
            let titles = ([work["title"]] + editions.map { ($0 as? [String: Any])?["title"] }).compactMap(text)
            return titles.contains { TitleKey.of($0) == TitleKey.of(title) } && (work["author_name"] as? [Any] ?? []).compactMap(text).contains { isNamed(author, in: $0) }
        }
        return text(work?["key"]).flatMap { $0.hasPrefix("/works/") ? $0 : nil }
    }

    /// The edition's own before the work's, which every edition shares.
    static func read(edition: [String: Any]?, work: [String: Any]?, language: String) -> BookFacts {
        let both = [edition, work].compactMap(\.self)
        let summaries = both.compactMap { text($0["description"]) ?? text(($0["description"] as? [String: Any])?["value"]) }.compactMap(clean)
        let subjects: [Any] = both.flatMap { book -> [Any] in book["subjects"] as? [Any] ?? [] }
        return BookFacts(
            pages: (edition?["number_of_pages"] as? Int).flatMap { (1...20_000).contains($0) ? $0 : nil },
            genres: genres(in: subjects.compactMap(text)),
            summary: summaries.first { Self.language(of: $0) == site(language) },
            cover: both.lazy.compactMap { ($0["covers"] as? [Any] ?? []).lazy.compactMap { $0 as? Int }.first { $0 > 0 } }.first.map { "openlibrary-\($0).jpg" }
        )
    }

    static func readGoogle(_ answer: Data, title: String, author: String?, byIsbn: Bool, language: String) throws -> BookFacts {
        let items = (try Online.json(answer)["items"] as? [Any] ?? []).compactMap { $0 as? [String: Any] }
        let matched = items.filter { item in
            guard let info = item["volumeInfo"] as? [String: Any] else { return false }
            if byIsbn { return true }
            guard let name = text(info["title"]), matchesTitle(name, title) else { return false }
            let authors = (info["authors"] as? [Any] ?? []).compactMap(text).joined(separator: " ")
            return author.map { isNamed($0, in: authors) } ?? true
        }
        return matched.reduce(BookFacts()) { facts, item in
            guard let info = item["volumeInfo"] as? [String: Any] else { return facts }
            let categories = (info["categories"] as? [Any] ?? []).compactMap(text)
            let summary = text(info["description"]).flatMap(clean).flatMap { Self.language(of: $0) == site(language) ? $0 : nil }
            let images = info["imageLinks"] as? [String: Any]
            let cover = (images?.isEmpty == false ? text(item["id"]) : nil).flatMap { googleId.matches($0) ? "googlebooks-\($0).jpg" : nil }
            return facts.merging(BookFacts(
                pages: (info["pageCount"] as? Int).flatMap { (1...20_000).contains($0) ? $0 : nil },
                genres: genres(in: categories),
                summary: summary,
                cover: cover
            ))
        }
    }

    static func readApple(_ answer: Data, title: String, author: String?, byIsbn: Bool, language: String) throws -> BookFacts {
        let results = (try Online.json(answer)["results"] as? [Any] ?? []).compactMap { $0 as? [String: Any] }
        let matched = results.filter { result in
            if byIsbn { return true }
            guard let name = text(result["trackName"]), matchesTitle(name, title) else { return false }
            let artist = text(result["artistName"]) ?? ""
            return author.map { isNamed($0, in: artist) } ?? true
        }
        return matched.reduce(BookFacts()) { facts, result in
            let categories = (result["genres"] as? [Any] ?? []).compactMap(text)
            let summary = text(result["description"]).flatMap(clean).flatMap { Self.language(of: $0) == site(language) ? $0 : nil }
            let hasArt = text(result["artworkUrl100"]) != nil || text(result["artworkUrl60"]) != nil
            let cover = hasArt ? (result["trackId"] as? Int).flatMap { $0 > 0 ? "applebooks-\($0).jpg" : nil } : nil
            return facts.merging(BookFacts(pages: nil, genres: genres(in: categories), summary: summary, cover: cover))
        }
    }

    static func googleCandidates(in answer: Data, language: String) throws -> [BookCandidate] {
        let items = (try Online.json(answer)["items"] as? [Any] ?? []).compactMap { $0 as? [String: Any] }
        return items.compactMap { item -> BookCandidate? in
            guard let info = item["volumeInfo"] as? [String: Any], let title = text(info["title"]) else { return nil }
            let categories = (info["categories"] as? [Any] ?? []).compactMap(text)
            let summary = text(info["description"]).flatMap(clean).flatMap { Self.language(of: $0) == site(language) ? $0 : nil }
            let images = info["imageLinks"] as? [String: Any]
            let id = text(item["id"]) ?? title
            let cover = (images?.isEmpty == false && googleId.matches(id)) ? "googlebooks-\(id).jpg" : nil
            let authors = (info["authors"] as? [Any] ?? []).compactMap(text).prefix(3).joined(separator: ", ")
            let year = text(info["publishedDate"]).flatMap { Pattern(#"(?<!\d)(1[4-9]|20)\d\d(?!\d)"#).first(in: $0)?[0] }.flatMap(Int.init)
            return BookCandidate(
                id: "google-\(id)", title: title, author: authors.isEmpty ? nil : authors, publisher: text(info["publisher"]), year: year,
                pages: (info["pageCount"] as? Int).flatMap { (1...20_000).contains($0) ? $0 : nil }, genres: genres(in: categories),
                summary: summary, cover: cover, source: "Google Books"
            )
        }
    }

    static func appleCandidates(in answer: Data, language: String) throws -> [BookCandidate] {
        let results = (try Online.json(answer)["results"] as? [Any] ?? []).compactMap { $0 as? [String: Any] }
        return results.compactMap { result -> BookCandidate? in
            guard let title = text(result["trackName"]) else { return nil }
            let categories = (result["genres"] as? [Any] ?? []).compactMap(text)
            let summary = text(result["description"]).flatMap(clean).flatMap { Self.language(of: $0) == site(language) ? $0 : nil }
            let hasArt = text(result["artworkUrl100"]) != nil || text(result["artworkUrl60"]) != nil
            let trackId = result["trackId"] as? Int ?? 0
            let cover = (hasArt && trackId > 0) ? "applebooks-\(trackId).jpg" : nil
            let year = text(result["releaseDate"]).flatMap { Pattern(#"(?<!\d)(1[4-9]|20)\d\d(?!\d)"#).first(in: $0)?[0] }.flatMap(Int.init)
            return BookCandidate(
                id: "apple-\(trackId > 0 ? String(trackId) : title)", title: title, author: text(result["artistName"]),
                publisher: nil, year: year, pages: nil, genres: genres(in: categories), summary: summary, cover: cover, source: "Apple Books"
            )
        }
    }

    static func openLibraryCandidates(in answer: Data, typed: String) throws -> [BookCandidate] {
        try BookSearch.read(answer, typed: typed).prefix(8).enumerated().map { index, item in
            BookCandidate(
                id: "ol-\(item.cover ?? "\(index)-\(item.title)")", title: item.title, author: item.author,
                publisher: item.publisher, year: item.year, pages: nil, genres: nil, summary: nil, cover: item.cover, source: "Open Library"
            )
        }
    }

    private static func matchesTitle(_ candidate: String, _ expected: String) -> Bool {
        let key = TitleKey.of(expected)
        if TitleKey.of(candidate) == key { return true }
        if let cut = candidate.firstIndex(of: ":") { return TitleKey.of(String(candidate[..<cut])) == key }
        return false
    }

    /// The article about the book itself, not its film or its author, with its address as the last line.
    static func article(in answer: Data, title: String, author: String, language: String) throws -> String? {
        let pages = ((try Online.json(answer)["query"] as? [String: Any])?["pages"] as? [Any] ?? []).compactMap { $0 as? [String: Any] }
        for page in pages.sorted(by: { $0["index"] as? Int ?? .max < $1["index"] as? Int ?? .max }) {
            guard let name = text(page["title"]), let extract = text(page["extract"]), let address = text(page["fullurl"]) else { continue }
            let about = text(page["description"])
            guard TitleKey.of(Pattern(#" \([^)]*\)$"#).removed(from: name)) == TitleKey.of(title), isNamed(author, in: "\(about ?? "") \(extract)"), !list.matches(extract) else { continue }
            // What it's said to be, up to what it's from: "a film based on the novel" is a film, and "a series after the novels" isn't a book.
            guard let said = about ?? isA.first(in: String(extract.prefix(400)))?[1] else { continue }
            let what = from.upToFirst(in: said), isFrench = site(language) == "fr"
            guard (isFrench ? frenchBookWords : bookWords).matches(what), !(isFrench ? frenchOtherWords : otherWords).matches(what) else { continue }
            return opening(of: extract).map { "\($0)\n\n\(address)" }
        }
        return nil
    }

    /// Its first paragraphs, enough to say what the book is.
    private static func opening(of text: String) -> String? {
        var kept: [String] = []
        for paragraph in text.split(whereSeparator: \.isNewline).map({ oneLine($0) }) where !paragraph.isEmpty {
            if kept.reduce(0, { $0 + $1.count }) >= 300 { break }
            kept.append(paragraph)
        }
        let all = kept.joined(separator: "\n\n")
        return all.count >= shortest ? all : nil
    }

    /// Open Library's are typed by its readers, with links, stars and lists of other editions. Nil when little is left.
    static func clean(_ text: String) -> String? {
        var rest = ending.upToFirst(in: text.replacing("\r\n", with: "\n").replacing("\r", with: "\n"))
        rest = breaks.replaced(in: rest, with: " ")
        for (mark, plain) in marks { rest = mark.replaced(in: rest, with: plain) }
        rest = rest.replacing("&apos;", with: "'").replacing("&#39;", with: "'").replacing("&quot;", with: "\"")
            .replacing("&nbsp;", with: " ").replacing("&lt;", with: "<").replacing("&gt;", with: ">").replacing("&amp;", with: "&")
        rest = Pattern(#"\n\s*\n"#).replaced(in: rest, with: "\u{0}")
        let all = rest.split(separator: "\u{0}").map { oneLine($0) }.filter { !$0.isEmpty }.joined(separator: "\n\n")
        return all.count >= shortest ? all : nil
    }

    private static func oneLine(_ text: some StringProtocol) -> String { text.split(whereSeparator: \.isWhitespace).joined(separator: " ") }

    /// By its smallest words. Nil when it can't be told.
    static func language(of text: String) -> String? {
        let words = text.lowercased().split { !$0.isLetter }.map(String.init)
        let counts = smallWords.map { small in (language: small.0, count: words.count { small.1.contains($0) }) }.sorted { $0.count > $1.count }
        return counts[0].count >= 3 && counts[0].count > counts[1].count ? counts[0].language : nil
    }

    /// Up to three, the most said first, in the words the app can translate. Readers file a book under dozens of subjects.
    static func genres(in subjects: [String]) -> String? {
        let plain = subjects.map { $0.lowercased() }.filter { !notGenres.matches($0) }
        let counts = genres.enumerated().map { (order: $0, name: $1.0, count: plain.count(where: $1.1.matches)) }.filter { $0.count > 0 }.sorted { ($1.count, $0.order) < ($0.count, $1.order) }
        // One reader's word among dozens says little, and a novel is also filed under the comics made from it.
        guard let top = counts.first?.count, top > 1 || subjects.count <= 20 else { return nil }
        return counts.filter { $0.count * 2 >= top && ($0.name != "Comics" || $0.count == top) }.prefix(3).map(\.name).joined(separator: "; ")
    }

    /// True when the last name of the first author is in the text.
    private static func isNamed(_ author: String, in text: String) -> Bool {
        guard let name = first(of: author).split(separator: " ").last.map({ plain(String($0)) }), !name.isEmpty else { return false }
        return plain(text).contains(name)
    }

    private static func plain(_ text: String) -> String {
        var plain = String.UnicodeScalarView()
        plain.append(contentsOf: text.decomposedStringWithCanonicalMapping.lowercased().unicodeScalars.filter(\.isLetterOrNumber))
        return String(plain)
    }

    private static func text(_ value: Any?) -> String? { (value as? String).flatMap { $0.allSatisfy(\.isWhitespace) ? nil : $0 } }

    private static let shortest = 40
    private static let googleId = Pattern(#"^[A-Za-z0-9_-]+$"#)
    private static let breaks = Pattern(#"<br\s*/?>|</p>"#, ignoringCase: true)
    private static let list = Pattern(#"may (also )?refer to|peut (aussi )?(désigner|faire référence)"#, ignoringCase: true)
    /// The first sentence says it: "Zinc Tides is a 2007 novel".
    private static let isA = Pattern(#"(?s)\b(?:is|was|est|était) (?:an?|the|une?|le|la|l['’]) ?(.{1,90})"#, ignoringCase: true)
    private static let from = Pattern(#" (by|based|directed|adapted|d'après|adapté|basé|réalisé) "#, ignoringCase: true)
    private static let ending = Pattern(#"(^|\n)\s*(-{3,}|_{3,}|\*{3,}|\[\d+\]:|\(?\[source\]|(also )?contain(s|ed) in|contains:|see also)"#, ignoringCase: true)
    private static let marks = [
        (Pattern(#"\(\[source\][^)\n]*\)?\)"#, ignoringCase: true), ""), (Pattern(#"\[([^\]\n]+)\]\([^)\n]*\)"#), "$1"), (Pattern(#"\[([^\]\n]+)\]\[\d+\]"#), "$1"),
        (Pattern(#"<[^>\n]+>"#), ""), (Pattern(#"\*+"#), ""), (Pattern(#"(?<![\p{L}\p{N}])_+|_+(?![\p{L}\p{N}])"#), ""), (Pattern(#"(^|\n)#+ "#), "$1"),
        (Pattern(#"[\s(—–-]*back cover\)?[\s.]*$"#, ignoringCase: true), ""), (Pattern(#"[\s—–-]+$"#), ""),
    ]
    private static let bookWords = Pattern(#"\b(novels?|novella|book|volume|memoirs?|comics?|manga|poems?|poetry|play|short stor(y|ies)|anthology|(auto)?biography|essays?|treatise|fable|fairy tale)\b"#, ignoringCase: true)
    private static let otherWords = Pattern(#"\b(films?|movie|television|TV|video game|miniseries|album|musical|song)\b"#, ignoringCase: true)
    private static let frenchBookWords = Pattern(#"\b(romans?|livre|tome|volume|bande dessinée|nouvelles?|recueil|essai|conte|pièce de théâtre|manga|récit|poèmes?|(auto)?biographie|mémoires|album)\b"#, ignoringCase: true)
    private static let frenchOtherWords = Pattern(#"\b(film|téléfilm|série télévisée|jeu vidéo|chanson|comédie musicale)\b"#, ignoringCase: true)
    private static let notGenres = Pattern("criticism|in literature|in motion pictures|adaptations|readers|accessible book|large type|award|nyt:|reviewed")

    private static let smallWords: [(String, Set<String>)] = [
        ("en", "the and of to is with his her that from by as it for was are they who this"),
        ("fr", "le la les des du et est une dans qui que pour sur il elle au aux avec son sa ses ce cette par d l qu"),
        ("es", "el la los las del y una que en por con su sus para se es al lo como más"),
        ("de", "der die das und ist ein eine mit den von zu dem sich auf im nicht wird er sie"),
        ("it", "il la di che è della gli un per una nel con sono del e i le si da l"),
        ("pt", "o a os as uma não em com para do da que seu sua e um no na dos"),
        ("nl", "de het een van en dat met zijn in op is te voor die niet"),
    ].map { ($0, Set($1.split(separator: " ").map(String.init))) }

    private static let genres: [(String, Pattern)] = [
        ("Fantasy", #"\bfantasy\b|fantastique"#), ("Science Fiction", #"science[- ]fiction"#), ("Mystery", #"\b(mystery|detective)\b"#),
        ("Thriller", #"\b(thrillers?|suspense)\b"#), ("Horror", #"\bhorror\b"#), ("Romance", #"\bromance\b(?! (literature|languages?))|\blove stories\b"#),
        ("Historical Fiction", #"historical fiction|fiction, historical"#), ("Comics", #"\b(comics|comic books|graphic novels|manga|bandes dessinées)\b"#), ("Children’s Books", #"\bjuvenile\b|children's (fiction|stories|literature|books)"#),
        ("Short Stories", #"short stories"#), ("Poetry", #"\bpoetry\b"#), ("Theater", #"^drama$|\bplays\b"#),
        ("Humor", #"\bhumou?r(ous)?\b"#), ("Biography", #"\b(auto)?biograph(y|ies)\b|\bmemoirs?\b"#), ("History", #"^(world )?history\b(?! and)|^civilization\b"#),
        ("Science", #"^(science|physics|astronomy|biology|mathematics)\b(?![- ]fiction)"#), ("Philosophy", #"^philosophy\b"#), ("Psychology", #"^psychology\b"#),
        ("Religion", #"^(religion|spirituality)\b"#), ("Art", #"^art\b|\bphotography\b"#), ("Cooking", #"\b(cooking|cookery|cookbooks?)\b"#),
        ("Travel", #"^travel\b"#), ("Business", #"^(business|economics)\b"#), ("Self-Help", #"self-help"#),
        ("Computers", #"^computers?\b|\bprogramming\b"#),
    ].map { ($0, Pattern($1)) }
}
