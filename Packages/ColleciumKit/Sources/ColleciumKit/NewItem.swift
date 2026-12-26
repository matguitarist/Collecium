import Foundation

/// Something to add: found online, or in the person's own words. A movie's platform is its format, and its author who
/// directed it.
public struct NewItem: Hashable, Sendable {
    public var kind: ItemKind
    public var title: String
    public var platform: String?
    public var author: String?
    public var series: String?
    public var publisher: String?
    public var year: Int?
    public var cover: String?

    public init(kind: ItemKind, title: String, platform: String? = nil, author: String? = nil, series: String? = nil, publisher: String? = nil,
                year: Int? = nil, cover: String? = nil) {
        self.kind = kind
        self.title = title
        self.platform = platform
        self.author = author
        self.series = series
        self.publisher = publisher
        self.year = year
        self.cover = cover
    }
}
