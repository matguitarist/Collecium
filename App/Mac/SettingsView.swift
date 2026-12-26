import AppShellDesign
import SwiftUI

enum SettingsTab: String, CaseIterable { case general, appearance }

struct SettingsView: View {
    @AppStorage("settingsTab") private var tab = SettingsTab.general

    var body: some View {
        TabView(selection: $tab) {
            Tab("General", systemImage: "gearshape", value: SettingsTab.general) {
                Form {
                    LanguagePicker()
                    Section {} footer: { Text("Games and covers: LaunchBox Games Database.") }
                }
                .formStyle(.grouped).fitsContent()
            }
            Tab("Appearance", systemImage: "paintpalette", value: SettingsTab.appearance) {
                Form { AppearanceSettings() }.formStyle(.grouped).fitsContent()
            }
        }
        .frame(width: 480)
    }
}
