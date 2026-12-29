import CoreGraphics
import Foundation
import PictureKit

/// The covers beside the library. A game's is fetched from LaunchBox a book's from Open Library and a movie's from Wikipedia, once, and kept as HEIC, 1200 px at most. The
/// person's own photos can't be fetched again.
public actor Covers {
    private let covers: URL
    private let photos: URL
    private let fetch: (@Sendable (URL) async throws -> Data)?
    private var fetching: [String: Task<Bool, Never>] = [:]
    /// Asked for and not there: not asked again until the app is opened again.
    private var missing: Set<String> = []
    private var free = 4
    private var waiting: [CheckedContinuation<Void, Never>] = []

    /// `fetch` is nil in tests: they never go online.
    public init(folder: URL, fetch: (@Sendable (URL) async throws -> Data)?) {
        covers = folder.appending(path: "covers")
        photos = folder.appending(path: "photos")
        self.fetch = fetch
    }

    static func address(_ name: String) -> URL {
        if let book = name.wholeMatch(of: /openlibrary-([0-9]+)\.jpg/) { return URL(string: "https://covers.openlibrary.org/b/id/\(book.1)-L.jpg")! }
        if let google = name.wholeMatch(of: /googlebooks-([A-Za-z0-9_-]+)\.jpg/) {
            return URL(string: "https://books.google.com/books/content?id=\(google.1)&printsec=frontcover&img=1&zoom=1")!
        }
        if let apple = name.wholeMatch(of: /applebooks-([0-9]+)\.jpg/) {
            return URL(string: "https://itunes.apple.com/lookup?id=\(apple.1)&country=CA")!
        }
        if let movie = name.wholeMatch(of: /wikipedia-([0-9]+)\.jpg/) {
            return URL(string: "https://en.wikipedia.org/w/api.php?action=query&format=json&formatversion=2&pageids=\(movie.1)&prop=pageimages&piprop=original&pilicense=any")!
        }
        return URL(string: "https://images.launchbox-app.com")!.appending(path: name)
    }

    static func appleArtwork(in answer: Data) throws -> URL? {
        struct Answer: Decodable {
            struct Result: Decodable { let artworkUrl100: String?; let artworkUrl60: String? }
            let results: [Result]
        }
        guard let raw = try JSONDecoder().decode(Answer.self, from: answer).results.first.flatMap({ $0.artworkUrl100 ?? $0.artworkUrl60 }) else { return nil }
        let larger = raw.replacing(/\d+x\d+bb/, with: "600x600bb")
        return URL(string: larger)
    }

    static func poster(in answer: Data) throws -> URL? {
        struct Answer: Decodable {
            struct Query: Decodable { let pages: [Page] }
            struct Page: Decodable { let original: Picture? }
            struct Picture: Decodable { let source: URL }
            let query: Query
        }
        return try JSONDecoder().decode(Answer.self, from: answer).query.pages.first?.original?.source
    }

    /// The cover, at most `maxPixels` on its long side. Nil when it isn't here and can't be fetched now.
    public func image(_ name: String, maxPixels: Int) async -> CGImage? {
        guard let file = file(name) else { return nil }
        if !FileManager.default.fileExists(atPath: file.path) {
            guard !Self.isPhoto(name), await get(name, to: file) else { return nil }
        }
        return await Task.detached { Pictures.thumbnail(at: file, maxPixels: maxPixels) }.value
    }

    private func get(_ name: String, to file: URL) async -> Bool {
        if let task = fetching[name] { return await task.value }
        guard let fetch, !missing.contains(name) else { return false }
        let task = Task { () -> Bool in
            await enter()
            defer { leave() }
            do {
                var address = Self.address(name)
                // A poster's address changes when Wikipedia gets a better one, so the page is asked for it.
                if name.wholeMatch(of: /wikipedia-[0-9]+\.jpg/) != nil {
                    guard let poster = try Self.poster(in: await fetch(address)) else { return false }
                    address = poster
                } else if name.wholeMatch(of: /applebooks-[0-9]+\.jpg/) != nil {
                    guard let art = try Self.appleArtwork(in: await fetch(address)) else { return false }
                    address = art
                }
                let original = try await fetch(address)
                let picture = try await Pictures.convertAsync(original, to: .cover)
                try FileManager.default.createDirectory(at: covers, withIntermediateDirectories: true)
                try picture.data.write(to: file, options: .atomic)
                return true
            } catch {
                return false
            }
        }
        fetching[name] = task
        let isHere = await task.value
        fetching[name] = nil
        if !isHere { missing.insert(name) }
        return isHere
    }

    private func enter() async {
        if free > 0 { free -= 1 } else { await withCheckedContinuation { waiting.append($0) } }
    }

    private func leave() {
        if waiting.isEmpty { free += 1 } else { waiting.removeFirst().resume() }
    }

    /// Nil for a name that isn't a plain file's: it comes from a backup, and can't lead to another folder.
    private func file(_ name: String) -> URL? {
        if Self.isPhoto(name) { return photos.appending(path: name) }
        guard name.wholeMatch(of: /[A-Za-z0-9_-]+\.[A-Za-z]{3,4}/) != nil else { return nil }
        // The format is told by its content: one that HEIC didn't make smaller is kept as it was.
        return covers.appending(path: (name as NSString).deletingPathExtension + ".heic")
    }

    // MARK: The person's own

    public static func isPhoto(_ name: String) -> Bool { name.wholeMatch(of: /photo-[0-9a-f-]{36}\.(webp|heic)/) != nil }

    /// A picture the person chose, small and upright. Always drawn again: where and when it was taken stay out of it. Gives its name.
    public func keep(_ picture: Data) async throws -> String {
        let style = PictureStyle(format: .heic, longSide: 1200, quality: 0.8, onlyWhenSmaller: false)
        let small = try await Task.detached {
            guard let image = Pictures.thumbnail(of: picture, maxPixels: 1200) else { throw CocoaError(.fileReadCorruptFile) }
            return try Pictures.convert(image, to: style).data
        }.value
        let name = "photo-\(UUID().uuidString.lowercased()).heic"
        try keepPhoto(name, small)
        return name
    }

    /// The ones `backup` shows, to go with it.
    public func withPhotos(_ backup: Backup) -> Backup {
        var backup = backup
        for row in backup.tables["item"] ?? [] where row["deletedAt"] == nil {
            guard case .text(let name) = row["cover"], Self.isPhoto(name) else { continue }
            backup.photos[name] = try? Data(contentsOf: photos.appending(path: name))
        }
        return backup
    }

    /// One of them, from any thread: sync sends each once.
    nonisolated func photo(_ name: String) -> Data? { Self.isPhoto(name) ? try? Data(contentsOf: photos.appending(path: name)) : nil }

    nonisolated func keepPhoto(_ name: String, _ data: Data) throws {
        guard Self.isPhoto(name) else { return }
        try FileManager.default.createDirectory(at: photos, withIntermediateDirectories: true)
        try data.write(to: photos.appending(path: name), options: .atomic)
    }

    /// Before the rows that show them. The ones already here stay.
    public func keepPhotos(of backup: Backup) throws {
        guard !backup.photos.isEmpty else { return }
        try FileManager.default.createDirectory(at: photos, withIntermediateDirectories: true)
        for (name, data) in backup.photos where Self.isPhoto(name) { try data.write(to: photos.appending(path: name), options: .atomic) }
    }
}
