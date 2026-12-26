import AppShellDesign
import ColleciumKit
import SwiftUI

/// The copies of the place chosen in the sidebar, as covers or as a list.
struct ShelfPage: View {
    @Bindable var model: LibraryModel
    @FocusState private var isSearchFocused: Bool

    var body: some View {
        let copies = model.shown
        Group {
            if copies.isEmpty { empty } else if model.look == .covers { CoverGrid(model: model, copies: copies) } else { CopyTable(model: model, copies: copies) }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .navigationTitle(title)
        .navigationSubtitle(subtitle(copies))
        .searchable(text: $model.text, prompt: "Search")
        .searchFocused($isSearchFocused)
        .onChange(of: model.isSearching) { if model.isSearching { isSearchFocused = true; model.isSearching = false } }
        .toolbar {
            ToolbarItem {
                Picker("View As", selection: $model.look) {
                    Label("Covers", systemImage: "square.grid.2x2").tag(LibraryModel.Look.covers).help("Show the covers (⌘1)")
                    Label("List", systemImage: "list.bullet").tag(LibraryModel.Look.list).help("Show a list to sort by any column (⌘2)")
                }
                .pickerStyle(.segmented)
            }
            ToolbarItem { sortAndFilter }
            ToolbarItem {
                Button("Inspector", systemImage: "sidebar.trailing") { model.isInspecting.toggle() }.help("Show or hide the chosen copy’s details")
            }
        }
    }

    private var sortAndFilter: some View {
        Menu {
            // The list is sorted by its columns.
            if model.look == .covers {
                Picker("Sort By", selection: $model.sort) {
                    Text("Title").tag(ShelfSort.title)
                    Text("Date Added").tag(ShelfSort.added)
                    Text("Value").tag(ShelfSort.value)
                    Text("Price Paid").tag(ShelfSort.paid)
                }
                .pickerStyle(.inline)
            }
            Picker("Kind", selection: $model.kind) {
                Text("All Kinds").tag(ItemKind?.none)
                Text("Games").tag(ItemKind?.some(.game))
                Text("Consoles").tag(ItemKind?.some(.console))
                Text("Accessories").tag(ItemKind?.some(.accessory))
                Text("Books").tag(ItemKind?.some(.book))
                Text("Movies").tag(ItemKind?.some(.movie))
            }
            .pickerStyle(.inline)
        } label: {
            Label("Sort and Filter", systemImage: model.kind == nil ? "line.3.horizontal.decrease" : "line.3.horizontal.decrease.circle.fill")
        }
        .help("Sort the covers, or show one kind")
    }

    private var title: Text {
        switch model.place {
        case .collection: Text("Collection")
        case .wishlist: Text("Wishlist")
        case .review: Text("To Review")
        case .books: Text("Books")
        case .movies: Text("Movies")
        case .platform(let name): Text(platformLabel(name))
        }
    }

    private func subtitle(_ copies: [ShelfCopy]) -> Text {
        let count = Text("\(copies.count) copies")
        let worth = ShelfTotal.of(copies).map { $0.rounded(.app) }
        guard model.place != .wishlist, !worth.isEmpty else { return count }
        return Text("\(count), worth \(worth.formatted(.list(type: .and).locale(.app)))")
    }

    @ViewBuilder private var empty: some View {
        if model.shelf.isEmpty {
            ContentUnavailableView {
                Label("Your Collection Goes Here", systemImage: "books.vertical")
            } description: {
                Text("On your phone, open Collecium’s Settings, then Backup, and save a copy. Bring the file here and restore it.")
            } actions: {
                Button("Restore Backup…") { model.isChoosing = true }.buttonStyle(.borderedProminent)
            }
        } else if !model.text.isEmpty {
            ContentUnavailableView.search(text: model.text)
        } else if model.kind != nil {
            ContentUnavailableView {
                Label("Nothing Here With This Filter", systemImage: "line.3.horizontal.decrease")
            } actions: {
                Button("Show All Kinds") { model.kind = nil }
            }
        } else if model.place == .wishlist {
            ContentUnavailableView("Nothing on Your Wishlist", systemImage: "heart")
        } else {
            ContentUnavailableView("Nothing Left to Review", systemImage: "checkmark.circle")
        }
    }
}

private struct CoverGrid: View {
    @Bindable var model: LibraryModel
    let copies: [ShelfCopy]
    @State private var width: CGFloat = 0

    private static let cell: CGFloat = 132
    private var columns: Int { max(1, Int((width - 2 * Space.margin + Space.lg) / (Self.cell + Space.lg))) }

    var body: some View {
        ScrollViewReader { scroll in
            ScrollView {
                LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: Space.lg), count: columns), spacing: Space.xl) {
                    ForEach(copies) { copy in
                        CoverCell(copy: copy, isSelected: copy.id == model.selected) { model.selected = copy.id }
                            .contextMenu { CopyMenu(copy: copy, model: model) }
                    }
                }
                .padding(Space.margin)
            }
            .onGeometryChange(for: CGFloat.self) { $0.size.width } action: { width = $0 }
            .focusable()
            .focusEffectDisabled()
            .onMoveCommand { direction in
                guard let next = next(direction) else { return }
                model.selected = next
                scroll.scrollTo(next)
            }
        }
    }

    private func next(_ direction: MoveCommandDirection) -> String? {
        guard let now = copies.firstIndex(where: { $0.id == model.selected }) else { return copies.first?.id }
        let step = switch direction {
        case .left: -1
        case .right: 1
        case .up: -columns
        case .down: columns
        @unknown default: 0
        }
        return copies.indices.contains(now + step) ? copies[now + step].id : nil
    }
}

private struct CoverCell: View {
    let copy: ShelfCopy
    let isSelected: Bool
    let choose: () -> Void

    private var origin: String { copy.origin ?? (copy.kind == .book ? "" : platformLabel("")) }

    var body: some View {
        Button(action: choose) {
            VStack(alignment: .leading, spacing: Space.xs) {
                // Boxes stand on the same shelf, whatever their shape.
                Color.clear.aspectRatio(0.62, contentMode: .fit).overlay(alignment: .bottomLeading) {
                    CoverView(name: copy.cover, kind: copy.kind, platform: copy.platform, maxPixels: 480)
                        .overlay { if isSelected { RoundedRectangle(cornerRadius: Space.xs).inset(by: -4).stroke(Palette.accent, lineWidth: 2) } }
                }
                .padding(.bottom, Space.xs)
                // Three lines for all, so the covers of a row stay level.
                Text(verbatim: "\n\n").font(.callout).hidden().frame(maxWidth: .infinity).overlay(alignment: .topLeading) {
                    VStack(alignment: .leading, spacing: 0) {
                        Text(copy.title).fontWeight(.medium).lineLimit(2)
                        Text(copy.value?.text(.app) ?? origin).foregroundStyle(.secondary).lineLimit(1)
                    }
                    .font(.callout)
                }
            }
            .contentShape(.rect)
        }
        .buttonStyle(.plain)
        .help(copy.title)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(Text(verbatim: [copy.title, origin, copy.value?.text(.app)].compactMap(\.self).joined(separator: ", ")))
        .accessibilityAddTraits(isSelected ? [.isButton, .isSelected] : .isButton)
    }
}

private struct CopyTable: View {
    @Bindable var model: LibraryModel
    let copies: [ShelfCopy]

    private var origins: LocalizedStringKey {
        switch model.place {
        case .books: "Author"
        case .movies: "Format"
        case .platform: "Platform"
        default: model.hasMovies ? "Details" : model.hasBooks ? "Platform or Author" : "Platform"
        }
    }

    var body: some View {
        Table(copies, selection: $model.selected, sortOrder: $model.tableOrder) {
            TableColumn("Title", value: \.title, comparator: .localizedStandard) { copy in
                HStack(spacing: Space.sm) {
                    CoverView(name: copy.cover, kind: copy.kind, platform: copy.platform, maxPixels: 80).frame(width: 24, height: 32)
                    Text(copy.title)
                }
            }
            .width(min: 160, ideal: 176)
            TableColumn(origins, value: \.origin, comparator: UnknownLast<String>()) { Text($0.origin ?? "") }.width(min: 80, ideal: 140)
            TableColumn("Completeness", value: \.completenessRank, comparator: UnknownLast<Int>()) { copy in
                if let completeness = copy.completeness { Text(completeness.name(copy.kind)) }
            }
            .width(min: 72, ideal: 114)
            TableColumn("Added", value: \.addedOn, comparator: UnknownLast<Day>()) { Text($0.addedOn?.text(.app) ?? "").monospacedDigit() }.width(min: 80, ideal: 112)
            TableColumn("Paid", value: \.paid, comparator: MoneyOrder(copies.compactMap(\.paid))) { Text($0.paid?.text(.app) ?? "").monospacedDigit() }
                .width(min: 64, ideal: 72).alignment(.trailing)
            TableColumn("Value", value: \.value, comparator: MoneyOrder(copies.compactMap(\.value))) { Text($0.value?.text(.app) ?? "").monospacedDigit() }
                .width(min: 64, ideal: 72).alignment(.trailing)
        }
        .contextMenu(forSelectionType: String.self) { ids in
            if let copy = copies.first(where: { ids.contains($0.id) }) { CopyMenu(copy: copy, model: model) }
        } primaryAction: { _ in model.isInspecting = true }
    }
}

private struct CopyMenu: View {
    let copy: ShelfCopy
    let model: LibraryModel

    var body: some View {
        Button("Show Details") {
            model.selected = copy.id
            model.isInspecting = true
        }
        Button("Copy Title") {
            NSPasteboard.general.clearContents()
            NSPasteboard.general.setString(copy.title, forType: .string)
        }
    }
}
