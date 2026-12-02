package com.sahed.slideshow

import android.app.WallpaperManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.net.toUri
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import com.sahed.slideshow.databinding.ActivityMainBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar

class MainActivity : AppCompatActivity() {
    private lateinit var binding: ActivityMainBinding
    private lateinit var store: SlideshowStore
    private lateinit var adapter: PhotoAdapter
    private var importing = false
    private var lastActiveKnown = false

    private val pickPhotos = registerForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(PhotoLibrary.MAX_PHOTOS)
    ) { uris -> importUris(uris) }

    private val pickFolder = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) importUris(listOf(uri), expandFolder = true)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 35) enableEdgeToEdge()
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        if (Build.VERSION.SDK_INT >= 35) {
            // API 36 enforces edge-to-edge. Keep content clear of system bars and cutouts.
            ViewCompat.setOnApplyWindowInsetsListener(binding.root) { view, insets ->
                val safe = insets.getInsets(
                    WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
                )
                view.setPadding(safe.left, safe.top, safe.right, safe.bottom)
                insets
            }
            ViewCompat.requestApplyInsets(binding.root)
        }
        if (Build.VERSION.SDK_INT >= 27) {
            WindowCompat.getInsetsController(window, binding.root)
                .isAppearanceLightNavigationBars = false
        }

        store = SlideshowStore(this)
        store.pruneOrphans()

        adapter = PhotoAdapter(::removePhoto)
        val spanCount = (resources.configuration.screenWidthDp / 104).coerceIn(3, 6)
        binding.photoGrid.layoutManager = GridLayoutManager(this, spanCount)
        binding.photoGrid.adapter = adapter
        binding.photoGrid.itemAnimator = null

        binding.heroChooseButton.setOnClickListener { openPicker() }
        binding.addButton.setOnClickListener { openPicker() }
        binding.setWallpaperButton.setOnClickListener { applyWallpaper() }
        binding.folderButton.setOnClickListener { openFolderPicker() }
        binding.removeAllButton.setOnClickListener { removeAllPhotos() }
        binding.settingsLink.setOnClickListener { openMoreApps() }
        binding.toolbar.setOnMenuItemClickListener { item ->
            if (item.itemId == R.id.action_more_apps) {
                openMoreApps()
                true
            } else {
                false
            }
        }

        listOf(
            binding.heroChooseButton,
            binding.addButton,
            binding.setWallpaperButton,
            binding.folderButton,
            binding.removeAllButton
        ).forEach(DesignSystem::bouncyPress)

        val version = try {
            packageManager.getPackageInfo(packageName, 0).versionName.orEmpty()
        } catch (_: Exception) {
            ""
        }
        binding.versionLabel.text = getString(R.string.footer_version, version)
        binding.copyrightLabel.text =
            getString(R.string.footer_copyright, Calendar.getInstance().get(Calendar.YEAR))
        binding.authorLink.setOnClickListener { openWebsite("https://sahedalomsumit.com") }

        lastActiveKnown = isWallpaperActive()
        render()
        listOf(binding.homeHeader, binding.heroCard).forEachIndexed { index, view ->
            DesignSystem.entrance(view, index)
        }
    }

    override fun onResume() {
        super.onResume()
        val active = isWallpaperActive()
        if (active && !lastActiveKnown) toast(getString(R.string.wallpaper_set))
        lastActiveKnown = active
        render()
    }

    private fun render() {
        val photos = store.photos()
        val count = photos.size
        val active = isWallpaperActive()

        adapter.submit(photos)
        binding.photoCount.text = getString(R.string.photo_count, count, PhotoLibrary.MAX_PHOTOS)
        binding.emptyCard.isVisible = count == 0
        binding.photoGrid.isVisible = count > 0
        binding.addButton.isVisible = count in 1 until PhotoLibrary.MAX_PHOTOS && !importing
        binding.addButton.isEnabled = !importing
        binding.folderButton.isVisible = count == 0 && !importing
        binding.folderButton.isEnabled = !importing
        binding.removeAllButton.isVisible = count > 0 && !importing
        binding.removeAllButton.isEnabled = !importing
        binding.heroChooseButton.isVisible = count == 0
        binding.heroChooseButton.isEnabled = !importing

        binding.photosReady.isVisible = count > 0
        binding.photosReady.text = resources.getQuantityString(R.plurals.photos_ready, count, count)

        val hero = if (count == 0) {
            null
        } else {
            photos[store.currentIndex().coerceIn(0, photos.lastIndex)]
        }
        binding.heroImage.isVisible = hero != null
        binding.heroScrim.isVisible = hero != null
        binding.heroMark.isVisible = hero == null
        if (hero != null) {
            ImageLoader.load(hero, binding.heroImage, 1200)
        } else {
            ImageLoader.clear(binding.heroImage)
        }

        binding.livePill.isVisible = active
        binding.activeCard.isVisible = active
        binding.liveDetail.setText(
            if (count == 0) R.string.live_empty_detail else R.string.live_detail
        )
        binding.bottomBar.isVisible = count > 0 && !active && !importing
        binding.setWallpaperButton.isEnabled = count > 0 && !importing
        binding.loadingProgress.isVisible = importing
    }

    private fun openPicker() {
        if (importing) return
        if (store.photos().size >= PhotoLibrary.MAX_PHOTOS) {
            toast(getString(R.string.limit_notice))
            return
        }
        try {
            pickPhotos.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        } catch (_: ActivityNotFoundException) {
            toast(getString(R.string.no_gallery))
        }
    }

    private fun openFolderPicker() {
        if (importing) return
        if (store.photos().size >= PhotoLibrary.MAX_PHOTOS) {
            toast(getString(R.string.limit_notice))
            return
        }
        try {
            pickFolder.launch(null)
        } catch (_: ActivityNotFoundException) {
            toast(getString(R.string.no_folder_picker))
        }
    }

    /**
     * Shared import pipeline. With [expandFolder], [source] is a single SAF document
     * tree that is enumerated for images first.
     */
    private fun importUris(source: List<Uri>, expandFolder: Boolean = false) {
        if (importing || source.isEmpty()) return
        val remaining = PhotoLibrary.MAX_PHOTOS - store.photos().size
        if (remaining <= 0) {
            toast(getString(R.string.limit_notice))
            return
        }
        val accepted = source.take(remaining)
        importing = true
        render()
        lifecycleScope.launch {
            val uris = if (expandFolder) {
                withContext(Dispatchers.IO) {
                    PhotoLibrary.folderImages(contentResolver, accepted.first(), remaining)
                }
            } else {
                accepted
            }
            if (uris.isEmpty()) {
                importing = false
                render()
                toast(getString(R.string.folder_empty))
                return@launch
            }
            val imported = withContext(Dispatchers.IO) {
                PhotoLibrary.importPhotos(contentResolver, uris, store.photoDir)
            }
            importing = false
            if (imported.isNotEmpty()) store.append(imported)
            render()

            when {
                imported.isEmpty() -> toast(getString(R.string.import_failed))
                else -> {
                    val clipped = if (expandFolder) uris.size >= remaining else source.size > accepted.size
                    val message = buildString {
                        append(resources.getQuantityString(R.plurals.photos_added, imported.size, imported.size))
                        if (clipped) append(' ').append(getString(R.string.limit_notice))
                    }
                    if (isWallpaperActive()) {
                        snackbar(message)
                    } else {
                        snackbar(message, getString(R.string.set_wallpaper)) { applyWallpaper() }
                    }
                }
            }
        }
    }

    private fun removePhoto(position: Int) {
        val photos = store.photos().toMutableList()
        if (position !in photos.indices) return
        val removed = photos.removeAt(position)
        store.setPhotos(photos)
        render()

        val bar = snackbar(getString(R.string.removed_photo), getString(R.string.undo)) {
            val current = store.photos().toMutableList()
            if (current.size < PhotoLibrary.MAX_PHOTOS) {
                current.add(position.coerceIn(0, current.size), removed)
                store.setPhotos(current)
                render()
            }
        }
        bar.addCallback(object : Snackbar.Callback() {
            override fun onDismissed(transientBottomBar: Snackbar?, event: Int) {
                if (store.photos().none { it.name == removed.name }) removed.delete()
            }
        })
    }

    private fun removeAllPhotos() {
        if (importing) return
        val count = store.photos().size
        if (count == 0) return
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.remove_all_title)
            .setMessage(getString(R.string.remove_all_message, count))
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.remove_all) { _, _ -> clearAllPhotos() }
            .show()
    }

    private fun clearAllPhotos() {
        val removed = store.photos()
        if (removed.isEmpty()) return
        store.setPhotos(emptyList())
        render()

        val bar = snackbar(getString(R.string.all_photos_removed), getString(R.string.undo)) {
            if (store.photos().isEmpty()) {
                store.setPhotos(removed)
                render()
            }
        }
        bar.addCallback(object : Snackbar.Callback() {
            override fun onDismissed(transientBottomBar: Snackbar?, event: Int) {
                val inUse = store.photos().mapTo(HashSet()) { it.name }
                removed.forEach { if (it.name !in inUse) it.delete() }
            }
        })
    }

    private fun applyWallpaper() {
        if (importing) return
        if (store.photos().isEmpty()) {
            openPicker()
            return
        }
        store.resetPosition()
        val intent = Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER).apply {
            putExtra(
                WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT,
                ComponentName(this@MainActivity, SlideshowWallpaperService::class.java)
            )
        }
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            openWallpaperSettings()
        }
    }

    private fun openWallpaperSettings() {
        try {
            startActivity(Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER))
        } catch (_: ActivityNotFoundException) {
            try {
                startActivity(Intent(Intent.ACTION_SET_WALLPAPER))
            } catch (_: ActivityNotFoundException) {
                toast(getString(R.string.wallpaper_unavailable))
            }
        }
    }

    private fun isWallpaperActive(): Boolean {
        return try {
            val info = WallpaperManager.getInstance(this).wallpaperInfo
            info != null &&
                info.packageName == packageName &&
                info.serviceName == SlideshowWallpaperService::class.java.name
        } catch (_: Exception) {
            false
        }
    }

    private fun snackbar(
        text: CharSequence,
        action: CharSequence? = null,
        actionBlock: (() -> Unit)? = null
    ): Snackbar {
        val bar = Snackbar.make(binding.root, text, Snackbar.LENGTH_LONG)
        bar.setBackgroundTint(ContextCompat.getColor(this, R.color.surface_3))
        bar.setTextColor(ContextCompat.getColor(this, R.color.text_primary))
        if (action != null && actionBlock != null) {
            bar.setActionTextColor(ContextCompat.getColor(this, R.color.emerald))
            bar.setAction(action) { actionBlock() }
        }
        bar.show()
        return bar
    }

    private fun toast(text: String) {
        Toast.makeText(this, text, Toast.LENGTH_LONG).show()
    }

    private fun openMoreApps() {
        openWebsite(getString(R.string.more_apps_url))
    }

    private fun openWebsite(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
        } catch (_: ActivityNotFoundException) {
            toast(getString(R.string.no_browser))
        }
    }
}
