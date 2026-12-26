import AppShellDesign
import ColleciumKit
import SwiftUI

/// Adds to a collection: books and movies by their title, anything in the person's own words. It stays open for the next one.
struct AddSheet: View {
    let model: LibraryModel
    let adding: LibraryModel.Adding
    /// The window's: a sheet's own would be forgotten with it.
    let undo: UndoManager?

    private enum Search { case nothing, busy, done, failed }

    @Environment(\.dismiss) private var dismiss
    @State private var text = ""
    @State private var results: [NewItem] = []
    @State private var search = Search.nothing
    @State private var selected: NewItem?
    @State private var isByHand: Bool
    @State private var hand: NewItem
    /// How the last one went.
    @State private var outcome: Outcome?
    @FocusState private var isTyping: Bool

    private enum Outcome { case added(String), alreadyHere(String), failed }

    init(model: LibraryModel, adding: LibraryModel.Adding, undo: UndoManager?) {
        self.model = model
        self.adding = adding
        self.undo = undo
        // The game catalog is on the phone.
        _isByHand = State(initialValue: adding.kind == .game)
        _text = State(initialValue: adding.text)
        _hand = State(initialValue: NewItem(kind: adding.kind, title: "", platform: adding.platform))
    }

    private var isMovie: Bool { adding.kind == .movie }
    private var canSearch: Bool { adding.kind != .game }

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            title.font(.headline).padding([.horizontal, .top], Space.margin).accessibilityAddTraits(.isHeader)
            if isByHand { form } else { finder }
            HStack(spacing: Space.sm) {
                if canSearch {
                    Button(isByHand ? "Search by Title" : "Add by Hand") {
                        if !isByHand { hand.title = text }
                        isByHand.toggle()
                        outcome = nil
                        isTyping = true
                    }
                }
                status.font(.callout).lineLimit(1).truncationMode(.middle)
                Spacer(minLength: Space.sm)
                Button("Done") { dismiss() }.keyboardShortcut(.cancelAction)
                Button("Add", action: add).keyboardShortcut(.defaultAction).disabled(!canAdd)
            }
            .padding(Space.margin)
        }
        .frame(width: 480)
        .onAppear { isTyping = true }
    }

    private var title: Text {
        switch adding.kind {
        case .book: Text("Add to Books")
        case .movie: Text("Add to Movies")
        default: Text("Add to Video Games")
        }
    }

    // MARK: By title

    private var finder: some View {
        VStack(alignment: .leading, spacing: Space.md) {
            TextField("Title", text: $text, prompt: isMovie ? Text("Title of a movie or series") : Text("Title or author"))
                .textFieldStyle(.roundedBorder).focused($isTyping)
            if isMovie { Picker("Format", selection: Bindable(model).movieFormat) { formats }.fixedSize() }
            List(results, id: \.self, selection: $selected) { found in
                VStack(alignment: .leading, spacing: 0) {
                    Text(found.title).lineLimit(1)
                    let facts = [found.author, found.year.map(String.init), found.publisher].compactMap(\.self)
                    if !facts.isEmpty { Text(verbatim: facts.joined(separator: ", ")).font(.callout).foregroundStyle(.secondary).lineLimit(1) }
                }
                .padding(.vertical, Space.xs)
                .accessibilityElement(children: .combine)
            }
            .contextMenu(forSelectionType: NewItem.self) { _ in } primaryAction: { _ in add() }
            .listStyle(.bordered)
            .overlay { message }
            .frame(height: 280)
            Text(isMovie ? "The title you type is sent to Wikipedia." : "The title you type is sent to Open Library.").font(.callout).foregroundStyle(.secondary)
        }
        .padding([.horizontal, .top], Space.margin)
        .task(id: text) { await look() }
    }

    @ViewBuilder private var message: some View {
        switch search {
        case .busy where results.isEmpty: ProgressView().controlSize(.small)
        case .failed:
            ContentUnavailableView {
                Label("The Search Didn’t Work", systemImage: "wifi.exclamationmark")
            } description: {
                Text("Check the connection, or add it by hand.")
            } actions: {
                Button("Try Again") { Task { await look() } }
            }
        case .done where results.isEmpty: ContentUnavailableView("Nothing by That Title", systemImage: "magnifyingglass", description: Text("Try fewer words, or add it by hand."))
        default: EmptyView()
        }
    }

    /// Once the typing stops.
    private func look() async {
        let asked = text.trimmingCharacters(in: .whitespaces)
        guard asked.count > 1 else {
            results = []
            selected = nil
            search = .nothing
            return
        }
        search = .busy
        do {
            try await Task.sleep(for: .milliseconds(600))
            let found = try await model.find(adding.kind, asked, Locale.app.language.languageCode?.identifier ?? "en")
            try Task.checkCancellation()
            results = found
            selected = found.first
            search = .done
        } catch {
            // Another letter was typed, and its own search follows.
            if Task.isCancelled { return }
            results = []
            selected = nil
            search = .failed
        }
    }

    // MARK: By hand

    private var form: some View {
        Form {
            TextField("Title", text: $hand.title).focused($isTyping)
            switch adding.kind {
            case .book:
                TextField("Author", text: words(\.author))
                TextField("Series", text: words(\.series))
            case .movie:
                TextField("Director", text: words(\.author))
                Picker("Format", selection: Bindable(model).movieFormat) { formats }
            default:
                Picker("Kind", selection: $hand.kind) {
                    Text("Game").tag(ItemKind.game)
                    Text("Console").tag(ItemKind.console)
                    Text("Accessory").tag(ItemKind.accessory)
                }
                Picker("Platform", selection: $hand.platform) {
                    Text("No Platform").tag(String?.none)
                    Divider()
                    ForEach(platforms, id: \.self) { Text(platformLabel($0)).tag(String?.some($0)) }
                }
            }
            if !canSearch {
                Section {} footer: { Text("Finding games by their title needs the catalog, which is only on the phone for now.") }
            }
        }
        .formStyle(.grouped).fitsContent()
    }

    private var formats: some View { ForEach(Platform.formats, id: \.catalogName) { Text($0.label).tag($0.catalogName) } }

    /// One of a phone's that isn't in the list stays.
    private var platforms: [String] {
        let all = Platform.games.map(\.catalogName)
        guard let mine = adding.platform, !all.contains(mine) else { return all }
        return [mine] + all
    }

    private func words(_ field: WritableKeyPath<NewItem, String?>) -> Binding<String> {
        Binding { hand[keyPath: field] ?? "" } set: { hand[keyPath: field] = $0 }
    }

    // MARK: Adding

    private var canAdd: Bool { isByHand ? !hand.title.trimmingCharacters(in: .whitespaces).isEmpty : selected != nil }

    private func add() {
        guard canAdd, var new = isByHand ? tidied : selected else { return }
        if isMovie { new.platform = model.movieFormat }
        do {
            outcome = try model.add(new, isByHand: isByHand, undo: undo) ? .added(new.title) : .alreadyHere(new.title)
            // Ready for the next one, with the same platform and author.
            if isByHand { hand.title = ""; isTyping = true }
        } catch {
            outcome = .failed
        }
    }

    private var tidied: NewItem {
        func tidy(_ text: String?) -> String? { text.map { $0.trimmingCharacters(in: .whitespaces) }.flatMap { $0.isEmpty ? nil : $0 } }
        var new = hand
        new.title = tidy(hand.title) ?? ""
        new.author = tidy(hand.author)
        new.series = tidy(hand.series)
        return new
    }

    @ViewBuilder private var status: some View {
        switch outcome {
        case .added(let title): Label("Added “\(title)”", systemImage: "checkmark.circle.fill").help(title)
        case .alreadyHere(let title): Label("“\(title)” is already here", systemImage: "info.circle").help(title)
        case .failed: Label("It couldn’t be added", systemImage: "exclamationmark.triangle")
        case nil: EmptyView()
        }
    }
}

/// The types a collection can be of, one collection each. In the menu bar, the sidebar and the empty page.
struct NewCollectionItems: View {
    let model: LibraryModel

    var body: some View {
        ForEach(LibraryModel.Place.collections, id: \.self) { type in
            let isStarted = model.collections.contains(type)
            Toggle(isOn: Binding { isStarted } set: { _ in model.start(type) }) { Label { type.name } icon: { Image(systemName: type.symbol) } }.disabled(isStarted)
        }
        Button("Coins (Coming Later)", systemImage: "centsign.circle") {}.disabled(true)
    }
}
