package io.github.matguitarist.collecium.sync

import android.content.Context
import io.github.matguitarist.androidlib.store.SecretStore
import io.github.matguitarist.androidlib.store.writeTextAtomically
import io.github.matguitarist.androidlib.sync.GoogleAccess
import io.github.matguitarist.androidlib.sync.SyncKeeper
import io.github.matguitarist.androidlib.sync.SyncRecords
import io.github.matguitarist.androidlib.sync.SyncStore
import io.github.matguitarist.collecium.BuildConfig
import io.github.matguitarist.collecium.data.Library
import io.github.matguitarist.collecium.data.Merging
import io.github.matguitarist.collecium.data.Photos
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import java.io.File

/** One collection on all the person's devices: with their Google account, or storage of their own. One for each store. */
class Sync private constructor(context: Context, store: String) {
    /** Null until Collecium has a Google Cloud project: then Google Drive isn't offered. */
    val google: GoogleAccess? = if (BuildConfig.GOOGLE_DRIVE) GoogleAccess(context) else null

    private val library = Library.open(context, store)

    val keeper = SyncKeeper(
        SyncKeeper.Configuration(
            app = "collecium", secrets = SecretStore(context, "sync-$store"), folder = File(context.filesDir, "sync-$store"),
            driveFolder = if (context.packageName.endsWith(".debug")) "collecium-debug" else "collecium",
        ),
        LibrarySync(library, Photos(context), File(context.filesDir, "before-sync-$store.json")), google,
    )

    init {
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch { library.changes.drop(1).collect { keeper.changed() } }
    }

    companion object {
        private val open = HashMap<String, Sync>()

        fun open(context: Context, store: String = "library.db"): Sync =
            synchronized(open) { open.getOrPut(store) { Sync(context.applicationContext, store) } }
    }
}

/** The library, as sync sees it. [safety] is what was here before the first sync. */
internal class LibrarySync(private val library: Library, private val photos: Photos, private val safety: File) : SyncStore {
    override fun records(): SyncRecords = Merging.records(library.backup().tables)

    override fun join(remote: SyncRecords): Set<String> {
        val before = library.backup()
        if (before.copies > 0) safety.writeTextAtomically(before.text())
        return library.join(remote)
    }

    override fun apply(incoming: SyncRecords, sent: SyncRecords, known: SyncRecords): Set<String> = library.apply(incoming, sent, known)

    /** The person's own photos. The other covers are fetched by each device. */
    override fun files(): Set<String> =
        library.backup().rows("item").filter { "deletedAt" !in it }.mapNotNull { it["cover"] as? String }.filter(Photos::isPhoto).toSet()

    override fun readFile(name: String): ByteArray? = photos.read(name)
    override fun keepFile(name: String, data: ByteArray) = photos.write(name, data)
}
