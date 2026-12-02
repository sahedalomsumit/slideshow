package com.sahed.slideshow

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.service.wallpaper.WallpaperService
import android.view.SurfaceHolder
import androidx.core.content.ContextCompat
import androidx.core.graphics.withTranslation
import kotlin.math.max

/**
 * A static live wallpaper: the system keeps it running, and the visible image
 * advances once every time the screen turns off, so every unlock shows the next photo.
 */
class SlideshowWallpaperService : WallpaperService() {

    override fun onCreateEngine(): Engine = SlideshowEngine()

    private inner class SlideshowEngine : Engine() {
        private val store = SlideshowStore(this@SlideshowWallpaperService)
        private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
        private var cachedPath: String? = null
        private var cachedBitmap: Bitmap? = null
        private var receiverRegistered = false
        private var advancedSinceOff = false

        private val screenReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                when (intent?.action) {
                    Intent.ACTION_SCREEN_OFF -> {
                        store.advance()
                        advancedSinceOff = true
                    }
                    Intent.ACTION_USER_PRESENT -> {
                        // If the process was restarted between lock and unlock, still
                        // honour the lock instead of skipping this rotation.
                        if (!advancedSinceOff) store.advance()
                        advancedSinceOff = false
                        draw()
                    }
                    Intent.ACTION_SCREEN_ON -> draw()
                }
            }
        }

        override fun onCreate(surfaceHolder: SurfaceHolder) {
            super.onCreate(surfaceHolder)
            // Keep the photo anchored while the home screen scrolls.
            setOffsetNotificationsEnabled(false)
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_USER_PRESENT)
            }
            ContextCompat.registerReceiver(
                this@SlideshowWallpaperService,
                screenReceiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            receiverRegistered = true
        }

        override fun onVisibilityChanged(visible: Boolean) {
            super.onVisibilityChanged(visible)
            if (visible) draw()
        }

        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
            super.onSurfaceChanged(holder, format, width, height)
            draw()
        }

        override fun onSurfaceRedrawNeeded(holder: SurfaceHolder) {
            super.onSurfaceRedrawNeeded(holder)
            draw()
        }

        override fun onSurfaceDestroyed(holder: SurfaceHolder) {
            super.onSurfaceDestroyed(holder)
            recycleCache()
        }

        override fun onDestroy() {
            if (receiverRegistered) {
                try {
                    this@SlideshowWallpaperService.unregisterReceiver(screenReceiver)
                } catch (_: IllegalArgumentException) {
                    // Already unregistered.
                }
                receiverRegistered = false
            }
            recycleCache()
            super.onDestroy()
        }

        private fun draw() {
            val holder = surfaceHolder
            if (!holder.surface.isValid) return
            val canvas: Canvas = try {
                holder.lockCanvas() ?: return
            } catch (_: Exception) {
                return
            }
            try {
                canvas.drawColor(Color.BLACK)
                val bitmap = bitmapForCurrent()
                if (bitmap == null) drawFallback(canvas) else drawCover(canvas, bitmap)
            } finally {
                try {
                    holder.unlockCanvasAndPost(canvas)
                } catch (_: Exception) {
                    // The surface disappeared while drawing.
                }
            }
        }

        private fun bitmapForCurrent(): Bitmap? {
            val file = store.currentPhoto()
            if (file == null) {
                recycleCache()
                return null
            }
            if (file.absolutePath == cachedPath && cachedBitmap?.isRecycled == false) {
                return cachedBitmap
            }
            recycleCache()
            cachedBitmap = try {
                BitmapFactory.decodeFile(file.absolutePath)
            } catch (_: Exception) {
                null
            } catch (_: OutOfMemoryError) {
                null
            }
            cachedPath = file.absolutePath
            return cachedBitmap
        }

        private fun drawCover(canvas: Canvas, bitmap: Bitmap) {
            val factor = max(
                canvas.width.toFloat() / bitmap.width,
                canvas.height.toFloat() / bitmap.height
            )
            val dx = (canvas.width - bitmap.width * factor) / 2f
            val dy = (canvas.height - bitmap.height * factor) / 2f
            canvas.withTranslation(dx, dy) {
                scale(factor, factor)
                drawBitmap(bitmap, 0f, 0f, paint)
            }
        }

        private fun drawFallback(canvas: Canvas) {
            paint.shader = LinearGradient(
                0f, 0f, 0f, canvas.height.toFloat(),
                0xFF244E43.toInt(), 0xFF102F28.toInt(), Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, 0f, canvas.width.toFloat(), canvas.height.toFloat(), paint)
            paint.shader = null
        }

        private fun recycleCache() {
            cachedBitmap?.recycle()
            cachedBitmap = null
            cachedPath = null
        }
    }
}
