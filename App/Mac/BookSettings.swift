import AppShellDesign
import ColleciumKit
import SwiftUI

/// Looks every book up again, and lists the ones still without a description.
struct BookSettings: View {
    let model: LibraryModel
    @Environment(\.openWindow) private var openWindow

    private var books: BookLookups { model.books }

    var body: some View {
        let details = books.details
        Form {
            Section {
                if books.askedAt != nil {
                    let done = details.findable - details.left
                    ProgressView(value: Double(done), total: Double(max(details.findable, 1))) {
                        Text("Looking Up Your Books")
                    } currentValueLabel: {
                        Text("\(done) of \(details.findable)").monospacedDigit()
                    }
                    LabeledContent {
                        Button("Stop") { books.stopAll() }
                    } label: {
                        Text(books.isWaiting ? "Waiting to reach Open Library. It goes on by itself." : "Keep Collecium open until it’s done.").foregroundStyle(.secondary)
                    }
                } else {
                    LabeledContent("With a Description") { Text("\(details.all - details.without.count) of \(details.all)").monospacedDigit() }
                    Button("Look Up All Books") { books.startAll() }.disabled(details.findable == 0)
                }
            } footer: {
                Text("Finds each book’s description, genres and pages again, in Collecium’s language. The covers you have stay.")
            }
            if !details.without.isEmpty {
                Section("Without a Description") {
                    ForEach(details.without, id: \.id) { book in
                        LabeledContent {
                            Button("Show") {
                                model.show(book.id)
                                openWindow(id: "main")
                            }
                            .accessibilityLabel("Show \(book.title)")
                        } label: {
                            Text(book.title)
                            if !book.canBeFound { Text("No author or ISBN, so it can’t be looked up") } else if let author = book.author { Text(author) }
                        }
                    }
                }
            }
        }
        .formStyle(.grouped).fitsContent(max: 460)
    }
}
