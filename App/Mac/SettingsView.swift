import AppShellDesign
import SwiftUI

enum SettingsTab: String, CaseIterable { case general, appearance, books, sync }

struct SettingsView: View {
    /// Nil when the collection can't be opened.
    let model: LibraryModel?
    @AppStorage("settingsTab") private var tab = SettingsTab.general

    var body: some View {
        TabView(selection: $tab) {
            Tab("General", systemImage: "gearshape", value: SettingsTab.general) {
                Form {
                    LanguagePicker()
                    Section {} footer: { Text("Games and covers: LaunchBox Games Database. Books: Open Library and Wikipedia. Movies: Wikipedia.") }
                }
                .formStyle(.grouped).fitsContent()
            }
            Tab("Appearance", systemImage: "paintpalette", value: SettingsTab.appearance) {
                Form { AppearanceSettings() }.formStyle(.grouped).fitsContent()
            }
            // Only for someone who has books.
            if let model, model.books.details.all > 0 {
                Tab("Books", systemImage: "book.closed", value: SettingsTab.books) { BookSettings(model: model) }
            }
            if let model {
                Tab("Sync", systemImage: "arrow.triangle.2.circlepath", value: SettingsTab.sync) { SyncSettings(model: model) }
            }
        }
        .frame(width: 480)
    }
}
