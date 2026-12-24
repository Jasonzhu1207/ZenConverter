package org.zenconverter.app.conversion

import android.content.ContentResolver
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.system.Os
import android.system.OsConstants
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream

/** Source times are read on the worker, never from the newly encoded cache file. */
internal object MediaFileTimes {
    private fun column(resolver: ContentResolver, uri: Uri, name: String): Long? {
        if (uri.scheme != ContentResolver.SCHEME_CONTENT) return null
        return runCatching {
            resolver.query(uri, arrayOf(name), null, null, null)?.use { cursor ->
                val index = cursor.getColumnIndex(name)
                if (index >= 0 && cursor.moveToFirst() && !cursor.isNull(index)) {
                    cursor.getLong(index).takeIf { it > 0 }
                } else null
            }
        }.getOrNull()
    }

    fun takenMillis(resolver: ContentResolver, uri: Uri): Long? =
        column(resolver, uri, MediaStore.Images.ImageColumns.DATE_TAKEN)

    fun modifiedMillis(resolver: ContentResolver, uri: Uri): Long? {
        // A document provider reports milliseconds. MediaStore indexes whole seconds.
        if (uri.authority == MediaStore.AUTHORITY) {
            column(resolver, uri, MediaStore.MediaColumns.DATE_MODIFIED)
                ?.takeIf { it <= Long.MAX_VALUE / 1000L }
                ?.let { return it * 1000L }
        } else {
            column(resolver, uri, DocumentsContract.Document.COLUMN_LAST_MODIFIED)?.let { return it }
        }
        return runCatching {
            resolver.openFileDescriptor(uri, "r")?.use { descriptor ->
                descriptor.regularFile()?.lastModified()?.takeIf { it > 0 }
            }
        }.getOrNull()
    }

    // Use the already-open output. Reopening a document for writing can truncate it,
    // and neither MediaStore's date columns nor an arbitrary provider path are writable.
    fun restore(output: OutputStream, millis: Long?) {
        if (millis == null || output !is FileOutputStream) return
        runCatching {
            ParcelFileDescriptor.dup(output.fd).use { descriptor ->
                descriptor.regularFile()?.setLastModified(millis)
            }
        }
    }

    private fun ParcelFileDescriptor.regularFile(): File? =
        if (OsConstants.S_ISREG(Os.fstat(fileDescriptor).st_mode)) File("/proc/self/fd/$fd") else null
}
