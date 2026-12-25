package io.github.matguitarist.collecium.data

/** What the app can hold, each with its own pages, catalog and imports. A type that isn't ready is shown, not offered. */
enum class CollectionType(val isReady: Boolean) { Games(true), Books(false), Movies(false), Coins(false) }

/** [id] is what the database keeps: it never changes. */
enum class ItemKind(val id: String) { Game("game"), Console("console"), Accessory("accessory") }

enum class CopyStatus(val id: String) { Owned("owned"), Wanted("wanted") }

/** What came with the copy. */
enum class Completeness(val id: String) { Loose("loose"), Complete("complete"), New("new"), Digital("digital") }

/** How worn each part is, from 1 to 5. Null is not known. */
data class Conditions(val item: Int? = null, val box: Int? = null, val manual: Int? = null, val other: Int? = null)

/** One copy as the collection shows it, with its item's facts. */
data class ShelfCopy(
    val id: String,
    val itemId: String,
    val kind: ItemKind,
    val title: String,
    val platform: String?,
    val status: CopyStatus,
    val cover: String?,
    val isMatched: Boolean,
)
