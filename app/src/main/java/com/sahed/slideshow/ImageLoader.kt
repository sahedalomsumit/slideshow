package com.sahed.slideshow

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.widget.ImageView
import java.io.File
import java.util.concurrent.Executors
import kotlin.math.max

/** Small, dependency-free bitmap loader for the grid and the hero preview. */
object ImageLoader {
    private val cache = object : LruCache<String, Bitmap>(16 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }
    private val executor = Executors.newFixedThreadPool(2)
    private val main = Handler(Looper.getMainLooper())

    fun load(file: File, view: ImageView, targetPx: Int) {
        val key = "${file.absolutePath}#$targetPx"
        view.tag = key
        val cached = synchronized(cache) { cache.get(key) }
        if (cached != null) {
            view.setImageBitmap(cached)
            return
        }
        view.setImageBitmap(null)
        executor.execute {
            val bitmap = decode(file, targetPx) ?: return@execute
            synchronized(cache) { cache.put(key, bitmap) }
            main.post {
                if (view.tag == key) view.setImageBitmap(bitmap)
            }
        }
    }

    fun clear(view: ImageView) {
        view.tag = null
        view.setImageBitmap(null)
    }

    private fun decode(file: File, targetPx: Int): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            var sample = 1
            while (max(bounds.outWidth, bounds.outHeight) / sample > targetPx * 2 && sample < 16) sample *= 2
            val options = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            BitmapFactory.decodeFile(file.absolutePath, options)
        } catch (_: Exception) {
            null
        } catch (_: OutOfMemoryError) {
            null
        }
    }
}
