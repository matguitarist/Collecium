package io.github.matguitarist.collecium.sync

import android.content.Context
import io.github.matguitarist.androidlib.sync.SyncBucket
import io.github.matguitarist.androidlib.sync.SyncBucketKey
import io.github.matguitarist.androidlib.sync.SyncCrypto
import io.github.matguitarist.androidlib.sync.SyncEngine
import io.github.matguitarist.androidlib.sync.SyncFileFolder
import io.github.matguitarist.androidlib.sync.SyncState
import io.github.matguitarist.androidlib.sync.SyncVault
import io.github.matguitarist.collecium.backup.Backup
import io.github.matguitarist.collecium.data.FoundBook
import io.github.matguitarist.collecium.data.FoundMovie
import io.github.matguitarist.collecium.data.Library
import io.github.matguitarist.collecium.data.Photos
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.util.Base64

/** Whole libraries, in Android's own SQLite. The Mac's LibrarySyncTests. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class LibrarySyncTest {
    @get:Rule val temporary = TemporaryFolder()
    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val key = ByteArray(32) { it.toByte() }

    private inner class Device(name: String) {
        val library = Library.open(context, "$name-${temporary.root.name}.db")
        val safety = File(temporary.root, "$name-before.json")
        val store = LibrarySync(library, Photos(context), safety)
        var state = SyncState(name)
        private val folder by lazy { SyncFileFolder(File(temporary.root, "place")) }

        fun sync() {
            val engine = SyncEngine(SyncState.read(state.json())!!, key, folder)
            assertNull(engine.run(store))
            state = engine.state
        }
        val titles get() = library.shelf().map { it.title }
    }

    private fun sample() = (Backup.read(File(System.getProperty("shared")!!, "library/backup.json").readText(), Library.VERSION) as Backup.Reading.Read).backup

    private fun restore(library: Library, backup: Backup) {
        for ((name, data) in backup.photos) Photos(context).write(name, Base64.getDecoder().decode(data))
        library.restore(backup)
    }

    @Test fun aCollectionReachesAnEmptyPhone() {
        val a = Device("A")
        val b = Device("B")
        restore(a.library, sample())
        a.sync()
        b.sync()
        assertEquals(6, b.titles.size)
        assertEquals(a.titles, b.titles)
        assertEquals(a.store.records(), b.store.records())
        // Nothing left to say, and nothing said to have changed: a change starts a sync.
        val changes = b.library.changes.value
        val sent = a.state.nextSeq
        repeat(2) { a.sync(); b.sync() }
        assertEquals(changes, b.library.changes.value)
        assertEquals(sent to 1, a.state.nextSeq to b.state.nextSeq)
    }

    @Test fun offlineWorkOnBothSidesMergesAndADeletedCopyStaysGone() {
        val a = Device("A")
        val b = Device("B")
        restore(a.library, sample())
        b.library.restore(sample())
        a.sync()
        b.sync()
        assertEquals("it had nothing to add", 1, b.state.nextSeq)
        assertTrue(b.safety.exists())

        val gone = a.library.shelf().first()
        a.library.setDeleted(gone.id, true)
        val movie = b.library.add(FoundMovie("Willow Station", "Ana Blé", 1998))
        repeat(2) { a.sync(); b.sync() }
        assertEquals(a.store.records(), b.store.records())
        assertTrue("Willow Station" in a.titles && b.library.shelf().none { it.id == gone.id })

        // Taken back, long after.
        a.library.setDeleted(gone.id, false)
        b.library.setDeleted(b.library.item(movie)!!.copies.single().id, true)
        repeat(2) { a.sync(); b.sync() }
        assertEquals(a.store.records(), b.store.records())
        assertTrue("Willow Station" !in a.titles && b.library.shelf().any { it.id == gone.id })
    }

    @Test fun aCoverChosenOnOneShowsOnTheOther() {
        val a = Device("A")
        val b = Device("B")
        val book = a.library.add(FoundBook("Willow Almanac", "Tom Quai"))
        a.sync()
        b.sync()
        val photo = "photo-0f0f0f0f-0000-4000-8000-000000000001.heic"
        Photos(context).write(photo, byteArrayOf(1, 2, 3))
        b.library.setCovers(mapOf(b.library.shelf().single().itemId to photo))
        b.sync()
        a.sync()
        assertEquals(photo, a.library.item(book)!!.cover)
        assertEquals(a.store.records(), b.store.records())
    }

    @Test fun theSameThingAddedOnEachBeforeSyncIsNotDoubled() {
        val a = Device("A")
        val b = Device("B")
        for (each in listOf(a, b)) each.library.add(FoundBook("Willow Almanac", "Tom Quai"))
        b.library.scan("9780000000002")
        a.sync()
        b.sync()
        a.sync()
        assertEquals(listOf("Willow Almanac"), a.titles)
        assertEquals(a.store.records(), b.store.records())
        assertEquals("its scans stay", 1, b.library.scans().size)
    }

    /**
     * The phone's side of tools/test-sync.sh, against a real bucket on the Mac. Its first time, it joins with a book and a
     * game of its own; then it goes on from where it was. What it has is written for the Mac to compare.
     */
    @Test fun meetsTheMac() {
        val bucket = System.getenv("SYNC_BUCKET")
        assumeTrue(bucket != null)
        val place = File(System.getenv("SYNC_PHONE")!!)
        val saved = File(place, "state.json")
        val copy = File(place, "phone.json")
        val device = Device("Phone")
        if (copy.exists()) restore(device.library, (Backup.read(copy.readText(), Library.VERSION) as Backup.Reading.Read).backup)
        else device.library.add(FoundBook("Willow Almanac", "Tom Quai"))
        val folder = SyncBucket(SyncBucketKey.parse(bucket!!)!!)
        val state = if (saved.exists()) SyncState.read(saved.readText())!! else device.state
        val engine = SyncEngine(state, SyncVault.read(folder)!!.unlock("made up for a test", "collecium"), folder)
        assertNull(engine.run(device.store))
        assertTrue(engine.state.held.isEmpty())
        assertTrue("photos come too", device.store.files().all { device.store.readFile(it) != null })
        place.mkdirs()
        saved.writeText(engine.state.json())
        copy.writeText(device.library.backup().text())
    }
}
