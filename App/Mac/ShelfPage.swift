import AppShellDesign
import ColleciumKit
import SwiftUI

extension LibraryModel.Place {
    var name: Text {
        switch self {
        case .games: Text("Video Games")
        case .books: Text("Books")
        case .movies: Text("Movies")
        case .wishlist: Text("Wishlist")
        case .review: Text("To Review")
        case .platform(let name): Text(platformLabel(name))
        }
    }

    var symbol: String {
        switch self {
        case .games, .platform: "gamecontroller"
        case .books: "book.closed"
        case .movies: "film"
        case .wishlist: "heart"
        case .review: "questionmark.circle"
        }
    }
}

/// The copies of the place chosen in the sidebar, as covers or as a list.
struct ShelfPage: View {
    @Bindable var model: LibraryModel
    @FocusState private var isSearchFocused: Bool

    var body: some View {
        let groups = model.groups
        let copies = groups.flatMap(\.copies)
        Group {
            if copies.isEmpty { empty } else if model.look == .covers { CoverGrid(model: model, groups: groups) } else { CopyTable(model: model, groups: groups) }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .navigationTitle(isUnstarted ? Text(verbatim: "Collecium") : model.place.name)
        .navigationSubtitle(subtitle(copies))
        .searchable(text: $model.text, prompt: "Search")
        .searchFocused($isSearchFocused)
        .onChange(of: model.isSearching) { if model.isSearching { isSearchFocused = true; model.isSearching = false } }
        .toolbar {
            ToolbarItem {
                Button("Add…", systemImage: "plus") { model.startAdding() }.disabled(!model.canAdd).help("Add to this collection (⌘N)")
            }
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
            if !model.kinds.isEmpty {
                Picker("Kind", selection: $model.kind) {
                    Text("All Kinds").tag(ItemKind?.none)
                    Text("Games").tag(ItemKind?.some(.game))
                    Text("Consoles").tag(ItemKind?.some(.console))
                    Text("Accessories").tag(ItemKind?.some(.accessory))
                    if model.kinds.contains(.book) {
                        Text("Books").tag(ItemKind?.some(.book))
                        Text("Movies").tag(ItemKind?.some(.movie))
                    }
                }
                .pickerStyle(.inline)
            }
        } label: {
            Label("Sort and Filter", systemImage: model.kind == nil ? "line.3.horizontal.decrease" : "line.3.horizontal.decrease.circle.fill")
        }
        .disabled(model.look == .list && model.kinds.isEmpty)
        .help("Sort the covers, or show one kind")
    }

    /// Not one collection yet, and the place is where it would be.
    private var isUnstarted: Bool { model.collections.isEmpty && LibraryModel.Place.collections.contains(model.place) }

    private func subtitle(_ copies: [ShelfCopy]) -> Text {
        if isUnstarted { return Text(verbatim: "") }
        let count = Text("\(copies.count) copies")
        let worth = ShelfTotal.of(copies).map { $0.rounded(.app) }
        guard model.place != .wishlist, !worth.isEmpty else { return count }
        return Text("\(count), worth \(worth.formatted(.list(type: .and).locale(.app)))")
    }

    @ViewBuilder private var empty: some View {
        if isUnstarted {
            ContentUnavailableView {
                Label("Your Collection Goes Here", systemImage: "books.vertical")
            } description: {
                Text("Start one here, or bring the one on your phone: open Collecium’s Settings there, then Backup, save a copy, and restore that file here.")
            } actions: {
                // One above the other: side by side, they are wider than the page of a small window.
                VStack(spacing: Space.sm) {
                    Menu("New Collection") { NewCollectionItems(model: model) }.menuStyle(.button).buttonStyle(.borderedProminent).fixedSize()
                    Button("Restore Backup…") { model.isChoosing = true }
                }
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
        } else if model.place == .review {
            ContentUnavailableView("Nothing Left to Review", systemImage: "checkmark.circle")
        } else {
            ContentUnavailableView {
                Label("Nothing Here Yet", systemImage: model.place.symbol)
            } actions: {
                VStack(spacing: Space.sm) {
                    Button("Add…") { model.startAdding() }.buttonStyle(.borderedProminent)
                    if model.canRemove(model.place) { Button("Remove Collection") { model.remove(model.place) } }
                }
            }
        }
    }
}

private struct CoverGrid: View {
    @Bindable var model: LibraryModel
    let groups: [LibraryModel.Group]
    @Environment(\.undoManager) private var undo
    @State private var width: CGFloat = 0

    private static let cell: CGFloat = 132
    private var columns: Int { max(1, Int((width - 2 * Space.margin + Space.lg) / (Self.cell + Space.lg))) }

    var body: some View {
        ScrollViewReader { scroll in
            ScrollView {
                LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: Space.lg), count: columns), spacing: Space.xl) {
                    ForEach(groups) { group in
                        Section {
                            ForEach(group.copies) { copy in
                                CoverCell(copy: copy, isSelected: copy.id == model.selected) { model.selected = copy.id }
                                    .contextMenu { CopyMenu(copy: copy, model: model, undo: undo) }
                            }
                        } header: {
                            if model.isSearchingAll {
                                group.place.name.font(.headline).frame(maxWidth: .infinity, alignment: .leading).accessibilityAddTraits(.isHeader)
                            }
                        }
                    }
                }
                .padding(Space.margin)
            }
            .onGeometryChange(for: CGFloat.self) { $0.size.width } action: { width = $0 }
            .focusable()
            .focusEffectDisabled()
            .onDeleteCommand { if let copy = model.selected { model.delete(copy, undo: undo) } }
            .onMoveCommand { direction in
                guard let next = next(direction) else { return }
                model.selected = next
                scroll.scrollTo(next)
            }
        }
    }

    /// Up and down keep to the column, or to the end of a shorter row, from one group to the next too.
    private func next(_ direction: MoveCommandDirection) -> String? {
        let rows = groups.flatMap { group in
            stride(from: 0, to: group.copies.count, by: columns).map { Array(group.copies[$0..<min($0 + columns, group.copies.count)]) }
        }
        let copies = rows.flatMap(\.self)
        guard let now = copies.firstIndex(where: { $0.id == model.selected }),
              let row = rows.firstIndex(where: { $0.contains { $0.id == model.selected } }),
              let column = rows[row].firstIndex(where: { $0.id == model.selected }) else { return copies.first?.id }
        func beside(_ index: Int) -> String? { copies.indices.contains(index) ? copies[index].id : nil }
        func inRow(_ index: Int) -> String? { rows.indices.contains(index) ? rows[index][min(column, rows[index].count - 1)].id : nil }
        return switch direction {
        case .left: beside(now - 1)
        case .right: beside(now + 1)
        case .up: inRow(row - 1)
        case .down: inRow(row + 1)
        @unknown default: nil
        }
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
    let groups: [LibraryModel.Group]
    @Environment(\.undoManager) private var undo

    private var copies: [ShelfCopy] { groups.flatMap(\.copies) }

    private var origins: LocalizedStringKey {
        if model.isSearchingAll { return "Details" }
        return switch model.place {
        case .books: "Author"
        case .movies: "Format"
        case .games, .review, .platform: "Platform"
        case .wishlist: "Details"
        }
    }

    var body: some View {
        Table(of: ShelfCopy.self, selection: $model.selected, sortOrder: $model.tableOrder) {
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
        } rows: {
            if model.isSearchingAll {
                ForEach(groups) { group in
                    Section { ForEach(group.copies) { TableRow($0) } } header: { group.place.name }
                }
            } else {
                ForEach(copies) { TableRow($0) }
            }
        }
        .contextMenu(forSelectionType: String.self) { ids in
            if let copy = copies.first(where: { ids.contains($0.id) }) { CopyMenu(copy: copy, model: model, undo: undo) }
        } primaryAction: { _ in model.isInspecting = true }
        .onDeleteCommand { if let copy = model.selected { model.delete(copy, undo: undo) } }
    }
}

private struct CopyMenu: View {
    let copy: ShelfCopy
    let model: LibraryModel
    let undo: UndoManager?

    var body: some View {
        Button("Show Details") {
            model.selected = copy.id
            model.isInspecting = true
        }
        Button("Copy Title") {
            NSPasteboard.general.clearContents()
            NSPasteboard.general.setString(copy.title, forType: .string)
        }
        Divider()
        Button("Delete") { model.delete(copy.id, undo: undo) }
    }
}
