package dev.tedbin.vetra

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import dev.tedbin.vetra.core.session.AttachmentTokenRegistry
import java.io.FileNotFoundException

/**
 * Unexported ContentProvider for zero-plaintext-on-disk attachment streaming via [openPipeHelper].
 *
 * Security invariants:
 * - `android:exported="false"`, `android:grantUriPermissions="true"`.
 * - Every URI uses a session-bound 256-bit random opaque token resolved via [tokenRegistry].
 * - Streams decrypted bytes directly from Rust `VaultHandle.readAttachmentToFd` into the
 *   pipe write-end without ever touching flash storage; Kotlin passes `output.fd` inside `use`
 *   while Rust `dup`s its own `OwnedFd`.
 * - Locking the vault immediately invokes [revokeAllGrants] to clear tokens and call
 *   `Context.revokeUriPermission` on every issued URI.
 */
class VetraAttachmentProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? {
        val token = uri.lastPathSegment ?: return null
        val grant = tokenRegistry.resolve(token) ?: return null
        val cols = projection ?: arrayOf(OpenableColumns.DISPLAY_NAME)
        val cursor = MatrixCursor(cols, 1)
        val row = arrayOfNulls<Any>(cols.size)
        for (i in cols.indices) {
            if (cols[i] == OpenableColumns.DISPLAY_NAME) {
                row[i] = grant.attachmentName
            }
        }
        cursor.addRow(row)
        return cursor
    }

    override fun getType(uri: Uri): String {
        val token = uri.lastPathSegment ?: return "application/octet-stream"
        return tokenRegistry.resolve(token)?.mimeType ?: "application/octet-stream"
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = 0

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") {
            throw FileNotFoundException("VetraAttachmentProvider is strictly read-only")
        }
        val token = uri.lastPathSegment
            ?: throw FileNotFoundException("Missing attachment token")
        val grant = tokenRegistry.resolve(token)
            ?: throw FileNotFoundException("Attachment token expired or vault locked")

        return openPipeHelper(
            uri,
            grant.mimeType,
            null,
            grant,
        ) { output: ParcelFileDescriptor, _: Uri, _: String, _: Bundle?, args: AttachmentTokenRegistry.Grant? ->
            val resolved = args ?: return@openPipeHelper
            if (resolved.handle.isLocked()) return@openPipeHelper
            output.use { pfd ->
                runCatching {
                    resolved.handle.readAttachmentToFd(
                        entryUuid = resolved.entryUuid,
                        name = resolved.attachmentName,
                        targetRawFd = pfd.fd,
                    )
                }
            }
        }
    }

    companion object {
        val tokenRegistry = AttachmentTokenRegistry()

        fun buildAttachmentUri(context: Context, token: String): Uri =
            Uri.Builder()
                .scheme("content")
                .authority("${context.packageName}.attachment")
                .appendPath("v1")
                .appendPath(token)
                .build()

        fun revokeAllGrants(context: Context) {
            val revokedTokens = tokenRegistry.invalidateAll()
            for (token in revokedTokens) {
                val uri = buildAttachmentUri(context, token)
                runCatching {
                    context.revokeUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            }
        }
    }
}
