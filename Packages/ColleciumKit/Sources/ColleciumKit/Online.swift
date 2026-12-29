import Foundation

/// Books and movies by their title, as on Android and held to shared/online.json with it. Only the words searched are sent.
public enum Online {
    public typealias Fetch = @Sendable (URL) async throws -> Data

    public enum Failure: Error, Equatable {
        /// An answer that can't be read, or that says it's an error.
        case unreadable
        /// Too much was asked at once: wait this many seconds.
        case busy(Int)
        /// Nothing at that address.
        case missing
    }

    /// Empty for games: their catalog is on the phone.
    public static func search(_ kind: ItemKind, _ text: String, language: String, googleBooksKey: String? = nil) async throws -> [NewItem] {
        switch kind {
        case .book:
            var results: [NewItem] = []
            var anySucceeded = false
            var lastError: Error?
            if let key = googleBooksKey?.trimmingCharacters(in: .whitespacesAndNewlines), !key.isEmpty {
                do {
                    results += try BookSearch.readGoogle(await get(BookSearch.googleAddress(text, language: language, key: key)))
                    anySucceeded = true
                } catch { lastError = error }
            }
            do {
                results += try BookSearch.readApple(await get(BookSearch.appleAddress(text)))
                anySucceeded = true
            } catch { lastError = error }
            do {
                results += try BookSearch.read(await get(BookSearch.address(text, language: language)), typed: text)
                anySucceeded = true
            } catch { lastError = error }
            if !anySucceeded, let lastError { throw lastError }
            return results.uniqued()
        case .movie: return try await MovieSearch.shared.search(text, language: language)
        case .game, .console, .accessory: return []
        }
    }

    /// Nothing about the person goes with the request.
    public static func get(_ url: URL) async throws -> Data {
        var request = URLRequest(url: url, timeoutInterval: 30)
        request.setValue("Mac", forHTTPHeaderField: "User-Agent")
        let (data, response) = try await URLSession(configuration: .ephemeral).data(for: request)
        let answer = response as? HTTPURLResponse
        if answer?.statusCode == 429 { throw Failure.busy(answer?.value(forHTTPHeaderField: "Retry-After").flatMap(Int.init) ?? 10) }
        if answer?.statusCode == 404 { throw Failure.missing }
        guard answer?.statusCode == 200 else { throw URLError(.badServerResponse) }
        return data
    }

    static func encoded(_ text: String) -> String {
        text.addingPercentEncoding(withAllowedCharacters: CharacterSet(charactersIn: "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._")) ?? ""
    }

    static func json(_ data: Data) throws -> [String: Any] {
        guard let object = try? JSONSerialization.jsonObject(with: data) as? [String: Any] else { throw Failure.unreadable }
        return object
    }
}

/// Open Library (free, without an account) and Google Books (optional free API key).
enum BookSearch {
    /// Without "key", the editions come back empty.
    static func address(_ text: String, language: String) -> URL {
        URL(string: "https://openlibrary.org/search.json?q=\(Online.encoded(text))&lang=\(Online.encoded(language))&limit=20&fields=key,title,author_name,first_publish_year,cover_i,"
            + "editions,editions.title,editions.cover_i,editions.publish_date,editions.publisher")!
    }

    static func googleAddress(_ text: String, language: String, key: String) -> URL {
        URL(string: "https://www.googleapis.com/books/v1/volumes?q=\(Online.encoded(text))&langRestrict=\(Online.encoded(language))&maxResults=15&key=\(Online.encoded(key))")!
    }

    static func appleAddress(_ text: String) -> URL {
        URL(string: "https://itunes.apple.com/search?term=\(Online.encoded(text))&country=CA&media=ebook&limit=10")!
    }

    static func readApple(_ data: Data) throws -> [NewItem] {
        let results = (try Online.json(data)["results"] as? [Any] ?? []).compactMap { $0 as? [String: Any] }
        return results.compactMap { result -> NewItem? in
            guard let name = text(result["trackName"]) else { return nil }
            let hasArt = text(result["artworkUrl100"]) != nil || text(result["artworkUrl60"]) != nil
            let cover = hasArt ? (result["trackId"] as? Int).flatMap { $0 > 0 ? "applebooks-\($0).jpg" : nil } : nil
            return NewItem(
                kind: .book, title: name, author: text(result["artistName"]).map { joined([$0]) } ?? nil,
                publisher: nil, year: year(in: text(result["releaseDate"])), cover: cover
            )
        }.uniqued()
    }

    static func readGoogle(_ data: Data) throws -> [NewItem] {
        let items = (try Online.json(data)["items"] as? [Any] ?? []).compactMap { $0 as? [String: Any] }
        return items.compactMap { item -> NewItem? in
            guard let info = item["volumeInfo"] as? [String: Any], let name = text(info["title"]) else { return nil }
            let images = info["imageLinks"] as? [String: Any]
            let cover = (images?.isEmpty == false ? text(item["id"]) : nil).flatMap { googleId.matches($0) ? "googlebooks-\($0).jpg" : nil }
            return NewItem(
                kind: .book, title: name, author: joined(texts(info["authors"]).prefix(3)),
                publisher: text(info["publisher"]), year: year(in: text(info["publishedDate"])), cover: cover
            )
        }.uniqued()
    }

    private static let googleId = Pattern(#"^[A-Za-z0-9_-]+$"#)

    /// Each in the edition nearest to what was typed.
    static func read(_ data: Data, typed: String) throws -> [NewItem] {
        let asked = words(typed)
        let works = (try Online.json(data)["docs"] as? [Any] ?? []).compactMap { $0 as? [String: Any] }
        return works.compactMap { work -> NewItem? in
            let edition = ((work["editions"] as? [String: Any])?["docs"] as? [Any])?.first as? [String: Any]
            let title = text(work["title"]), local = text(edition?["title"])
            // The edition is the one in the person's language, unless the words typed are in the first title.
            let isEdition = local.map { local in title.map { words(local).intersection(asked).count >= words($0).intersection(asked).count } ?? true } ?? false
            guard let name = isEdition ? local : title else { return nil }
            return NewItem(
                kind: .book, title: name, author: joined(texts(work["author_name"]).prefix(3)),
                publisher: isEdition ? texts(edition?["publisher"]).first : nil,
                year: isEdition ? year(in: texts(edition?["publish_date"]).first) : work["first_publish_year"] as? Int,
                cover: ((isEdition ? edition : work)?["cover_i"] as? Int).flatMap { $0 > 0 ? "openlibrary-\($0).jpg" : nil }
            )
        }.uniqued()
    }

    private static func text(_ value: Any?) -> String? { (value as? String).map(tidy).flatMap { $0.isEmpty ? nil : $0 } }
    private static func texts(_ value: Any?) -> [String] { (value as? [Any] ?? []).compactMap(text) }

    /// Accents as one character, and without the marks libraries put around "Le" to sort titles.
    private static func tidy(_ text: String) -> String {
        var plain = String.UnicodeScalarView()
        plain.append(contentsOf: text.precomposedStringWithCanonicalMapping.unicodeScalars.filter { !(0x80...0x9F).contains($0.value) })
        return String(plain).split(whereSeparator: \.isWhitespace).joined(separator: " ")
    }

    private static func words(_ text: String) -> Set<String> {
        var words: Set<String> = [], word = ""
        for scalar in text.decomposedStringWithCanonicalMapping.lowercased().unicodeScalars {
            if scalar.isLetterOrNumber { word.unicodeScalars.append(scalar) } else if !scalar.isMark { words.insert(word); word = "" }
        }
        words.insert(word)
        return words.subtracting([""])
    }

    private static func year(in date: String?) -> Int? { date.flatMap { Pattern(#"(?<!\d)(1[4-9]|20)\d\d(?!\d)"#).first(in: $0)?[0] }.flatMap { Int($0) } }

    /// "Tremblay, Michel" is Michel Tremblay.
    private static func joined(_ names: some Sequence<String>) -> String? {
        let all = names.map { name in
            let parts = name.split(separator: ",", omittingEmptySubsequences: false).map { $0.trimmingCharacters(in: .whitespaces) }
            guard parts.count == 2, !parts.contains(""), !["Jr", "Sr", "II", "III", "Jr.", "Sr."].contains(parts[1]) else { return name }
            return "\(parts[1]) \(parts[0])"
        }.uniqued()
        return all.isEmpty ? nil : all.joined(separator: ", ")
    }
}

/// Films and series, from Wikipedia: free, without an account. English has the posters, French the films from here.
actor MovieSearch {
    static let shared = MovieSearch(fetch: Online.get)

    /// A film's page. english is the title of the same one in English.
    struct Film: Equatable {
        var title: String
        var director: String?
        var year: Int?
        var cover: String?
        var english: String?
        var isSeries = false
    }

    private let fetch: Online.Fetch
    private var next = ContinuousClock.now

    init(fetch: @escaping Online.Fetch) { self.fetch = fetch }

    /// In the person's language first. The format is for them to say.
    func search(_ text: String, language: String) async throws -> [NewItem] {
        for site in language == "fr" ? ["fr", "en"] : ["en", "fr"] {
            let found = try Self.read(await get(Self.address(site, text)), site: site)
            if found.isEmpty { continue }
            let key = TitleKey.of(text)
            return try await completed(site, found.filter { TitleKey.of($0.title) == key } + found.filter { TitleKey.of($0.title) != key })
        }
        return []
    }

    static func address(_ site: String, _ text: String) -> URL {
        URL(string: "https://\(site).wikipedia.org/w/api.php?action=query&format=json&formatversion=2&generator=search&gsrnamespace=0&gsrlimit=20&gsrsearch="
            + "\(Online.encoded(text + " film"))&prop=description%7Cpageimages%7Clanglinks&piprop=thumbnail&pithumbsize=600&pilimit=50&pilicense=any"
            + "&lllang=\(site == "en" ? "fr" : "en")&lllimit=50")!
    }

    /// Wikipedia refuses many requests at once: one a second, and a wait when it says so.
    private func get(_ url: URL) async throws -> Data {
        var answer: Data?
        for _ in 0..<3 {
            let turn = max(next, .now)
            next = turn + .seconds(1)
            try await Task.sleep(until: turn)
            do {
                let data = try await fetch(url)
                // A search that failed on its side comes as an answer too, and works a moment later.
                if (try? Online.json(data))?["error"] == nil { return data }
                answer = data
            } catch Online.Failure.busy(let seconds) { try await Task.sleep(for: .seconds(min(max(seconds, 1), 20))) }
        }
        if let answer { return answer }
        throw Online.Failure.busy(20)
    }

    /// The poster and the facts a French page lacks are on the English one.
    private func completed(_ site: String, _ films: [Film]) async throws -> [NewItem] {
        let names = films.compactMap(\.english)
        var english: [String: Film] = [:]
        if site != "en", !names.isEmpty {
            english = try Self.readEnglish(await get(URL(string: "https://en.wikipedia.org/w/api.php?action=query&format=json&formatversion=2&titles=\(Online.encoded(names.joined(separator: "|")))"
                + "&prop=description%7Cpageimages&piprop=thumbnail&pithumbsize=600&pilimit=50&pilicense=any")!))
        }
        return films.map { film in
            let other = film.english.flatMap { english[$0] }
            return NewItem(kind: .movie, title: film.title, author: film.director ?? other?.director, year: film.year ?? other?.year, cover: film.cover ?? other?.cover)
        }.uniqued()
    }

    // MARK: Reading its answers

    static func read(_ data: Data, site: String) throws -> [Film] {
        try pages(data).sorted { $0["index"] as? Int ?? .max < $1["index"] as? Int ?? .max }.compactMap { page in
            guard let name = text(page["title"]), isFilm(name, about: text(page["description"]) ?? "", site: site) else { return nil }
            return facts(page, name, site)
        }
    }

    static func readEnglish(_ data: Data) throws -> [String: Film] {
        Dictionary(try pages(data).compactMap { page in text(page["title"]).map { ($0, facts(page, $0, "en")) } }) { first, _ in first }
    }

    private static func pages(_ data: Data) throws -> [[String: Any]] {
        let json = try Online.json(data)
        // Its search is too busy: that isn't "no film by that title".
        if json["error"] != nil { throw Online.Failure.unreadable }
        return ((json["query"] as? [String: Any])?["pages"] as? [Any] ?? []).compactMap { $0 as? [String: Any] }
    }

    private static func text(_ value: Any?) -> String? { (value as? String).flatMap { $0.isEmpty ? nil : $0 } }

    private static func facts(_ page: [String: Any], _ name: String, _ site: String) -> Film {
        let about = text(page["description"]) ?? ""
        let aside = Pattern(#"\(([^)]*)\)"#).all(in: name).compactMap { $0[1] }.joined(separator: " ")
        let picture = page["thumbnail"] as? [String: Any]
        let width = picture?["width"] as? Int ?? 0, height = picture?["height"] as? Int ?? 0
        let year = Pattern(#"(?:18|19|20)\d\d"#)
        return Film(
            title: title(in: name), director: director(in: about, site: site), year: (year.first(in: aside) ?? year.first(in: about))?[0].flatMap { Int($0) },
            // French pages show an actor or a logo. A logo is wide.
            cover: site == "en" && height > 0 && Double(width) <= Double(height) * 1.5 ? (page["pageid"] as? Int).map { "wikipedia-\($0).jpg" } : nil,
            english: text(((page["langlinks"] as? [Any])?.first as? [String: Any])?["title"]),
            isSeries: Pattern(#"\b(series|mini-?series|sitcom|season|séries?|saison)\b"#, ignoringCase: true).matches("\(aside) \(about)")
        )
    }

    /// "Dune (film, 1984)" is Dune, and "The Office (American TV series) season 3" The Office season 3.
    static func title(in name: String) -> String {
        Pattern(#" \([^)]*\b(film|TV|series|miniseries|movie|série|téléfilm|\d{4})\b[^)]*\)"#).removed(from: name).trimmingCharacters(in: .whitespacesAndNewlines)
    }

    static func isFilm(_ name: String, about: String, site: String) -> Bool {
        if name.hasPrefix("List of") || name.hasPrefix("Liste ") { return false }
        // Up to who made it or what it's from: "film based on a novel" is a film.
        let what = Pattern(site == "en" ? " (by|based|directed|starring|about|from|created) " : " (réalisé|sorti|adapté|basé|avec) ").upToFirst(in: about)
        let isNamed = Pattern(#"\((?=[^)]*\b(film|TV series|miniseries|série télévisée|téléfilm)\b)"#).matches(name)
        return (isNamed || (site == "en" ? filmWords : frenchFilmWords).matches(what)) && !(site == "en" ? otherWords : frenchOtherWords).matches(what)
    }

    static func director(in about: String, site: String) -> String? {
        if !about.lowercased().contains("film") || Pattern(#"\b(based|adapté|basé)\b"#).matches(about) { return nil }
        let who = site == "en" ? Pattern(#"\bby (\p{Lu}[^,(;]*)"#) : Pattern(#"(?:\bpar |\bde |\bd['’])(\p{Lu}[^,(;]*?)(?= et sorti| sorti| en \d|,|;|\(|$)"#)
        guard let name = who.first(in: about)?[1]?.trimmingCharacters(in: .whitespaces) else { return nil }
        let names = [" and ", " et ", " & "].reduce(name) { $0.replacing($1, with: ", ") }
        return names.isEmpty ? nil : names
    }

    private static let filmWords = Pattern(#"\b(films?|movie|mini-?series|sitcom|(TV|television|animated|drama|documentary) (series|special|serial)|anime|documentary|telefilm)\b"#, ignoringCase: true)
    private static let otherWords = Pattern(
        #"\b(actor|actress|director|producer|writer|screenwriter|musician|singer|comedian|critic|composer|characters?|franchise|trilogy|film series|soundtrack|games?|novel|book|comics?|"#
            + #"company|studio|episodes?|album|song|cancelled|canceled|unproduced|(sub)?genre|toyline|brand|host|award|festival|list)\b"#, ignoringCase: true)
    private static let frenchFilmWords = Pattern(#"\b(film|court métrage|téléfilm|(mini-?)?série|feuilleton|anime|documentaire|saison)\b"#, ignoringCase: true)
    private static let frenchOtherWords = Pattern(
        "^(acteur|actrice|réalisat|scénariste|product|comédien|chanteu|cinéaste|humoriste|musicien|direct|genre|récompense|roman|manga|personnage|page)|"
            + "homonymie|franchise|séries? (de|cinémato)|saga|bande originale|jeu vidéo|personnages|épisode", ignoringCase: true)
}

/// Android's own patterns, read by the same engine there and here.
struct Pattern: Sendable {
    private let expression: NSRegularExpression

    init(_ pattern: String, ignoringCase: Bool = false) {
        // Written here, never typed by anyone: one that's wrong fails the first test.
        expression = try! NSRegularExpression(pattern: pattern, options: ignoringCase ? .caseInsensitive : [])
    }

    /// Each match and what's in its brackets.
    func all(in text: String) -> [[String?]] {
        expression.matches(in: text, range: NSRange(text.startIndex..., in: text)).map { match in
            (0..<match.numberOfRanges).map { Range(match.range(at: $0), in: text).map { String(text[$0]) } }
        }
    }

    func first(in text: String) -> [String?]? { all(in: text).first }
    func matches(_ text: String) -> Bool { first(in: text) != nil }
    func removed(from text: String) -> String { replaced(in: text, with: "") }
    func replaced(in text: String, with plain: String) -> String { expression.stringByReplacingMatches(in: text, range: NSRange(text.startIndex..., in: text), withTemplate: plain) }

    func upToFirst(in text: String) -> String {
        guard let match = expression.firstMatch(in: text, range: NSRange(text.startIndex..., in: text)), let range = Range(match.range, in: text) else { return text }
        return String(text[..<range.lowerBound])
    }
}

extension Sequence where Element: Hashable {
    /// Each once, in order.
    func uniqued() -> [Element] {
        var seen: Set<Element> = []
        return filter { seen.insert($0).inserted }
    }
}
