import AppShellDesign
import AppTestKit
import ColleciumKit
import FileKit
import SwiftUI
import SyncKit

@main
struct ColleciumApp: App {
    @State private var boot: Boot

    init() {
        // The brand's orange shows while the Mac's own accent is Multicolor.
        ThemeStore.configure(brand: AccentOption(id: "brand", name: "Collecium", shades: .init(light: 0xFF9366, base: 0xD9480F, deep: 0xB83A00)))
        _boot = State(initialValue: Boot.start())
    }

    var body: some Scene {
        Window("Collecium", id: "main") {
            Group {
                switch boot {
                case .ready(let model): RootView(model: model)
                case .failed(let message): ContentUnavailableView("Your Collection Can’t Be Opened", systemImage: "exclamationmark.triangle", description: Text(message))
                }
            }
            .frame(minWidth: 880, minHeight: 520)
            .themed()
            .noInitialFocus()
        }
        .defaultSize(width: 1240, height: 780)
        .commands {
            SidebarCommands()
            InspectorCommands()
            if case .ready(let model) = boot { LibraryCommands(model: model) }
        }
        Settings { SettingsView(model: boot.model).themed().noInitialFocus() }
    }
}

/// Opens the library. One that can't be read is left alone and reported, never replaced.
enum Boot {
    case ready(LibraryModel)
    case failed(String)

    var model: LibraryModel? { if case .ready(let model) = self { model } else { nil } }

    static func start() -> Boot {
        let file = TestRun.store() ?? folder.appending(path: "library.db")
        let isTest = TestRun.isTestRun()
        do {
            let library = try Library(at: file)
            // Each library has its covers beside it. A test never goes online.
            let covers = Covers(folder: isTest ? file.deletingPathExtension() : folder, fetch: isTest ? nil : Online.get)
            #if DEBUG
            if TestRun.isSeeded() { try SeedData.fill(library, covers: file.deletingPathExtension().appending(path: "covers")) }
            #endif
            let place = file.deletingLastPathComponent()
            let model = LibraryModel(library: library, covers: covers, sync: sync(library, covers, place, isTest: isTest),
                                     safety: place.appending(path: "Before Restore.json"), defaults: isTest ? nil : .standard)
            #if DEBUG
            if isTest { model.find = SeedData.find }
            #endif
            if !isTest {
                let booksKeychain = Keychain.forCurrentRun(service: "\(Bundle.main.bundleIdentifier ?? "Collecium").books", label: "Collecium Books", accessible: .afterFirstUnlockThisDeviceOnly)
                model.find = { try await Online.search($0, $1, language: $2, googleBooksKey: booksKeychain.string(for: "googleBooksKey")) }
                model.books.find = { try await BookFactsSearch.shared.find($0, language: $1, googleBooksKey: booksKeychain.string(for: "googleBooksKey")) }
                model.books.findCandidates = { try await BookFactsSearch.shared.candidates(for: $0, language: $1, googleBooksKey: booksKeychain.string(for: "googleBooksKey")) }
                model.books.fill()
            }
            return .ready(model)
        } catch Library.Failure.tooNew {
            return .failed(String(localized: "It was made by a newer Collecium. Update the app first."))
        } catch {
            return .failed(error.localizedDescription)
        }
    }

    private static func sync(_ library: Library, _ covers: Covers, _ place: URL, isTest: Bool) -> SyncKeeper {
        let store = LibrarySync(library: library, covers: covers, safety: place.appending(path: "Before Sync.json"))
        #if DEBUG
        // Two devices of a test meet in a folder beside its library.
        if isTest { return SelfTest.keeper(store, "Mac", place: place) }
        let drive = "collecium-debug"
        #else
        let drive = "collecium"
        #endif
        // Empty until there is a Google Cloud project: then Google Drive isn't offered.
        let client = (Bundle.main.object(forInfoDictionaryKey: "GoogleClientID") as? String).flatMap { $0.isEmpty ? nil : $0 }
        let keychain = Keychain(service: "\(Bundle.main.bundleIdentifier ?? "Collecium").sync", label: "Collecium Sync", accessible: .afterFirstUnlockThisDeviceOnly)
        return SyncKeeper(.init(app: "collecium", driveFolder: drive, googleClient: client, keychain: keychain, folder: folder.appending(path: "Sync")), store: store)
    }

    private static var folder: URL {
        #if DEBUG
        URL.applicationSupportDirectory.appending(path: "Collecium Debug")
        #else
        URL.applicationSupportDirectory.appending(path: "Collecium")
        #endif
    }
}

struct LibraryCommands: Commands {
    @Bindable var model: LibraryModel

    var body: some Commands {
        CommandGroup(replacing: .newItem) {
            Button("Add…") { model.startAdding() }.keyboardShortcut("n").disabled(!model.canAdd)
            Menu("New Collection") { NewCollectionItems(model: model) }
            Divider()
            Button("Restore Backup…") { model.isChoosing = true }.keyboardShortcut("o")
            Button("Save Backup…") { Task { await model.save() } }.keyboardShortcut("s").disabled(model.shelf.isEmpty)
        }
        CommandGroup(after: .textEditing) {
            Button("Find") { model.isSearching = true }.keyboardShortcut("f")
        }
        CommandGroup(before: .sidebar) {
            Picker("View As", selection: $model.look) {
                Text("Covers").tag(LibraryModel.Look.covers).keyboardShortcut("1")
                Text("List").tag(LibraryModel.Look.list).keyboardShortcut("2")
            }
            .pickerStyle(.inline)
            Divider()
        }
    }
}
