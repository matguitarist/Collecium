#if DEBUG
import AppShellDesign
import AppTestKit
import SwiftUI

/// Every page in light and dark, on made-up data: tools/snap.sh.
enum Snapshot {
    static func runIfRequested(model: LibraryModel, openSettings: OpenSettingsAction) {
        guard let run = SnapshotRun.requested(layoutData: { GridProbes.shared.layoutData(window: $0) }) else { return }
        Task {
            await run.start()
            if ProcessInfo.processInfo.environment["APP_SYNC"] == "on" { try? await model.sync.startDrive() }
            let first = model.shelf.first?.id
            await run.shoot("games", show: { model.selected = first }, hide: {})
            await run.shoot("table", show: { model.look = .list }, hide: { model.look = .covers })
            await run.shoot("wishlist", show: { model.place = .wishlist }, hide: { model.place = .games })
            await run.shoot("review", show: { model.place = .review }, hide: { model.place = .games })
            await run.shoot("platform", show: { model.place = .platform("Nintendo Game Boy Advance") }, hide: { model.place = .games })
            await run.shoot("book", show: { model.place = .books; model.selected = "copy-14" }, hide: { model.place = .games; model.selected = first })
            await run.shoot("movie", show: { model.place = .movies; model.selected = "copy-20" }, hide: { model.place = .games; model.selected = first })
            await run.shoot("search", show: { model.text = "c" }, hide: { model.text = "" })
            await run.shoot("search-table", show: { model.look = .list; model.text = "c" }, hide: { model.look = .covers; model.text = "" })
            await run.shoot("no-match", show: { model.text = "zzz" }, hide: { model.text = "" })
            await run.shoot("add", window: { WindowShot.mainWindow()?.attachedSheet }, settle: .seconds(2), show: { model.place = .movies; model.adding = .init(kind: .movie, text: "willow") }, hide: { model.adding = nil; model.place = .games })
            await run.shoot("add-hand", window: { WindowShot.mainWindow()?.attachedSheet }, show: { model.place = .games; model.startAdding() }, hide: { model.adding = nil })
            if model.shelf.isEmpty { await run.shoot("started", show: { model.start(.books) }, hide: { model.remove(.books) }) }
            await run.shootSettings(tabs: SettingsTab.allCases.map(\.rawValue), open: { openSettings() },
                                    select: { UserDefaults.standard.set($0, forKey: "settingsTab") })
            run.finish()
        }
    }
}
#endif
