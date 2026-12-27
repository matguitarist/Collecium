package io.github.matguitarist.collecium.data

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.time.Duration
import java.time.Instant
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class PhotosTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val library by lazy { Library.open(context, "photos-${UUID.randomUUID()}.db") }
    private val photos by lazy { Photos(context) }

    private fun photo(age: Duration = Duration.ofDays(30)): String {
        val name = "photo-${UUID.randomUUID()}.webp"
        photos.write(name, byteArrayOf(1))
        photos.file(name).setLastModified(Instant.now().minus(age).toEpochMilli())
        return name
    }

    private fun item(title: String, cover: String?) = library.addByHand(ItemEdit(title, ItemKind.Game, "NES", cover), "Canada")
    private fun isHere(name: String) = photos.file(name).isFile

    @Test
    fun aReplacedPhotoGoesUnlessAnotherItemShowsIt() {
        val shared = photo()
        val first = item("Paper Harbor", shared)
        val second = item("Tin Lantern", shared)
        library.setCovers(mapOf(first to null))
        photos.dropUnused(shared, library)
        assertEquals(true, isHere(shared))
        library.setCovers(mapOf(second to null))
        photos.dropUnused(shared, library)
        assertEquals(false, isHere(shared))
    }

    /** What a restore or a first sync replaced can come back, and shows its photos. */
    @Test
    fun whatTheSafetyFilesNameStays() {
        val name = photo()
        val safety = File(context.filesDir, "before-restore-photos.json")
        safety.writeText("""{"tables":{"item":[{"cover":"$name"}]}}""")
        photos.dropUnused(name, library)
        photos.sweep(library)
        assertEquals(true, isHere(name))
        safety.delete()
        photos.sweep(library)
        assertEquals(false, isHere(name))
    }

    /** A recent one may be on a form that isn't saved, or come before the rows that show it. */
    @Test
    fun theSweepTakesOnlyOldStrays() {
        val stray = photo()
        val recent = photo(Duration.ofDays(1))
        val shown = photo()
        item("Paper Harbor", shown)
        photos.sweep(library)
        assertEquals(listOf(false, true, true), listOf(stray, recent, shown).map(::isHere))
    }
}
