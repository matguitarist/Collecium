import Foundation
import SyncKit

/// The library, as sync sees it.
public struct LibrarySync: SyncStore {
    let library: Library
    let covers: Covers
    /// What was here before the first sync.
    let safety: URL

    public init(library: Library, covers: Covers, safety: URL) {
        self.library = library
        self.covers = covers
        self.safety = safety
    }

    public func records() throws -> SyncRecords { Merging.records(try library.backup().tables) }

    public func join(_ remote: SyncRecords) throws -> Set<String> {
        let before = try library.backup()
        if before.copies > 0 { try before.data().write(to: safety, options: .atomic) }
        return try library.join(remote)
    }

    public func apply(_ incoming: SyncRecords, sent: SyncRecords, known: SyncRecords) throws -> Set<String> {
        try library.apply(incoming, sent: sent, known: known)
    }

    /// The person's own photos. The other covers are fetched by each device.
    public var files: Set<String> {
        get throws {
            Set((try library.backup().tables["item"] ?? []).filter { $0["deletedAt"] == nil }.compactMap { $0["cover"]?.text }.filter(Covers.isPhoto))
        }
    }

    public func readFile(_ name: String) -> Data? { covers.photo(name) }
    public func keepFile(_ name: String, _ data: Data) throws { try covers.keepPhoto(name, data) }
}
