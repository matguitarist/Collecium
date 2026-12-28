import AppShellDesign
import ColleciumKit
import SwiftUI

/// The chosen copy: its cover, what the person knows of it, and the item's facts.
struct CopyInspector: View {
    let model: LibraryModel

    var body: some View {
        if let copy = model.shelf.first(where: { $0.id == model.selected }), let item = try? model.library.item(copy.itemId) {
            ScrollView {
                VStack(alignment: .leading, spacing: Space.xl) {
                    CoverEditor(model: model, item: item)
                    VStack(alignment: .leading, spacing: Space.xs) {
                        Text(item.title).font(.title2.bold()).textSelection(.enabled)
                        Text(verbatim: [item.kind == .book ? item.author : item.platform.map(platformLabel), item.year.map(String.init), item.developer].compactMap(\.self).joined(separator: ", "))
                            .foregroundStyle(.secondary)
                    }
                    Text(item.copies.count == 1 ? "Your Copy" : "Your Copies").font(.headline)
                        .padding(.bottom, -Space.sm)
                    ForEach(item.copies) { each in CopyCard(copy: each, kind: item.kind, value: each.completeness.flatMap { item.values[$0] }) }
                    let facts = [("Director", item.kind == .movie ? item.author : nil), ("Series", item.series), ("Developer", item.developer), ("Publisher", item.publisher),
                                 ("Pages", item.pages.map(String.init)), ("Genres", item.kind == .book ? item.genres.map(genreNames) : item.genres)] as [(LocalizedStringKey, String?)]
                    let summary = item.summary.map(BookFacts.parts)
                    if summary != nil || facts.contains(where: { $0.1 != nil }) { Text("About").font(.headline).padding(.bottom, -Space.sm) }
                    if facts.contains(where: { $0.1 != nil }) {
                        Rows { ForEach(facts.indices, id: \.self) { if let fact = facts[$0].1 { Line(facts[$0].0) { Text(fact) } } } }
                    }
                    if let summary {
                        VStack(alignment: .leading, spacing: Space.sm) {
                            Text(summary.text).textSelection(.enabled)
                            // Its licence asks for the source to be named.
                            if let page = summary.page { Link("From Wikipedia (CC BY-SA)", destination: page).font(.callout) }
                        }
                    }
                    if item.kind == .book { LookUpAgain(books: model.books, item: item.id) }
                }
                .padding(Space.margin)
            }
        } else {
            ContentUnavailableView("No Copy Chosen", systemImage: "square.dashed", description: Text("Choose one to see its details."))
        }
    }
}

/// Asks for one book's details now, and says what came of it.
private struct LookUpAgain: View {
    let books: BookLookups
    let item: String
    @Environment(\.undoManager) private var undo

    var body: some View {
        HStack(spacing: Space.sm) {
            Button("Look Up Again") { Task { await books.lookUp(item, undo: undo) } }
                .disabled(books.running.contains(item))
                .help("Finds the description, genres and pages again, in Collecium’s language. The cover stays.")
            if books.running.contains(item) { ProgressView().controlSize(.small) }
            if let answer = books.answers[item] { Text(words(answer)).font(.callout).foregroundStyle(.secondary) }
        }
    }

    private func words(_ answer: BookLookups.Answer) -> LocalizedStringKey {
        switch answer {
        case .updated: "Updated"
        case .same: "Already up to date"
        case .nothing: "Nothing found"
        case .noAuthor: "It has no author or ISBN to look for"
        case .offline: "Open Library can’t be reached"
        }
    }
}

/// The ones Collecium finds have a name in each language. Any other stays as it is.
private func genreNames(_ genres: String) -> String {
    let names: [String: LocalizedStringResource] = [
        "Fantasy": "Fantasy", "Science Fiction": "Science Fiction", "Mystery": "Mystery", "Thriller": "Thriller",
        "Horror": "Horror", "Romance": "Romance", "Historical Fiction": "Historical Fiction", "Comics": "Comics",
        "Children’s Books": "Children’s Books", "Short Stories": "Short Stories", "Poetry": "Poetry", "Theater": "Theater",
        "Humor": "Humor", "Biography": "Biography", "History": "History", "Science": "Science",
        "Philosophy": "Philosophy", "Psychology": "Psychology", "Religion": "Religion", "Art": "Art",
        "Cooking": "Cooking", "Travel": "Travel", "Business": "Business", "Self-Help": "Self-Help",
        "Computers": "Computers",
    ]
    return genres.components(separatedBy: "; ").map { name in names[name].map { String(localized: $0) } ?? name }.joined(separator: ", ")
}

private struct CopyCard: View {
    let copy: CopyDetail
    let kind: ItemKind
    let value: ItemValue?

    var body: some View {
        Rows {
            if copy.status == .wanted { Line("Status") { Text("On Your Wishlist") } }
            if let completeness = copy.completeness { Line(kind == .book ? "New or Used" : "Completeness") { Text(completeness.name(kind)) } }
            if let grade = copy.conditions.item { Line("Item") { Text("\(grade) of 5") } }
            if let grade = copy.conditions.box { Line("Box") { Text("\(grade) of 5") } }
            if let grade = copy.conditions.manual { Line("Manual") { Text("\(grade) of 5") } }
            if let grade = copy.conditions.other { Line("Other Parts") { Text("\(grade) of 5") } }
            if let paid = copy.paid { Line("Price Paid") { Text(paid.text(.app)) } }
            if let day = copy.addedOn { Line("Added") { Text(day.text(.app)) } }
            if let place = copy.place { Line("Place") { Text(place) } }
            if let tags = copy.tags { Line("Tags") { Text(tags) } }
            if let value {
                HStack {
                    VStack(alignment: .leading) {
                        Text("Value")
                        if let day = value.asOf?.text(.app) {
                            Text(value.isImported ? "Imported \(day)" : "Typed \(day)").font(.callout).foregroundStyle(.secondary)
                        }
                    }
                    Spacer()
                    PriceSticker(money: value.money)
                }
                .accessibilityElement(children: .combine)
            }
            if let notes = copy.notes {
                VStack(alignment: .leading, spacing: Space.xs) {
                    Text("Notes")
                    Text(notes).foregroundStyle(.secondary).textSelection(.enabled)
                }
            }
        }
    }
}

/// Lines in a card, with a hairline between them.
private struct Rows<Content: View>: View {
    @ViewBuilder let content: Content

    var body: some View {
        VStack(alignment: .leading, spacing: Space.sm) {
            Group(subviews: content) { lines in
                ForEach(lines) { line in
                    line
                    if line.id != lines.last?.id { Divider() }
                }
            }
        }
        .padding(Space.md)
        .cardBackground()
    }
}

private struct Line<Value: View>: View {
    let name: LocalizedStringKey
    let value: Value

    init(_ name: LocalizedStringKey, @ViewBuilder value: () -> Value) {
        self.name = name
        self.value = value()
    }

    var body: some View {
        HStack(alignment: .firstTextBaseline) {
            Text(name)
            Spacer(minLength: Space.md)
            value.foregroundStyle(.secondary).multilineTextAlignment(.trailing).textSelection(.enabled).fixedSize(horizontal: false, vertical: true)
        }
        .accessibilityElement(children: .combine)
    }
}

/// What a copy is worth, on the shop's orange sticker. The only place this orange is.
private struct PriceSticker: View {
    let money: Money

    var body: some View {
        Text(money.text(.app)).font(.title3.bold().monospacedDigit()).foregroundStyle(Color(hex: 0x1B1206))
            .padding(.horizontal, Space.sm).padding(.vertical, Space.xs)
            .background(Color(light: 0xFF5B1F, dark: 0xFF6A2E), in: .rect(cornerRadius: Space.xs))
    }
}
