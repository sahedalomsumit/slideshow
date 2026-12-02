package com.sahed.slideshow

import android.annotation.SuppressLint
import android.content.Context
import androidx.core.content.edit
import java.io.File

/**
 * Single source of truth shared by the app and the wallpaper engine.
 * Photos are copied into app storage, so no content permissions survive a reboot.
 */
@SuppressLint("ApplySharedPref") // Index writes are rare, and commit() finishes before the screen sleeps.
class SlideshowStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    val photoDir: File = File(context.applicationContext.filesDir, "wallpapers").apply { mkdirs() }

    fun photos(): List<File> {
        val raw = prefs.getString(KEY_PHOTOS, null).orEmpty()
        if (raw.isBlank()) return emptyList()
        return raw.split('\n').mapNotNull { name ->
            if (name.isBlank()) null else File(photoDir, name).takeIf { it.isFile }
        }
    }

    fun setPhotos(files: List<File>) {
        val existing = files.filter { it.isFile }
        val index = currentIndex().coerceIn(0, (existing.size - 1).coerceAtLeast(0))
        prefs.edit {
            putString(KEY_PHOTOS, existing.joinToString("\n") { it.name })
            putInt(KEY_INDEX, index)
        }
    }

    fun append(files: List<File>) = setPhotos(photos() + files)

    fun currentIndex(): Int = prefs.getInt(KEY_INDEX, 0)

    fun resetPosition() {
        prefs.edit(commit = true) { putInt(KEY_INDEX, 0) }
    }

    fun currentPhoto(): File? {
        val list = photos()
        if (list.isEmpty()) return null
        return list[currentIndex().coerceIn(0, list.lastIndex)]
    }

    /** Returns the photo that should now be on screen. Called once per screen-off. */
    fun advance(): File? {
        val list = photos()
        if (list.isEmpty()) {
            prefs.edit(commit = true) { putInt(KEY_INDEX, 0) }
            return null
        }
        val current = currentIndex().coerceIn(0, list.lastIndex)
        val next = if (list.size == 1) 0 else (current + 1) % list.size
        prefs.edit(commit = true) { putInt(KEY_INDEX, next) }
        return list[next]
    }

    /** Removes files that were deleted before their undo window closed. */
    fun pruneOrphans() {
        val used = photos().mapTo(HashSet()) { it.name }
        photoDir.listFiles()?.forEach { file ->
            if (file.isFile && file.name !in used) file.delete()
        }
    }

    private companion object {
        const val PREFS = "slideshow"
        const val KEY_PHOTOS = "photo_files"
        const val KEY_INDEX = "current_index"
    }
}
