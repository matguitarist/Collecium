package io.github.matguitarist.collecium.backup

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver

/** The folder was moved or deleted: Android takes the access back, and says so by throwing. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class BackupFolderTest {
    private class Gone : ContentProvider() {
        override fun onCreate() = true
        override fun query(uri: Uri, columns: Array<String>?, where: String?, values: Array<String>?, order: String?) = throw SecurityException("Permission Denial")
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, where: String?, values: Array<String>?) = 0
        override fun update(uri: Uri, values: ContentValues?, where: String?, args: Array<String>?) = 0
    }

    @Test
    fun aFolderThatsGoneHasNoBackupsToShow() = runBlocking {
        val context: Context = RuntimeEnvironment.getApplication()
        val authority = "com.android.externalstorage.documents"
        ShadowContentResolver.registerProviderInternal(authority, Gone())
        val backups = Backups(context, "gone.db")
        backups.choose(DocumentsContract.buildTreeDocumentUri(authority, "primary:Documents/Gone"))
        assertNull(backups.folderName())
        assertEquals(emptyList<BackupCopy>(), backups.list())
    }
}
