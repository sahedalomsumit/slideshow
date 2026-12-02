package com.sahed.slideshow

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import androidx.core.graphics.scale
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

/** Copies picked photos into private app storage at a wallpaper-friendly size. */
object PhotoLibrary {
    const val MAX_PHOTOS = 30
    private const val MAX_DIMENSION = 2880
    private const val JPEG_QUALITY = 92

    fun importPhotos(resolver: ContentResolver, uris: List<Uri>, dir: File): List<File> {
        dir.mkdirs()
        val imported = mutableListOf<File>()
        for (uri in uris) {
            val target = File(dir, "slide_${UUID.randomUUID().toString().take(12)}.jpg")
            try {
                val bitmap = decode(resolver, uri) ?: continue
                FileOutputStream(target).use { bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it) }
                bitmap.recycle()
                if (target.length() > 0) imported += target else target.delete()
            } catch (_: Exception) {
                target.delete()
            } catch (_: OutOfMemoryError) {
                target.delete()
            }
        }
        return imported
    }

    private fun decode(resolver: ContentResolver, uri: Uri): Bitmap? =
        if (Build.VERSION.SDK_INT >= 28) decodeModern(resolver, uri) else decodeLegacy(resolver, uri)

    /**
     * Lists image documents beneath a SAF document tree (recursively, breadth-first
     * by folder), stopping once [limit] images are found. Returns content URIs that
     * can be handed straight to [importPhotos].
     */
    fun folderImages(resolver: ContentResolver, treeUri: Uri, limit: Int): List<Uri> {
        val images = ArrayList<Uri>(limit.coerceAtMost(64))
        fun walk(root: Uri) {
            if (images.size >= limit) return
            val treeDocumentId = try {
                DocumentsContract.getTreeDocumentId(root)
            } catch (_: Exception) {
                return
            }
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(root, treeDocumentId)
            val subfolders = mutableListOf<String>()
            try {
                resolver.query(
                    children,
                    arrayOf(
                        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                        DocumentsContract.Document.COLUMN_MIME_TYPE
                    ),
                    null, null, null
                )?.use { cursor ->
                    while (cursor.moveToNext() && images.size < limit) {
                        val id = cursor.getString(0) ?: continue
                        val mime = cursor.getString(1).orEmpty()
                        when {
                            mime == DocumentsContract.Document.MIME_TYPE_DIR -> subfolders += id
                            mime.startsWith("image/", ignoreCase = true) ->
                                images += DocumentsContract.buildDocumentUriUsingTree(root, id)
                        }
                    }
                }
            } catch (_: Exception) {
                // The provider may not support tree queries; skip this folder.
            }
            for (id in subfolders) {
                if (images.size >= limit) break
                walk(DocumentsContract.buildDocumentUriUsingTree(root, id))
            }
        }
        walk(treeUri)
        return images
    }

    @androidx.annotation.RequiresApi(28)
    private fun decodeModern(resolver: ContentResolver, uri: Uri): Bitmap? {
        val source = ImageDecoder.createSource(resolver, uri)
        return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.isMutableRequired = false
            val longest = max(info.size.width, info.size.height)
            if (longest > MAX_DIMENSION) {
                val scale = MAX_DIMENSION.toFloat() / longest
                decoder.setTargetSize(
                    (info.size.width * scale).roundToInt().coerceAtLeast(1),
                    (info.size.height * scale).roundToInt().coerceAtLeast(1)
                )
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun decodeLegacy(resolver: ContentResolver, uri: Uri): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / sample > MAX_DIMENSION * 2) sample *= 2
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = resolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, options)
        } ?: return null

        val orientation = try {
            resolver.openInputStream(uri)?.use {
                ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            } ?: ExifInterface.ORIENTATION_NORMAL
        } catch (_: Exception) {
            ExifInterface.ORIENTATION_NORMAL
        }
        val upright = applyOrientation(decoded, orientation)
        val longest = max(upright.width, upright.height)
        if (longest <= MAX_DIMENSION) return upright

        val scale = MAX_DIMENSION.toFloat() / longest
        val scaled = upright.scale(
            (upright.width * scale).roundToInt().coerceAtLeast(1),
            (upright.height * scale).roundToInt().coerceAtLeast(1)
        )
        if (scaled !== upright) upright.recycle()
        return scaled
    }

    private fun applyOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.setScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.setRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.setRotate(-90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(-90f)
            else -> return bitmap
        }
        return try {
            val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
            if (rotated !== bitmap) bitmap.recycle()
            rotated
        } catch (_: OutOfMemoryError) {
            bitmap
        }
    }
}
