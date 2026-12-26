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
        .fileExporter(isPresented: isPresent($model.saving), document: model.saving, contentType: .json, defaultFilename: BackupFile.name) { result in
            if case .failure = result { model.trouble = .notSaved }
        }
        .sheet(item: $model.adding) { AddSheet(model: model, adding: $0, undo: undo).environment(\.covers, model.covers).themed() }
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
            let missing = opened.backup.missing(from: model.shelf)
            let loses = missing > 0 ? " " + String(localized: "\(missing) copies here aren’t in the backup, and will be gone.") : ""
            let elsewhere = model.sync.isOn ? " " + String(localized: "Your other devices change too.") : ""
            Text(verbatim: model.shelf.isEmpty ? has : "\(has)\(loses) \(replaces)\(elsewhere)")
        }
        .alert(troubleTitle, isPresented: isPresent($model.trouble)) { Button("OK") {} } message: { Text(troubleMessage) }
        .onReceive(NotificationCenter.default.publisher(for: NSApplication.didBecomeActiveNotification)) { _ in model.sync.setActive(true) }
        .onReceive(NotificationCenter.default.publisher(for: NSApplication.didResignActiveNotification)) { _ in model.sync.setActive(false) }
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
        case .notSaved: Text("The Backup Couldn’t Be Saved")
        case .notDeleted: Text("Your Collection Couldn’t Be Changed")
        case .notAPicture: Text("This Picture Can’t Be Read")
        default: Text("This Isn’t a Collecium Backup")
        }
    }

    private var troubleMessage: LocalizedStringKey {
        switch model.trouble {
        case .tooNew: "Update the app first."
        case .notRestored, .notDeleted: "Nothing was changed."
        case .notSaved: "Try again, or choose another folder."
        case .notAPicture: "Choose another, or copy the picture itself rather than its page."
        default: "Or it’s damaged. Choose a file named “Collecium Backup” with a date."
        }
    }
}

private struct Sidebar: View {
    @Bindable var model: LibraryModel
    @Environment(\.openSettings) private var openSettings
    @AppStorage("settingsTab") private var tab = SettingsTab.general

    var body: some View {
        List(selection: Binding { model.place } set: { model.place = $0 ?? .games }) {
            ForEach(model.collections, id: \.self) { place in
                Label { place.name } icon: { Image(systemName: place.symbol) }.badge(model.count(place)).tag(place)
                    .contextMenu { Button("Remove Collection") { model.remove(place) }.disabled(!model.canRemove(place)) }
            }
            Label("Wishlist", systemImage: "heart").badge(model.count(.wishlist)).tag(LibraryModel.Place.wishlist)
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
        .safeAreaInset(edge: .bottom, spacing: 0) {
            // Nothing left to start: it's out of the way.
            let canStart = model.collections.count < LibraryModel.Place.collections.count
            if canStart || model.sync.isStopped {
                VStack(alignment: .leading, spacing: Space.sm) {
                    if model.sync.isStopped {
                        Button { tab = .sync; openSettings() } label: { Label("Sync Has Stopped", systemImage: "exclamationmark.triangle") }
                            .buttonStyle(.borderless).help("See why in Settings")
                    }
                    if canStart {
                        Menu { NewCollectionItems(model: model) } label: { Label("New Collection", systemImage: "plus") }
                            .menuStyle(.button).buttonStyle(.borderless).menuIndicator(.hidden).fixedSize()
                            .help("Start a collection of video games, books or movies")
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading).padding(Space.md)
            }
        }
    }
}

extension EnvironmentValues {
    @Entry var covers: Covers?
}
