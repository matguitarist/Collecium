#if DEBUG
import AppKit
import ColleciumKit
import PictureKit

/// A made-up collection for snapshots and the self-test, with covers drawn here: nobody's games, nobody's box art.
enum SeedData {
    /// What a search finds, without going online.
    @Sendable nonisolated static func find(_ kind: ItemKind, _ text: String, _ language: String) async throws -> [NewItem] {
        if text == "offline" { throw URLError(.notConnectedToInternet) }
        let all = [NewItem(kind: .movie, title: "Willow Station", author: "Ana Blé", year: 1998), NewItem(kind: .movie, title: "Willow Station: The Long Way Home", author: "Tom Quai", year: 2004),
                   NewItem(kind: .book, title: "Willow Almanac", author: "Tom Quai", publisher: "Tin Press", year: 2011)]
        return all.filter { $0.kind == kind && TitleKey.of($0.title).contains(TitleKey.of(text)) }
    }

    static func fill(_ library: Library, covers: URL) throws {
        guard try library.shelf().isEmpty else { return }
        try FileManager.default.createDirectory(at: covers, withIntermediateDirectories: true)
        let words = ["Amber Lantern", "Brass Causeway", "Cobalt Reef", "Dusty Meridian", "Ember Garrison", "Frozen Orchard", "Gilded Compass", "Hollow Railway",
                     "Iron Monastery", "Jade Foundry", "Kindled Archive", "Lunar Caravan", "Marble Tundra", "Neon Workshop", "Ochre Citadel", "Paper Harbor",
                     "Quiet Observatory", "Rusted Beacon", "Silver Lagoon: The Long and Winding Northern Coast", "The Tin Keeper", "Umber Quarry", "Velvet Meadow"]
        let platforms = ["Nintendo Switch", "Nintendo Switch", "Nintendo Game Boy Advance", "Nintendo Switch", "Sony Playstation 2", "Nintendo Entertainment System"]
        var items: [Backup.Row] = [], copies: [Backup.Row] = [], values: [Backup.Row] = []
        for (index, title) in words.enumerated() {
            let id = "item-\(index)", cover = "seed-\(index).png", moment = Backup.Cell.text("2026-12-01T10:00:00Z")
            let platform = platforms[index % platforms.count]
            // Two have no cover, one isn't in the catalog.
            let hasCover = index % 9 != 5
            if hasCover { try draw(index, isSquare: platform.contains("Advance"))?.write(to: covers.appending(path: "seed-\(index).heic")) }
            var item: Backup.Row = ["id": .text(id), "createdAt": moment, "updatedAt": moment, "kind": .text(index == 11 ? "console" : "game"), "title": .text(title),
                                    "platform": .text(platform), "year": .number(Int64(1990 + index)), "developer": .text("Tin Press"), "publisher": .text("Tin Press"),
                                    "genres": .text("Action, Puzzle"), "isLeft": .number(0)]
            if index == 14 {
                for column in ["platform", "developer", "genres"] { item[column] = nil }
                item["kind"] = .text("book")
                item["author"] = .text("Ana Blé")
                item["series"] = .text("Citadels 2")
                item["pages"] = .number(212)
                item["genres"] = .text("Fantasy; Children’s Books")
                item["summary"] = .text("The keeper of a small harbor finds that the tide has left her a map, and it is not the map of any sea she knows.\n\nhttps://en.wikipedia.org/wiki/Main_Page")
            }
            if index == 20 {
                for column in ["developer", "publisher", "genres"] { item[column] = nil }
                item["kind"] = .text("movie")
                item["platform"] = .text("Blu-ray")
                item["author"] = .text("Tom Quai")
            }
            if hasCover { item["cover"] = .text(cover) }
            if index != 3 { item["catalogId"] = .number(Int64(index + 1)) }
            items.append(item)
            let completeness = index == 14 ? "complete" : ["new", "complete", "loose", "digital"][index % 4]
            var copy: Backup.Row = ["id": .text("copy-\(index)"), "createdAt": moment, "updatedAt": moment, "itemId": .text(id), "currency": .text("CAD"),
                                    "status": .text(index % 8 == 7 ? "wanted" : "owned"), "completeness": .text(completeness)]
            if index % 5 != 4 {
                copy["paidCents"] = .number(Int64(1999 + index * 500))
                copy["addedOn"] = .text("2025-\(String(format: "%02d", index % 12 + 1))-14")
            }
            if index == 0 {
                copy["conditionBox"] = .number(5)
                copy["place"] = .text("Shelf 2")
                copy["tags"] = .text("cozy, gift")
                copy["notes"] = .text("From the flea market, still in its wrap.")
            }
            copies.append(copy)
            if index % 6 != 5 {
                values.append(["id": .text("value-\(index)"), "createdAt": moment, "updatedAt": moment, "itemId": .text(id), "completeness": .text(completeness),
                               "cents": .number(Int64(10522 - index * 317)), "currency": .text("CAD"), "source": .text("import"), "asOf": .text("2026-12-25")])
            }
        }
        try library.restore(Backup(createdAt: .now, version: Library.version, tables: ["item": items, "copy": copies, "value": values]))
    }

    private static func draw(_ index: Int, isSquare: Bool) -> Data? {
        let (width, height) = (420, isSquare ? 420 : 680)
        guard let page = CGContext(data: nil, width: width, height: height, bitsPerComponent: 8, bytesPerRow: 0, space: CGColorSpace(name: CGColorSpace.sRGB)!,
                                   bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue) else { return nil }
        func ink(_ shift: Double, _ light: Double) -> CGColor {
            NSColor(hue: (Double(index) * 0.137 + shift).truncatingRemainder(dividingBy: 1), saturation: 0.55, brightness: light, alpha: 1).cgColor
        }
        page.setFillColor(ink(0, 0.35))
        page.fill(CGRect(x: 0, y: 0, width: width, height: height))
        page.setFillColor(ink(0.1, 0.9))
        page.fillEllipse(in: CGRect(x: 110, y: height - 300, width: 200, height: 200))
        for step in 0..<4 {
            page.setFillColor(ink(0.5 + Double(step) * 0.04, 0.75 - Double(step) * 0.14))
            page.move(to: CGPoint(x: 0, y: 0))
            page.addLine(to: CGPoint(x: 0, y: 220 - step * 50))
            page.addLine(to: CGPoint(x: 90 + (index * 37 + step * 90) % 260, y: 300 - step * 60))
            page.addLine(to: CGPoint(x: width, y: 160 - step * 40))
            page.addLine(to: CGPoint(x: width, y: 0))
            page.fillPath()
        }
        return page.makeImage().flatMap { Pictures.encode($0, as: .heic) }
    }
}
#endif
