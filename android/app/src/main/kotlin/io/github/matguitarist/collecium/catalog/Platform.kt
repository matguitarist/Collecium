package io.github.matguitarist.collecium.catalog

enum class Maker(val label: String?) { Nintendo("Nintendo"), Sony("Sony"), Microsoft("Microsoft"), Sega("Sega"), Atari("Atari"), Other(null), Film(null) }

/**
 * What a game runs on, or the disc or tape a movie is on. [catalogName] is LaunchBox's name and the id kept in the database: it never changes.
 * [symbol] and [color] make its tile.
 */
enum class Platform(val catalogName: String, val label: String, val symbol: String, val color: Long, val maker: Maker) {
    Switch2("Nintendo Switch 2", "Nintendo Switch 2", "S2", 0xFFB3001B, Maker.Nintendo),
    Switch("Nintendo Switch", "Nintendo Switch", "Sw", 0xFFE3000F, Maker.Nintendo),
    WiiU("Nintendo Wii U", "Wii U", "Wu", 0xFF007896, Maker.Nintendo),
    Wii("Nintendo Wii", "Wii", "Wi", 0xFFA9DBE8, Maker.Nintendo),
    GameCube("Nintendo GameCube", "GameCube", "Gc", 0xFF8478D0, Maker.Nintendo),
    Nintendo64("Nintendo 64", "Nintendo 64", "N6", 0xFF1F7A3A, Maker.Nintendo),
    SuperNes("Super Nintendo Entertainment System", "Super NES", "Sn", 0xFF6A5A9E, Maker.Nintendo),
    Nes("Nintendo Entertainment System", "NES", "Ne", 0xFF5C5A57, Maker.Nintendo),
    Nintendo3DS("Nintendo 3DS", "Nintendo 3DS", "D3", 0xFFC2185B, Maker.Nintendo),
    NintendoDS("Nintendo DS", "Nintendo DS", "Ds", 0xFF6B7580, Maker.Nintendo),
    GameBoyAdvance("Nintendo Game Boy Advance", "Game Boy Advance", "Ga", 0xFF4A3AA8, Maker.Nintendo),
    GameBoyColor("Nintendo Game Boy Color", "Game Boy Color", "Cb", 0xFF0E8A7D, Maker.Nintendo),
    GameBoy("Nintendo Game Boy", "Game Boy", "Gb", 0xFF8B956D, Maker.Nintendo),
    VirtualBoy("Nintendo Virtual Boy", "Virtual Boy", "Vb", 0xFF7D0A14, Maker.Nintendo),
    GameAndWatch("Nintendo Game & Watch", "Game & Watch", "Gw", 0xFFD8AD2E, Maker.Nintendo),
    PlayStation5("Sony Playstation 5", "PlayStation 5", "P5", 0xFFE4E6EC, Maker.Sony),
    PlayStation4("Sony Playstation 4", "PlayStation 4", "P4", 0xFF00439C, Maker.Sony),
    PlayStation3("Sony Playstation 3", "PlayStation 3", "P3", 0xFF2F3036, Maker.Sony),
    PlayStation2("Sony Playstation 2", "PlayStation 2", "P2", 0xFF24358F, Maker.Sony),
    PlayStation("Sony Playstation", "PlayStation", "Ps", 0xFFC9C6BF, Maker.Sony),
    PSVita("Sony Playstation Vita", "PS Vita", "Pv", 0xFF0A6EB8, Maker.Sony),
    PSP("Sony PSP", "PSP", "Pp", 0xFF4D5560, Maker.Sony),
    XboxSeries("Microsoft Xbox Series X/S", "Xbox Series X|S", "Xs", 0xFF0B4F0B, Maker.Microsoft),
    XboxOne("Microsoft Xbox One", "Xbox One", "Xo", 0xFF107C10, Maker.Microsoft),
    Xbox360("Microsoft Xbox 360", "Xbox 360", "X3", 0xFF9BC848, Maker.Microsoft),
    Xbox("Microsoft Xbox", "Xbox", "Xb", 0xFF5DC21E, Maker.Microsoft),
    Dreamcast("Sega Dreamcast", "Dreamcast", "Dc", 0xFFF08A24, Maker.Sega),
    Saturn("Sega Saturn", "Saturn", "St", 0xFF3A4A78, Maker.Sega),
    Sega32X("Sega 32X", "32X", "S3", 0xFFB8901C, Maker.Sega),
    SegaCD("Sega CD", "Sega CD", "Sc", 0xFF1C5FA8, Maker.Sega),
    Genesis("Sega Genesis", "Genesis", "Ge", 0xFF26262B, Maker.Sega),
    MasterSystem("Sega Master System", "Master System", "Ms", 0xFFA3202B, Maker.Sega),
    GameGear("Sega Game Gear", "Game Gear", "Gg", 0xFF2B6C74, Maker.Sega),
    Jaguar("Atari Jaguar", "Jaguar", "Jg", 0xFF8E1B1B, Maker.Atari),
    Lynx("Atari Lynx", "Lynx", "Ly", 0xFFB5651D, Maker.Atari),
    Atari7800("Atari 7800", "Atari 7800", "A7", 0xFF7A5C3E, Maker.Atari),
    Atari5200("Atari 5200", "Atari 5200", "A5", 0xFF50606B, Maker.Atari),
    Atari2600("Atari 2600", "Atari 2600", "A2", 0xFF8A5A2B, Maker.Atari),
    NeoGeo("SNK Neo Geo AES", "Neo Geo", "Ng", 0xFF1B1B1D, Maker.Other),
    NeoGeoPocketColor("SNK Neo Geo Pocket Color", "Neo Geo Pocket Color", "Np", 0xFF3D7EA6, Maker.Other),
    TurboGrafx16("NEC TurboGrafx-16", "TurboGrafx-16", "Tg", 0xFFE07B28, Maker.Other),
    ColecoVision("ColecoVision", "ColecoVision", "Cv", 0xFF37474F, Maker.Other),
    Intellivision("Mattel Intellivision", "Intellivision", "Iv", 0xFF6D4C2F, Maker.Other),
    Windows("Windows", "PC", "Pc", 0xFF2F6FB5, Maker.Other),
    UltraHd("4K Ultra HD", "4K Ultra HD", "4K", 0xFF3B2A6B, Maker.Film),
    BluRay("Blu-ray", "Blu-ray", "Bl", 0xFF0B5FA5, Maker.Film),
    Dvd("DVD", "DVD", "Dv", 0xFF9A9DA3, Maker.Film),
    Vhs("VHS", "VHS", "Vh", 0xFF4A3528, Maker.Film),
    LaserDisc("LaserDisc", "LaserDisc", "Ld", 0xFFD9B44A, Maker.Film),
    ;

    /** White on a dark [color], black on a light one: the one that reads better, always past 4.5:1. */
    val inkIsWhite: Boolean get() = luminance(color) < 0.179

    companion object {
        val games = entries.filter { it.maker != Maker.Film }
        val formats = entries.filter { it.maker == Maker.Film }

        private val byCatalogName = entries.associateBy { it.catalogName }
        fun named(catalogName: String): Platform? = byCatalogName[catalogName]

        internal fun luminance(argb: Long): Double {
            fun part(shift: Int): Double {
                val v = ((argb shr shift) and 0xFF) / 255.0
                return if (v <= 0.03928) v / 12.92 else Math.pow((v + 0.055) / 1.055, 2.4)
            }
            return 0.2126 * part(16) + 0.7152 * part(8) + 0.0722 * part(0)
        }
    }
}
