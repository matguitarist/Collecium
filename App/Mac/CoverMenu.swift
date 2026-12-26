import AppKit
import AppShellDesign
import ColleciumKit
import SwiftUI
import UniformTypeIdentifiers

/// An item's cover in the inspector: a picture can be dropped on it, or chosen from the menu below.
struct CoverEditor: View {
    let model: LibraryModel
    let item: ItemDetail
    @Environment(\.undoManager) private var undo
    @State private var isChoosing = false
    @State private var isTargeted = false

    var body: some View {
        VStack(spacing: Space.sm) {
            CoverView(name: item.cover, kind: item.kind, platform: item.platform, maxPixels: 900).frame(maxWidth: .infinity).frame(height: 280)
                .contentShape(.rect)
                .overlay { if isTargeted { RoundedRectangle(cornerRadius: Radius.card).strokeBorder(.tint, lineWidth: 2) } }
                .dropDestination(for: DroppedPicture.self) { pictures, _ in
                    guard let picture = pictures.first else { return false }
                    set(picture.data)
                    return true
                } isTargeted: { isTargeted = $0 }
                .contextMenu { actions }
                .help("Drop a picture here to use it as the cover")
            Menu(item.cover == nil ? "Add a Cover" : "Change Cover") { actions }.menuStyle(.button).buttonStyle(.borderless).fixedSize()
        }
        .fileImporter(isPresented: $isChoosing, allowedContentTypes: [.image]) { result in
            guard case .success(let url) = result else { return }
            let isOurs = url.startAccessingSecurityScopedResource()
            defer { if isOurs { url.stopAccessingSecurityScopedResource() } }
            set(try? Data(contentsOf: url))
        }
    }

    @ViewBuilder private var actions: some View {
        Button("Choose a File…") { isChoosing = true }
        Button("Paste Picture") { set(Self.pasted()) }
        Button("Find on the Web") { if let page = Self.search(item) { NSWorkspace.shared.open(page) } }
        if let cover = item.cover, Covers.isPhoto(cover) {
            Divider()
            Button("Remove Picture") { model.setCover(item.id, to: nil, undo: undo) }
        }
    }

    private func set(_ picture: Data?) { Task { await model.setCover(item.id, picture: picture, undo: undo) } }

    /// A browser copies the picture itself, the Finder its file.
    static func pasted(_ board: NSPasteboard = .general) -> Data? {
        if let file = (board.readObjects(forClasses: [NSURL.self], options: [.urlReadingFileURLsOnly: true]) as? [URL])?.first { return try? Data(contentsOf: file) }
        return board.data(forType: .png) ?? board.data(forType: .tiff)
    }

    /// Opened in the person's browser, only when they ask. They pick the picture there.
    static func search(_ item: ItemDetail) -> URL? {
        let what = switch item.kind {
        case .book: String(localized: "book cover")
        case .movie: String(localized: "movie cover")
        default: String(localized: "box art")
        }
        let words = [item.title, item.platform.map(platformLabel), what].compactMap(\.self).joined(separator: " ")
        return URL(string: "https://www.google.com/search")?.appending(queryItems: [URLQueryItem(name: "udm", value: "2"), URLQueryItem(name: "q", value: words)])
    }
}

/// From the Finder or a browser: the picture itself, else where it is.
nonisolated struct DroppedPicture: Transferable {
    let data: Data

    static var transferRepresentation: some TransferRepresentation {
        DataRepresentation(importedContentType: .image) { DroppedPicture(data: $0) }
        ProxyRepresentation(importing: { (url: URL) in DroppedPicture(data: url.isFileURL ? try Data(contentsOf: url) : try await Online.get(url)) })
    }
}
