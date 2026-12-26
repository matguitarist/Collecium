import AppShellDesign
import AppTestKit
import ColleciumKit
import SwiftUI
import UniformTypeIdentifiers

struct RootView: View {
    @Bindable var model: LibraryModel
    @Environment(\.undoManager) private var undo
    @Environment(\.openSettings) private var openSettings

    var body: some View {
        NavigationSplitView {
            Sidebar(model: model).navigationSplitViewColumnWidth(min: 200, ideal: 232, max: 320)
        } detail: {
            ShelfPage(model: model)
        }
        .inspector(isPresented: $model.isInspecting) {
            CopyInspector(model: model).inspectorColumnWidth(min: 260, ideal: 300, max: 400)
        }
        .environment(\.covers, model.covers)
        .fileImporter(isPresented: $model.isChoosing, allowedContentTypes: [.json]) { result in
            if case .success(let url) = result { Task { await model.open(url) } }
        }
        .dropDestination(for: URL.self) { urls, _ in
            guard let url = urls.first(where: { $0.pathExtension.lowercased() == "json" }) else { return false }
            Task { await model.open(url) }
            return true
        }
        .alert(restoreTitle, isPresented: isPresent($model.opened), presenting: model.opened) { opened in
            Button("Restore") { Task { await model.restore(opened.backup, undo: undo) } }
            Button("Cancel", role: .cancel) {}
        } message: { opened in
            let has = String(localized: "It has \(opened.backup.copies) copies.")
            let replaces = String(localized: "It replaces the \(model.shelf.count) copies here now. You can undo this.")
            Text(verbatim: model.shelf.isEmpty ? has : "\(has) \(replaces)")
        }
        .alert(troubleTitle, isPresented: isPresent($model.trouble)) { Button("OK") {} } message: { Text(troubleMessage) }
        #if DEBUG
        .task {
            Snapshot.runIfRequested(model: model, openSettings: openSettings)
            SelfTest.runIfRequested(model: model)
        }
        #endif
    }

    private func isPresent<T>(_ value: Binding<T?>) -> Binding<Bool> {
        Binding { value.wrappedValue != nil } set: { if !$0 { value.wrappedValue = nil } }
    }

    private var restoreTitle: Text {
        let day = model.opened?.backup.createdAt.formatted(Date.FormatStyle(date: .long, time: .omitted, locale: .app)) ?? ""
        return Text("Restore the Backup of \(day)?")
    }

    private var troubleTitle: Text {
        switch model.trouble {
        case .tooNew: Text("This Backup Is From a Newer Collecium")
        case .notRestored: Text("The Backup Couldn’t Be Restored")
        default: Text("This Isn’t a Collecium Backup")
        }
    }

    private var troubleMessage: LocalizedStringKey {
        switch model.trouble {
        case .tooNew: "Update the app first."
        case .notRestored: "Nothing was changed."
        default: "Or it’s damaged. Choose a file named “Collecium Backup” with a date."
        }
    }
}

private struct Sidebar: View {
    @Bindable var model: LibraryModel

    var body: some View {
        List(selection: Binding { model.place } set: { model.place = $0 ?? .collection }) {
            Label("Collection", systemImage: "books.vertical").badge(model.count(.collection)).tag(LibraryModel.Place.collection)
            Label("Wishlist", systemImage: "heart").badge(model.count(.wishlist)).tag(LibraryModel.Place.wishlist)
            if model.hasBooks {
                Label("Books", systemImage: "book.closed").badge(model.count(.books)).tag(LibraryModel.Place.books)
            }
            if model.hasMovies {
                Label("Movies", systemImage: "film").badge(model.count(.movies)).tag(LibraryModel.Place.movies)
            }
            let toReview = model.count(.review)
            if toReview > 0 || model.place == .review {
                Label("To Review", systemImage: "questionmark.circle").badge(toReview).tag(LibraryModel.Place.review)
            }
            if !model.platforms.isEmpty {
                Section("Platforms") {
                    ForEach(model.platforms, id: \.name) { platform in
                        Label { Text(platformLabel(platform.name)) } icon: { PlatformTile(platform.name) }
                            .badge(platform.count).tag(LibraryModel.Place.platform(platform.name))
                    }
                }
            }
        }
    }
}

extension EnvironmentValues {
    @Entry var covers: Covers?
}
