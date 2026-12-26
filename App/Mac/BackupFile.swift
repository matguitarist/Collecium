import Foundation
import SwiftUI
import UniformTypeIdentifiers

/// The backup, as the Save panel wants it.
nonisolated struct BackupFile: FileDocument {
    static let readableContentTypes: [UTType] = [.json]
    let data: Data

    init(data: Data) { self.data = data }
    init(configuration: ReadConfiguration) throws { data = configuration.file.regularFileContents ?? Data() }
    func fileWrapper(configuration: WriteConfiguration) throws -> FileWrapper { FileWrapper(regularFileWithContents: data) }

    /// The phone lists files named "Collecium… Backup" and a date. "Mac" keeps it apart from the phone's own of that day.
    static var name: String { "Collecium Mac Backup " + Date.now.formatted(Date.ISO8601FormatStyle(timeZone: .current).year().month().day()) }
}
