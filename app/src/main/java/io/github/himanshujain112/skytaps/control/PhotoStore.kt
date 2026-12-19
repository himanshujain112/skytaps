package io.github.himanshujain112.skytaps.control

import android.content.ContentValues
import android.content.Context
import android.graphics.ImageDecoder
import android.net.Uri
import android.provider.MediaStore
import android.provider.MediaStore.Images.Media
import android.util.Base64
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest

private const val MAX_BYTES = 48L * 1024 * 1024
private const val ALBUM = "Pictures/Skytaps/"

// Keep both row metadata and a content fingerprint. A recycled ID or a same-size edit is not a match.
internal data class PhotoIdentity(val metadata: Map<String, String>, val digest: String)
internal data class SavedPhoto(val uri: Uri, val identity: PhotoIdentity)

internal class PhotoStore(private val context: Context) {
    private val resolver = context.contentResolver

    // Validate our own copy, since the camera might still have the scratch file open.
    private suspend fun validate(source: ImageDecoder.Source) {
        // Decode a bounded sample. ImageDecoder rejects partial files by default.
        ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            check(info.mimeType == "image/jpeg")
            val side = maxOf(info.size.width, info.size.height)
            check(side in 1..32_768)
            decoder.setTargetSampleSize(maxOf(1, side / 512))
        }.recycle()
        currentCoroutineContext().ensureActive()
    }

    suspend fun save(source: File): SavedPhoto {
        check(source.length() in 1..MAX_BYTES)
        val values = ContentValues().apply {
            put(Media.DISPLAY_NAME, source.name)
            put(Media.RELATIVE_PATH, ALBUM)
            put(Media.MIME_TYPE, "image/jpeg")
            put(Media.IS_PENDING, 1)
        }
        // Only this app receives the MediaStore URI. The camera has access to the scratch file alone.
        val uri = checkNotNull(resolver.insert(Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values))
        val digest: String
        try {
            digest = checkNotNull(resolver.openOutputStream(uri)).use { out ->
                source.inputStream().use { fingerprint(it, out) }
            }
            validate(ImageDecoder.createSource(resolver, uri))
            check(resolver.update(uri, ContentValues().apply { put(Media.IS_PENDING, 0) },
                "${Media.DISPLAY_NAME}=? AND ${Media.IS_PENDING}=1", arrayOf(source.name)) == 1)
        } catch (error: Exception) {
            // Never roll back a published picture, even if the caller stopped during verification.
            try {
                resolver.delete(uri, "${Media.DISPLAY_NAME}=? AND ${Media.IS_PENDING}=1", arrayOf(source.name))
            } catch (cleanup: Exception) { error.addSuppressed(cleanup) }
            throw error
        }
        val saved = mediaIdentity(uri)
        check(saved.metadata[Media.DISPLAY_NAME] == source.name && saved.digest == digest)
        return SavedPhoto(uri, saved)
    }

    private suspend fun mediaIdentity(uri: Uri): PhotoIdentity {
        val fields = arrayOf(Media._ID, Media.DISPLAY_NAME, Media.RELATIVE_PATH, Media.IS_PENDING,
            Media.MIME_TYPE, Media.SIZE, Media.DATE_MODIFIED, Media.OWNER_PACKAGE_NAME,
            Media.GENERATION_MODIFIED, Media.IS_TRASHED)
        val metadata = checkNotNull(resolver.query(uri, fields, null, null, null)).use { cursor ->
            check(cursor.count == 1 && cursor.moveToFirst())
            fields.associateWith { checkNotNull(cursor.getString(cursor.getColumnIndexOrThrow(it))) }
        }
        check(metadata[Media.IS_PENDING] == "0" && metadata[Media.RELATIVE_PATH] == ALBUM)
        check(metadata[Media.OWNER_PACKAGE_NAME] == context.packageName && metadata[Media.IS_TRASHED] == "0")
        return PhotoIdentity(metadata, checkNotNull(resolver.openInputStream(uri)).use { fingerprint(it) })
    }

    suspend fun delete(photo: SavedPhoto, checkApproval: suspend () -> Unit): Boolean {
        val uri = photo.uri
        if (mediaIdentity(uri) != photo.identity) return false
        // Include the original row version in the mutation as well as checking the bytes before it.
        val fields = photo.identity.metadata
        val selection = fields.keys.joinToString(" AND ") { "$it=?" }
        val args = fields.values.toTypedArray()
        checkApproval()
        if (resolver.delete(uri, selection, args) != 1) return false
        return resolver.query(uri, arrayOf(Media._ID), null, null, null)?.use { it.count == 0 } == true
    }

    private suspend fun fingerprint(input: InputStream, copy: OutputStream? = null): String {
        val hash = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)
        var size = 0L
        while (true) {
            currentCoroutineContext().ensureActive()
            val count = input.read(buffer)
            if (count < 0) break
            size += count
            check(size <= MAX_BYTES)
            hash.update(buffer, 0, count)
            copy?.write(buffer, 0, count)
        }
        check(size > 0)
        return Base64.encodeToString(hash.digest(), Base64.NO_WRAP)
    }
}
