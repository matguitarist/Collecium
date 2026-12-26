import Foundation

/// What a game runs on, or the disc or tape a movie is on. `catalogName` is LaunchBox's name and the id kept in the database: it never changes.
/// `symbol` and `color` make its tile. The same list as Android's Platform.kt, held to shared/platforms.json.
public struct Platform: Hashable, Sendable {
    public let catalogName: String
    public let label: String
    public let symbol: String
    public let color: UInt32

    public static func named(_ catalogName: String) -> Platform? { byName[catalogName] }

    /// White on a dark color, black on a light one: the one that reads better, always past 4.5:1.
    public var inkIsWhite: Bool { Self.luminance(color) < 0.179 }

    static func luminance(_ rgb: UInt32) -> Double {
        func part(_ shift: UInt32) -> Double {
            let v = Double((rgb >> shift) & 0xFF) / 255
            return v <= 0.03928 ? v / 12.92 : pow((v + 0.055) / 1.055, 2.4)
        }
        return 0.2126 * part(16) + 0.7152 * part(8) + 0.0722 * part(0)
    }

    /// What a movie is on. The rest is what a game runs on.
    public static let formats = ["4K Ultra HD", "Blu-ray", "DVD", "VHS", "LaserDisc"].compactMap(named)
    public static let games = all.filter { !formats.contains($0) }

    private static let byName = Dictionary(uniqueKeysWithValues: all.map { ($0.catalogName, $0) })

    public static let all: [Platform] = [
        Platform(catalogName: "Nintendo Switch 2", label: "Nintendo Switch 2", symbol: "S2", color: 0xB3001B),
        Platform(catalogName: "Nintendo Switch", label: "Nintendo Switch", symbol: "Sw", color: 0xE3000F),
        Platform(catalogName: "Nintendo Wii U", label: "Wii U", symbol: "Wu", color: 0x007896),
        Platform(catalogName: "Nintendo Wii", label: "Wii", symbol: "Wi", color: 0xA9DBE8),
        Platform(catalogName: "Nintendo GameCube", label: "GameCube", symbol: "Gc", color: 0x8478D0),
        Platform(catalogName: "Nintendo 64", label: "Nintendo 64", symbol: "N6", color: 0x1F7A3A),
        Platform(catalogName: "Super Nintendo Entertainment System", label: "Super NES", symbol: "Sn", color: 0x6A5A9E),
        Platform(catalogName: "Nintendo Entertainment System", label: "NES", symbol: "Ne", color: 0x5C5A57),
        Platform(catalogName: "Nintendo 3DS", label: "Nintendo 3DS", symbol: "D3", color: 0xC2185B),
        Platform(catalogName: "Nintendo DS", label: "Nintendo DS", symbol: "Ds", color: 0x6B7580),
        Platform(catalogName: "Nintendo Game Boy Advance", label: "Game Boy Advance", symbol: "Ga", color: 0x4A3AA8),
        Platform(catalogName: "Nintendo Game Boy Color", label: "Game Boy Color", symbol: "Cb", color: 0x0E8A7D),
        Platform(catalogName: "Nintendo Game Boy", label: "Game Boy", symbol: "Gb", color: 0x8B956D),
        Platform(catalogName: "Nintendo Virtual Boy", label: "Virtual Boy", symbol: "Vb", color: 0x7D0A14),
        Platform(catalogName: "Nintendo Game & Watch", label: "Game & Watch", symbol: "Gw", color: 0xD8AD2E),
        Platform(catalogName: "Sony Playstation 5", label: "PlayStation 5", symbol: "P5", color: 0xE4E6EC),
        Platform(catalogName: "Sony Playstation 4", label: "PlayStation 4", symbol: "P4", color: 0x00439C),
        Platform(catalogName: "Sony Playstation 3", label: "PlayStation 3", symbol: "P3", color: 0x2F3036),
        Platform(catalogName: "Sony Playstation 2", label: "PlayStation 2", symbol: "P2", color: 0x24358F),
        Platform(catalogName: "Sony Playstation", label: "PlayStation", symbol: "Ps", color: 0xC9C6BF),
        Platform(catalogName: "Sony Playstation Vita", label: "PS Vita", symbol: "Pv", color: 0x0A6EB8),
        Platform(catalogName: "Sony PSP", label: "PSP", symbol: "Pp", color: 0x4D5560),
        Platform(catalogName: "Microsoft Xbox Series X/S", label: "Xbox Series X|S", symbol: "Xs", color: 0x0B4F0B),
        Platform(catalogName: "Microsoft Xbox One", label: "Xbox One", symbol: "Xo", color: 0x107C10),
        Platform(catalogName: "Microsoft Xbox 360", label: "Xbox 360", symbol: "X3", color: 0x9BC848),
        Platform(catalogName: "Microsoft Xbox", label: "Xbox", symbol: "Xb", color: 0x5DC21E),
        Platform(catalogName: "Sega Dreamcast", label: "Dreamcast", symbol: "Dc", color: 0xF08A24),
        Platform(catalogName: "Sega Saturn", label: "Saturn", symbol: "St", color: 0x3A4A78),
        Platform(catalogName: "Sega 32X", label: "32X", symbol: "S3", color: 0xB8901C),
        Platform(catalogName: "Sega CD", label: "Sega CD", symbol: "Sc", color: 0x1C5FA8),
        Platform(catalogName: "Sega Genesis", label: "Genesis", symbol: "Ge", color: 0x26262B),
        Platform(catalogName: "Sega Master System", label: "Master System", symbol: "Ms", color: 0xA3202B),
        Platform(catalogName: "Sega Game Gear", label: "Game Gear", symbol: "Gg", color: 0x2B6C74),
        Platform(catalogName: "Atari Jaguar", label: "Jaguar", symbol: "Jg", color: 0x8E1B1B),
        Platform(catalogName: "Atari Lynx", label: "Lynx", symbol: "Ly", color: 0xB5651D),
        Platform(catalogName: "Atari 7800", label: "Atari 7800", symbol: "A7", color: 0x7A5C3E),
        Platform(catalogName: "Atari 5200", label: "Atari 5200", symbol: "A5", color: 0x50606B),
        Platform(catalogName: "Atari 2600", label: "Atari 2600", symbol: "A2", color: 0x8A5A2B),
        Platform(catalogName: "SNK Neo Geo AES", label: "Neo Geo", symbol: "Ng", color: 0x1B1B1D),
        Platform(catalogName: "SNK Neo Geo Pocket Color", label: "Neo Geo Pocket Color", symbol: "Np", color: 0x3D7EA6),
        Platform(catalogName: "NEC TurboGrafx-16", label: "TurboGrafx-16", symbol: "Tg", color: 0xE07B28),
        Platform(catalogName: "ColecoVision", label: "ColecoVision", symbol: "Cv", color: 0x37474F),
        Platform(catalogName: "Mattel Intellivision", label: "Intellivision", symbol: "Iv", color: 0x6D4C2F),
        Platform(catalogName: "Windows", label: "PC", symbol: "Pc", color: 0x2F6FB5),
        Platform(catalogName: "4K Ultra HD", label: "4K Ultra HD", symbol: "4K", color: 0x3B2A6B),
        Platform(catalogName: "Blu-ray", label: "Blu-ray", symbol: "Bl", color: 0x0B5FA5),
        Platform(catalogName: "DVD", label: "DVD", symbol: "Dv", color: 0x9A9DA3),
        Platform(catalogName: "VHS", label: "VHS", symbol: "Vh", color: 0x4A3528),
        Platform(catalogName: "LaserDisc", label: "LaserDisc", symbol: "Ld", color: 0xD9B44A),
    ]
}
