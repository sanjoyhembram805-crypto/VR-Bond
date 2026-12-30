package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.util.Base64
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

data class ProcessedMedia(
    val mediaId: String,
    val mediaType: GalleryMediaType,
    val title: String,
    val previewBase64: String,
    val widthPx: Int,
    val heightPx: Int,
    val durationSec: Int,
    val sizeBytes: Long,
    val mimeType: String
)

object MediaProcessor {
    private const val MAX_PREVIEW_EDGE = 640
    private const val MAX_RAW_JPEG_BYTES = 185_000
    private const val LOCAL_MEDIA_DIR = "blueheart_media"

    // In-memory LRU cache to keep Compose scrolling silky smooth without decoding Base64 on main thread
    private val bitmapCache = object : LruCache<String, ImageBitmap>(48) {}

    suspend fun decodeBase64ToImageBitmap(cacheKey: String, base64: String): ImageBitmap? {
        if (base64.isBlank()) return null
        bitmapCache.get(cacheKey)?.let { return it }
        return withContext(Dispatchers.Default) {
            try {
                if (base64.length > 400_000) return@withContext null
                val bytes = Base64.decode(base64, Base64.DEFAULT)
                val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return@withContext null
                val img = bmp.asImageBitmap()
                bitmapCache.put(cacheKey, img)
                img
            } catch (_: Exception) {
                null
            }
        }
    }

    fun localVideoFile(context: Context, mediaId: String): File {
        val dir = File(context.applicationContext.filesDir, LOCAL_MEDIA_DIR)
        if (!dir.exists()) dir.mkdirs()
        val safeId = mediaId.replace(Regex("[^a-zA-Z0-9_\\-]"), "")
        return File(dir, "$safeId.mp4")
    }

    fun hasLocalVideo(context: Context, mediaId: String): Boolean =
        localVideoFile(context, mediaId).let { it.exists() && it.length() > 0L }

    suspend fun processPickedMedia(
        context: Context,
        uri: Uri,
        mediaId: String
    ): Result<ProcessedMedia> = withContext(Dispatchers.IO) {
        try {
            val appCtx = context.applicationContext
            val resolver = appCtx.contentResolver
            val mimeType = resolver.getType(uri) ?: "image/jpeg"
            val isVideo = mimeType.startsWith("video/")
            val (displayName, sizeBytes) = queryMeta(appCtx, uri)
            val safeTitle = displayName.take(120).ifBlank {
                if (isVideo) "Shared video" else "Shared photo"
            }

            if (isVideo) {
                val retriever = MediaMetadataRetriever()
                val (frame, durationSec) = try {
                    retriever.setDataSource(appCtx, uri)
                    val durationMs = retriever.extractMetadata(
                        MediaMetadataRetriever.METADATA_KEY_DURATION
                    )?.toLongOrNull() ?: 0L
                    val bmp = retriever.getFrameAtTime(
                        minOf(durationMs / 2, 1_000L) * 1000L,
                        MediaMetadataRetriever.OPTION_CLOSEST_SYNC
                    ) ?: retriever.frameAtTime
                    Pair(bmp, (durationMs / 1000L).toInt().coerceIn(0, 36_000))
                } finally {
                    try {
                        retriever.release()
                    } catch (_: Exception) {
                    }
                }

                // Cache full video privately inside app sandbox for instant in-app playback on sender device
                val destFile = localVideoFile(appCtx, mediaId)
                try {
                    resolver.openInputStream(uri)?.use { input ->
                        FileOutputStream(destFile).use { output ->
                            input.copyTo(output)
                        }
                    }
                } catch (_: Exception) {
                    // Continue with thumbnail sync if video copy fails
                }

                val resized = frame?.let { scaleDown(it, MAX_PREVIEW_EDGE) }
                val jpegBytes = resized?.let { compressUnderLimit(it) } ?: ByteArray(0)
                val b64 = if (jpegBytes.isNotEmpty()) Base64.encodeToString(jpegBytes, Base64.NO_WRAP) else ""

                Result.success(
                    ProcessedMedia(
                        mediaId = mediaId,
                        mediaType = GalleryMediaType.VIDEO,
                        title = safeTitle,
                        previewBase64 = b64,
                        widthPx = resized?.width ?: 0,
                        heightPx = resized?.height ?: 0,
                        durationSec = durationSec,
                        sizeBytes = sizeBytes.coerceIn(0L, 500_000_000L),
                        mimeType = mimeType.take(64)
                    )
                )
            } else {
                val decoded = decodeSampledBitmap(appCtx, uri, MAX_PREVIEW_EDGE)
                    ?: return@withContext Result.failure(IllegalStateException("Unable to read photo"))
                val rotated = applyExifRotation(appCtx, uri, decoded)
                val resized = scaleDown(rotated, MAX_PREVIEW_EDGE)
                val jpegBytes = compressUnderLimit(resized)
                val b64 = Base64.encodeToString(jpegBytes, Base64.NO_WRAP)
                if (b64.length > 345_000) {
                    return@withContext Result.failure(IllegalStateException("Photo preview is too large to sync"))
                }

                Result.success(
                    ProcessedMedia(
                        mediaId = mediaId,
                        mediaType = GalleryMediaType.PHOTO,
                        title = safeTitle,
                        previewBase64 = b64,
                        widthPx = resized.width,
                        heightPx = resized.height,
                        durationSec = 0,
                        sizeBytes = sizeBytes.coerceIn(0L, 500_000_000L),
                        mimeType = mimeType.take(64)
                    )
                )
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Scans a user-granted SAF directory tree (zero broad storage permission)
     * and returns up to [maxItems] image/video child document URIs sorted newest first.
     */
    suspend fun listFolderMedia(
        context: Context,
        treeUri: Uri,
        maxItems: Int = 8
    ): List<Pair<Uri, String>> = withContext(Dispatchers.IO) {
        val results = mutableListOf<Triple<Uri, String, Long>>()
        try {
            val resolver = context.applicationContext.contentResolver
            val docId = DocumentsContract.getTreeDocumentId(treeUri)
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
            val projection = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_LAST_MODIFIED
            )
            resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val idCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val mimeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                val nameCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val modCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
                while (cursor.moveToNext()) {
                    val mime = if (mimeCol >= 0) cursor.getString(mimeCol).orEmpty() else ""
                    if (mime.startsWith("image/") || mime.startsWith("video/")) {
                        val childId = cursor.getString(idCol)
                        val name = if (nameCol >= 0) cursor.getString(nameCol).orEmpty() else "memory"
                        val mod = if (modCol >= 0) cursor.getLong(modCol) else 0L
                        val childUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childId)
                        results.add(Triple(childUri, "$childId|$mod|$name", mod))
                    }
                }
            }
        } catch (_: Exception) {
        }
        results.sortedByDescending { it.third }.take(maxItems).map { it.first to it.second }
    }

    private fun queryMeta(context: Context, uri: Uri): Pair<String, Long> {
        var name = ""
        var size = 0L
        try {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0 && !cursor.isNull(nameIdx)) name = cursor.getString(nameIdx)
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) size = cursor.getLong(sizeIdx)
                }
            }
        } catch (_: Exception) {
        }
        return name to size
    }

    private fun decodeSampledBitmap(context: Context, uri: Uri, maxEdge: Int): Bitmap? {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, boundsOpts)
        }
        val origW = boundsOpts.outWidth
        val origH = boundsOpts.outHeight
        if (origW <= 0 || origH <= 0) return null
        var sample = 1
        while (max(origW, origH) / sample > maxEdge * 2) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        return context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, opts)
        }
    }

    private fun applyExifRotation(context: Context, uri: Uri, bitmap: Bitmap): Bitmap {
        return try {
            val orientation = context.contentResolver.openInputStream(uri)?.use { stream ->
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            } ?: ExifInterface.ORIENTATION_NORMAL
            val degrees = when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
            if (degrees == 0f) return bitmap
            val matrix = Matrix().apply { postRotate(degrees) }
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        } catch (_: Exception) {
            bitmap
        }
    }

    private fun scaleDown(bitmap: Bitmap, maxEdge: Int): Bitmap {
        val w = bitmap.width
        val h = bitmap.height
        val longest = max(w, h)
        if (longest <= maxEdge) return bitmap
        val ratio = maxEdge.toFloat() / longest.toFloat()
        val newW = (w * ratio).roundToInt().coerceAtLeast(1)
        val newH = (h * ratio).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, newW, newH, true)
    }

    private fun compressUnderLimit(bitmap: Bitmap): ByteArray {
        var quality = 80
        var output = ByteArray(0)
        while (quality >= 25) {
            val baos = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, quality, baos)
            output = baos.toByteArray()
            if (output.size <= MAX_RAW_JPEG_BYTES) return output
            quality -= 10
        }
        return output
    }
}
