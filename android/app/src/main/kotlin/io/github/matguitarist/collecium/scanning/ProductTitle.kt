package io.github.matguitarist.collecium.scanning

import io.github.matguitarist.collecium.catalog.Platform

/** One way to read a shop's name for a product: a game's title, and the platform it's for. */
data class ProductGuess(val title: String, val platform: Platform)

/** Reads names like "Bayonetta 3 - Nintendo Switch (US Version)", as shops write them. */
object ProductTitle {
    /** Every reading worth asking the catalog, the most literal first. Empty when no platform is named. */
    fun guesses(name: String): List<ProductGuess> {
        val found = mutableListOf<ProductGuess>()
        var rest = name
        // The last platform named is the one it's for: "1-2 Switch - Nintendo Switch". Then the one before, as for
        // "Xbox Series X / Xbox One", once what's left was tried as it is.
        repeat(3) {
            val (range, platform) = lastPlatform(rest) ?: return@repeat
            rest = rest.removeRange(range)
            titles(rest).forEach { found += ProductGuess(it, platform) }
        }
        return found.distinct()
    }

    /** The name with nothing but what may be the title, to start a search with. */
    fun searchText(name: String): String =
        guesses(name).lastOrNull { it.platform == guesses(name).first().platform }?.title ?: titles(name).lastOrNull() ?: name

    private fun lastPlatform(name: String): Pair<IntRange, Platform>? {
        val lower = name.lowercase()
        return words.flatMap { (word, platform) ->
            generateSequence(lower.indexOf(word)) { lower.indexOf(word, it + 1) }.takeWhile { it >= 0 }
                .filter { isWord(lower, it, it + word.length) }.map { (it until it + word.length) to platform }
        }.maxWithOrNull(compareBy({ it.first.last }, { it.first.count() }))
    }

    private fun isWord(text: String, from: Int, to: Int) =
        text.getOrNull(from - 1)?.isLetterOrDigit() != true && text.getOrNull(to)?.isLetterOrDigit() != true

    /** As it is, without what's in brackets, without shop words at its ends, then only what's before a dash. */
    private fun titles(name: String): List<String> {
        val bare = StringBuilder()
        var depth = 0
        for (char in name) when (char) {
            '(', '[' -> depth++
            ')', ']' -> depth = maxOf(0, depth - 1)
            else -> if (depth == 0) bare.append(char)
        }
        val plain = trimmed(bare.toString())
        val short = withoutShopWords(plain)
        val beforeDash = withoutShopWords(trimmed(plain.substringBefore(" - ")))
        return listOf(trimmed(name), plain, short, beforeDash).filter { title -> title.any { it.isLetterOrDigit() } }.distinct()
    }

    private fun trimmed(text: String) = text.split(' ', '\n', '\t').filter { it.isNotEmpty() }.joinToString(" ").trim(' ', '-', ',', ':', '/', '|', '–', '(', ')', '[', ']')

    private fun withoutShopWords(title: String): String {
        var words = title.split(' ')
        while (words.size > 1 && plain(words.last()) in shopWords) words = words.dropLast(1)
        while (words.size > 1 && plain(words.first()) in brands) words = words.drop(1)
        return trimmed(words.joinToString(" "))
    }

    private fun plain(word: String) = word.lowercase().filter { it.isLetterOrDigit() }

    private val brands = setOf("nintendo", "sony", "microsoft", "sega", "brand", "new")
    private val shopWords = setOf(
        "", "video", "game", "games", "edition", "standard", "version", "us", "usa", "canada", "canadian", "english", "french", "bilingual",
        "new", "brand", "sealed", "physical", "cartridge", "disc", "for", "on", "by", "only", "import", "nintendo", "sony", "microsoft",
        "exclusive", "launch", "day", "one", "jeu", "neuf", "anglais", "francais", "français",
    )

    private val words: List<Pair<String, Platform>> = listOf(
        Platform.Switch2 to listOf("nintendo switch 2", "switch 2"),
        Platform.Switch to listOf("nintendo switch", "switch"),
        Platform.WiiU to listOf("nintendo wii u", "wii u", "wiiu"),
        Platform.Wii to listOf("nintendo wii", "wii"),
        Platform.GameCube to listOf("nintendo gamecube", "gamecube", "game cube"),
        Platform.Nintendo64 to listOf("nintendo 64", "n64"),
        Platform.SuperNes to listOf("super nintendo entertainment system", "super nintendo", "super nes", "snes"),
        Platform.Nes to listOf("nintendo entertainment system", "nes"),
        Platform.Nintendo3DS to listOf("nintendo 3ds", "3ds"),
        Platform.NintendoDS to listOf("nintendo ds", "nds"),
        Platform.GameBoyAdvance to listOf("nintendo game boy advance", "game boy advance", "gameboy advance", "gba"),
        Platform.GameBoyColor to listOf("nintendo game boy color", "game boy color", "gameboy color", "gbc"),
        Platform.GameBoy to listOf("nintendo game boy", "game boy", "gameboy"),
        Platform.PlayStation5 to listOf("sony playstation 5", "playstation 5", "ps5"),
        Platform.PlayStation4 to listOf("sony playstation 4", "playstation 4", "ps4"),
        Platform.PlayStation3 to listOf("sony playstation 3", "playstation 3", "ps3"),
        Platform.PlayStation2 to listOf("sony playstation 2", "playstation 2", "ps2"),
        Platform.PSVita to listOf("playstation vita", "ps vita"),
        Platform.PSP to listOf("playstation portable", "sony psp", "psp"),
        Platform.PlayStation to listOf("sony playstation", "playstation 1", "playstation", "ps1", "psx"),
        Platform.XboxSeries to listOf("microsoft xbox series x", "xbox series x|s", "xbox series x/s", "xbox series x", "xbox series s"),
        Platform.XboxOne to listOf("microsoft xbox one", "xbox one"),
        Platform.Xbox360 to listOf("microsoft xbox 360", "xbox 360"),
        Platform.Xbox to listOf("microsoft xbox", "xbox"),
        Platform.Dreamcast to listOf("sega dreamcast", "dreamcast"),
        Platform.Saturn to listOf("sega saturn"),
        Platform.Genesis to listOf("sega genesis", "sega mega drive"),
        Platform.GameGear to listOf("sega game gear", "game gear"),
        Platform.MasterSystem to listOf("sega master system"),
        Platform.Atari2600 to listOf("atari 2600"),
        Platform.Windows to listOf("windows", "pc"),
    ).flatMap { (platform, names) -> names.map { it to platform } }
}
