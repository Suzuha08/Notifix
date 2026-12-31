package com.notifix.app.provider

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.notifix.app.NotifixApp
import java.io.FileNotFoundException

/**
 * IPC ContentProvider bridging NoticeFix app configuration and the cached ANIP bundle
 * directly into SystemUI without requiring world-readable SharedPreferences or Root.
 */
class NotifixProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor {
        val app = context?.applicationContext as? NotifixApp
        val payload = app?.repository?.buildSyncPayloadJson() ?: "{}"
        return MatrixCursor(arrayOf(COLUMN_PAYLOAD)).apply {
            addRow(arrayOf(payload))
        }
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (uri.lastPathSegment == PATH_ANIP_BUNDLE) {
            val app = context?.applicationContext as? NotifixApp
                ?: throw FileNotFoundException("Notifix application unavailable")
            val (bundleFile, _) = app.repository.ensureSeedBundlePresent()
            if (!bundleFile.exists() || !bundleFile.isFile) {
                throw FileNotFoundException("ANIP bundle has not been synced yet")
            }
            return ParcelFileDescriptor.open(bundleFile, ParcelFileDescriptor.MODE_READ_ONLY)
        }
        throw FileNotFoundException("Unsupported URI: $uri")
    }

    override fun getType(uri: Uri): String? = when (uri.lastPathSegment) {
        PATH_ANIP_BUNDLE -> "application/octet-stream"
        else -> "application/json"
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?
    ): Int = 0

    companion object {
        const val AUTHORITY = "com.notifix.app.provider.NotifixProvider"
        const val PATH_CONFIG = "config"
        const val PATH_ANIP_BUNDLE = "anip-bundle"
        const val COLUMN_PAYLOAD = "payload"

        val CONFIG_URI: Uri = Uri.parse("content://$AUTHORITY/$PATH_CONFIG")
        val ANIP_BUNDLE_URI: Uri = Uri.parse("content://$AUTHORITY/$PATH_ANIP_BUNDLE")
    }
}
