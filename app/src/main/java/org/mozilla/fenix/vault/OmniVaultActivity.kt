/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.vault

import android.app.Activity
import android.content.ClipData
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.text.format.DateUtils
import android.util.LruCache
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.VideoView
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import java.io.File
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import mozilla.components.support.utils.PrivateVaultStorage
import mozilla.components.ui.icons.R as iconsR
import org.mozilla.fenix.theme.FirefoxTheme

enum class VaultCategory(val label: String) {
    ALL("All"),
    IMAGES("Images"),
    VIDEOS("Videos"),
    DOCS("Documents"),
    OTHER("Other"),
}

data class VaultEntry(
    val file: File,
    val name: String,
    val sizeBytes: Long,
    val lastModified: Long,
    val mimeType: String,
) {
    val isImage: Boolean get() = mimeType.startsWith("image/")
    val isVideo: Boolean get() = mimeType.startsWith("video/")
    val isMedia: Boolean get() = isImage || isVideo
    val isPdf: Boolean get() = mimeType == "application/pdf"
    val isDoc: Boolean
        get() = isPdf || mimeType.startsWith("text/") ||
            mimeType.contains("document") || mimeType.contains("sheet") ||
            mimeType.contains("presentation") || mimeType == "application/json" ||
            mimeType == "application/xml"
    val isBrowserPreviewable: Boolean
        get() = isImage || isVideo || isPdf || mimeType.startsWith("text/") ||
            mimeType == "application/xhtml+xml" || mimeType.startsWith("audio/")

    val category: VaultCategory
        get() = when {
            isImage -> VaultCategory.IMAGES
            isVideo -> VaultCategory.VIDEOS
            isDoc -> VaultCategory.DOCS
            else -> VaultCategory.OTHER
        }
}

private object VaultBitmapHelper {
    fun decodeSampledOrientedImage(file: File, targetSize: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= targetSize &&
            bounds.outHeight / (sample * 2) >= targetSize
        ) {
            sample *= 2
        }
        val raw = BitmapFactory.decodeFile(
            file.absolutePath,
            BitmapFactory.Options().apply { inSampleSize = sample },
        ) ?: return null

        val orientation = runCatching {
            ExifInterface(file.absolutePath).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL,
            )
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
            }
            else -> return raw
        }
        return runCatching {
            val rotated = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)
            if (rotated !== raw) raw.recycle()
            rotated
        }.getOrDefault(raw)
    }
}

private object VaultThumbCache {
    private val cache = object : LruCache<String, Bitmap>(16 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    suspend fun load(entry: VaultEntry): ImageBitmap? {
        if (!entry.isImage && !entry.isVideo && !entry.isPdf) return null
        val key = "${entry.file.absolutePath}:${entry.lastModified}"
        cache.get(key)?.takeIf { !it.isRecycled }?.let { return it.asImageBitmap() }

        val bmp = withContext(Dispatchers.IO) {
            runCatching {
                when {
                    entry.isImage -> VaultBitmapHelper.decodeSampledOrientedImage(entry.file, 260)
                    entry.isVideo -> decodeVideoFrame(entry.file)
                    entry.isPdf -> decodePdfFirstPage(entry.file, 260)
                    else -> null
                }
            }.getOrNull()
        } ?: return null

        cache.put(key, bmp)
        return bmp.asImageBitmap()
    }

    fun invalidate(file: File) {
        val prefix = file.absolutePath + ":"
        cache.snapshot().keys.filter { it.startsWith(prefix) }.forEach { cache.remove(it) }
    }

    private fun decodeVideoFrame(file: File): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            retriever.getFrameAtTime(500_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: retriever.frameAtTime
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun decodePdfFirstPage(file: File, targetSize: Int): Bitmap? {
        val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        return pfd.use { descriptor ->
            PdfRenderer(descriptor).use { renderer ->
                if (renderer.pageCount <= 0) return null
                renderer.openPage(0).use { page ->
                    val ratio = page.width.toFloat() / page.height.coerceAtLeast(1)
                    val w = targetSize
                    val h = (targetSize / ratio).toInt().coerceAtLeast(1)
                    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    Canvas(bmp).drawColor(AndroidColor.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bmp
                }
            }
        }
    }
}

/**
 * Omni Browser-inspired Private Vault space and built-in Gallery for Kitsune Vault.
 */
class OmniVaultActivity : ComponentActivity() {

    private var refreshSignal by mutableIntStateOf(0)
    private var pendingImportedSourceUris by mutableStateOf<List<Uri>>(emptyList())
    private var statusMessage by mutableStateOf<String?>(null)
    private var offerDeleteOriginal by mutableStateOf(false)

    private val addDocumentsLauncher =
        registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            if (!uris.isNullOrEmpty()) {
                importPickedUris(uris)
            }
        }

    private val addMediaLauncher =
        registerForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { uris ->
            if (!uris.isNullOrEmpty()) {
                importPickedUris(uris)
            }
        }

    private val deleteOriginalLauncher =
        registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
            if (res.resultCode == Activity.RESULT_OK) {
                statusMessage = "Original removed from device Gallery"
            }
            pendingImportedSourceUris = emptyList()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val isPickerMode = intent?.action == packageName + PrivateVaultStorage.ACTION_PICK_VAULT_FILE_SUFFIX ||
            intent?.getBooleanExtra(EXTRA_PICKER_MODE, false) == true
        val allowMultiple = intent?.getBooleanExtra(Intent.EXTRA_ALLOW_MULTIPLE, false) == true
        val mimeFilter = intent?.getStringArrayExtra(PrivateVaultStorage.EXTRA_MIME_TYPES)

        setContent {
            FirefoxTheme {
                OmniVaultScreen(
                    isPickerMode = isPickerMode,
                    allowMultiple = allowMultiple,
                    mimeFilter = mimeFilter,
                    refreshTrigger = refreshSignal,
                    statusMessage = statusMessage,
                    offerDeleteOriginal = offerDeleteOriginal && pendingImportedSourceUris.isNotEmpty(),
                    onClearStatus = {
                        statusMessage = null
                        offerDeleteOriginal = false
                    },
                    onDeleteOriginalsRequested = { removeOriginalsAfterImport() },
                    onBack = {
                        setResult(Activity.RESULT_CANCELED)
                        finish()
                    },
                    onImportAnyFiles = { addDocumentsLauncher.launch(arrayOf("*/*")) },
                    onImportGalleryMedia = {
                        addMediaLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo),
                        )
                    },
                    onReturnPickedFiles = { selected -> returnPickedFiles(selected) },
                    onOpenInBrowserTab = { entry -> openInBrowserTab(entry) },
                    onOpenExternal = { entry -> openWithExternalApp(entry) },
                    onShareFile = { entry -> shareFile(entry) },
                    onSaveToGallery = { entries -> exportEntriesToGallery(entries) },
                    onRenameFile = { entry, newName -> renameEntry(entry, newName) },
                    onDeleteFiles = { entries -> deleteEntries(entries) },
                )
            }
        }
    }

    private fun importPickedUris(uris: List<Uri>) {
        val importedSources = mutableListOf<Uri>()
        var successCount = 0
        uris.forEach { uri ->
            PrivateVaultStorage.importUriToVault(this, uri).onSuccess {
                successCount++
                importedSources.add(uri)
            }
        }
        refreshSignal++
        if (successCount > 0) {
            pendingImportedSourceUris = importedSources
            offerDeleteOriginal = true
            statusMessage = "Added $successCount file(s) to Private Vault"
        } else {
            statusMessage = "Failed to import selected file(s)"
        }
    }

    private fun removeOriginalsAfterImport() {
        val sources = pendingImportedSourceUris
        if (sources.isEmpty()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val mediaUris = sources.filter { it.authority == MediaStore.AUTHORITY }
            if (mediaUris.isNotEmpty()) {
                runCatching {
                    val pi = MediaStore.createDeleteRequest(contentResolver, mediaUris)
                    deleteOriginalLauncher.launch(IntentSenderRequest.Builder(pi.intentSender).build())
                    return
                }
            }
        }
        var deleted = 0
        sources.forEach { uri ->
            runCatching {
                if (DocumentsContract.isDocumentUri(this, uri) &&
                    DocumentsContract.deleteDocument(contentResolver, uri)
                ) {
                    deleted++
                }
            }
        }
        pendingImportedSourceUris = emptyList()
        offerDeleteOriginal = false
        statusMessage = if (deleted > 0) {
            "Removed $deleted original file(s) from public storage"
        } else {
            "Originals could not be deleted automatically on this provider"
        }
    }

    private fun returnPickedFiles(selected: List<VaultEntry>) {
        if (selected.isEmpty()) return
        val uris = selected.map { PrivateVaultStorage.getFileProviderUri(this, it.file) }
        val resultIntent = Intent().apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (uris.size == 1) {
                data = uris.first()
            } else {
                val clip = ClipData.newUri(contentResolver, "VaultFiles", uris.first())
                for (i in 1 until uris.size) {
                    clip.addItem(ClipData.Item(uris[i]))
                }
                clipData = clip
            }
        }
        setResult(Activity.RESULT_OK, resultIntent)
        finish()
    }

    private fun openInBrowserTab(entry: VaultEntry) {
        val internalUri = Uri.fromFile(entry.file).toString()
        val resultIntent = Intent().apply {
            putExtra(RESULT_OPEN_IN_TAB_URI, internalUri)
        }
        setResult(Activity.RESULT_OK, resultIntent)
        finish()
    }

    private fun openWithExternalApp(entry: VaultEntry) {
        val uri = PrivateVaultStorage.getFileProviderUri(this, entry.file)
        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, entry.mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching {
            startActivity(Intent.createChooser(viewIntent, entry.name))
        }.onFailure {
            statusMessage = "No installed app can open ${entry.mimeType}"
        }
    }

    private fun shareFile(entry: VaultEntry) {
        val uri = PrivateVaultStorage.getFileProviderUri(this, entry.file)
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = entry.mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(shareIntent, entry.name))
    }

    private fun exportEntriesToGallery(entries: List<VaultEntry>) {
        var exported = 0
        var hasGalleryMedia = false
        entries.forEach { entry ->
            PrivateVaultStorage.exportToGalleryOrDownloads(this, entry.file).onSuccess {
                exported++
                if (entry.isImage || entry.isVideo) hasGalleryMedia = true
            }
        }
        statusMessage = when {
            exported == 0 -> "Failed to export file(s)"
            hasGalleryMedia -> "Saved $exported item(s) to Gallery"
            else -> "Saved $exported file(s) to public Downloads"
        }
    }

    private fun renameEntry(entry: VaultEntry, newName: String) {
        PrivateVaultStorage.renameVaultFile(this, entry.file, newName)
            .onSuccess {
                VaultThumbCache.invalidate(entry.file)
                refreshSignal++
                statusMessage = "Renamed to ${it.name}"
            }
            .onFailure {
                statusMessage = it.message ?: "Rename failed"
            }
    }

    private fun deleteEntries(entries: List<VaultEntry>) {
        var count = 0
        entries.forEach { entry ->
            if (PrivateVaultStorage.deleteVaultFile(this, entry.file)) {
                VaultThumbCache.invalidate(entry.file)
                count++
            }
        }
        refreshSignal++
        if (count > 0) {
            statusMessage = "Deleted $count item(s) from Private Vault"
        }
    }

    companion object {
        const val EXTRA_PICKER_MODE = "extra_picker_mode"
        const val RESULT_OPEN_IN_TAB_URI = "result_open_in_tab_uri"
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
private fun OmniVaultScreen(
    isPickerMode: Boolean,
    allowMultiple: Boolean,
    mimeFilter: Array<String>?,
    refreshTrigger: Int,
    statusMessage: String?,
    offerDeleteOriginal: Boolean,
    onClearStatus: () -> Unit,
    onDeleteOriginalsRequested: () -> Unit,
    onBack: () -> Unit,
    onImportAnyFiles: () -> Unit,
    onImportGalleryMedia: () -> Unit,
    onReturnPickedFiles: (List<VaultEntry>) -> Unit,
    onOpenInBrowserTab: (VaultEntry) -> Unit,
    onOpenExternal: (VaultEntry) -> Unit,
    onShareFile: (VaultEntry) -> Unit,
    onSaveToGallery: (List<VaultEntry>) -> Unit,
    onRenameFile: (VaultEntry, String) -> Unit,
    onDeleteFiles: (List<VaultEntry>) -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    var showAllInPicker by remember { mutableStateOf(false) }
    var isGridView by remember { mutableStateOf(true) }
    var searchVisible by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf(VaultCategory.ALL) }
    var selectedPaths by remember { mutableStateOf(setOf<String>()) }
    var showImportDialog by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<VaultEntry?>(null) }
    var deleteConfirmTargets by remember { mutableStateOf<List<VaultEntry>?>(null) }
    var activeViewerPath by remember { mutableStateOf<String?>(null) }

    val allEntries = remember(refreshTrigger, showAllInPicker, isPickerMode) {
        val filter = if (isPickerMode && !showAllInPicker) mimeFilter else null
        PrivateVaultStorage.listVaultFiles(context, filter).map { f ->
            VaultEntry(
                file = f,
                name = f.name,
                sizeBytes = f.length(),
                lastModified = f.lastModified(),
                mimeType = PrivateVaultStorage.guessMimeType(f),
            )
        }
    }

    val totalBytes = remember(allEntries) { allEntries.sumOf { it.sizeBytes } }

    val filteredEntries = remember(allEntries, selectedCategory, searchQuery) {
        allEntries.filter { entry ->
            (selectedCategory == VaultCategory.ALL || entry.category == selectedCategory) &&
                (searchQuery.isBlank() || entry.name.contains(searchQuery, ignoreCase = true))
        }
    }

    val mediaEntries = remember(filteredEntries) {
        filteredEntries.filter { it.isMedia }
    }

    val inSelectionMode = selectedPaths.isNotEmpty() || (isPickerMode && allowMultiple)

    LaunchedEffect(statusMessage, offerDeleteOriginal) {
        val msg = statusMessage ?: return@LaunchedEffect
        val result = snackbarHostState.showSnackbar(
            message = msg,
            actionLabel = if (offerDeleteOriginal) "Remove Original" else null,
            duration = SnackbarDuration.Long,
        )
        if (result == SnackbarResult.ActionPerformed && offerDeleteOriginal) {
            onDeleteOriginalsRequested()
        }
        onClearStatus()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = {
                        if (selectedPaths.isNotEmpty() && !isPickerMode) {
                            selectedPaths = emptySet()
                        } else {
                            onBack()
                        }
                    }) {
                        Icon(
                            painter = painterResource(iconsR.drawable.mozac_ic_back_24),
                            contentDescription = "Back",
                        )
                    }
                },
                title = {
                    if (searchVisible) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text("Search vault...") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else {
                        Text(
                            text = when {
                                selectedPaths.isNotEmpty() -> "${selectedPaths.size} selected"
                                isPickerMode -> "Select from Private Vault"
                                else -> "Private Vault"
                            },
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                },
                actions = {
                    if (selectedPaths.isNotEmpty() && !isPickerMode) {
                        val selectedEntries = allEntries.filter { it.file.absolutePath in selectedPaths }
                        IconButton(onClick = {
                            onSaveToGallery(selectedEntries)
                            selectedPaths = emptySet()
                        }) {
                            Icon(
                                painter = painterResource(iconsR.drawable.mozac_ic_download_24),
                                contentDescription = "Save to Gallery",
                            )
                        }
                        IconButton(onClick = { deleteConfirmTargets = selectedEntries }) {
                            Icon(
                                painter = painterResource(iconsR.drawable.mozac_ic_delete_24),
                                contentDescription = "Delete",
                            )
                        }
                    } else {
                        IconButton(onClick = {
                            searchVisible = !searchVisible
                            if (!searchVisible) searchQuery = ""
                        }) {
                            Icon(
                                painter = painterResource(iconsR.drawable.mozac_ic_search_24),
                                contentDescription = "Search",
                            )
                        }
                        IconButton(onClick = { isGridView = !isGridView }) {
                            Icon(
                                painter = painterResource(
                                    if (isGridView) iconsR.drawable.mozac_ic_reading_list_24
                                    else iconsR.drawable.mozac_ic_more_grid_24
                                ),
                                contentDescription = "Toggle Grid/List",
                            )
                        }
                    }
                },
            )
        },
        floatingActionButton = {
            if (!isPickerMode && selectedPaths.isEmpty() && activeViewerPath == null) {
                FloatingActionButton(onClick = { showImportDialog = true }) {
                    Icon(
                        painter = painterResource(iconsR.drawable.mozac_ic_plus_24),
                        contentDescription = "Add Files",
                    )
                }
            }
        },
        bottomBar = {
            if (isPickerMode) {
                Surface(tonalElevation = 3.dp) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (!mimeFilter.isNullOrEmpty()) {
                            OutlinedButton(onClick = { showAllInPicker = !showAllInPicker }) {
                                Text(if (showAllInPicker) "Filtered" else "Show All")
                            }
                        }
                        OutlinedButton(onClick = { showImportDialog = true }) {
                            Text("+ Add")
                        }
                        if (allowMultiple) {
                            val selectedEntries = allEntries.filter { it.file.absolutePath in selectedPaths }
                            Button(
                                onClick = { onReturnPickedFiles(selectedEntries) },
                                enabled = selectedEntries.isNotEmpty(),
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(
                                    if (selectedEntries.isEmpty()) "Attach Selected"
                                    else "Attach (${selectedEntries.size})"
                                )
                            }
                        }
                    }
                }
            }
        },
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                ),
                shape = RoundedCornerShape(16.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        painter = painterResource(iconsR.drawable.mozac_ic_shield_checkmark_24),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(28.dp),
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Isolated Vault • In-App Gallery",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                        Text(
                            text = "${allEntries.size} files • ${PrivateVaultStorage.formatSize(totalBytes)} • Hidden from Android Gallery",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f),
                        )
                    }
                    if (!isPickerMode) {
                        OutlinedButton(
                            onClick = { showImportDialog = true },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Text("+ Add Files")
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                VaultCategory.entries.forEach { category ->
                    FilterChip(
                        selected = selectedCategory == category,
                        onClick = { selectedCategory = category },
                        label = { Text(category.label) },
                    )
                }
            }

            if (filteredEntries.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            painter = painterResource(iconsR.drawable.mozac_ic_lock_24),
                            contentDescription = null,
                            modifier = Modifier.size(48.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "Private Vault is empty",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Downloads from Kitsune Vault save here automatically, or tap + Add Files to copy/move photos, videos, or files from your phone.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else if (isGridView) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    contentPadding = PaddingValues(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(filteredEntries, key = { it.file.absolutePath }) { entry ->
                        val isSelected = entry.file.absolutePath in selectedPaths
                        VaultGridCard(
                            entry = entry,
                            isSelected = isSelected,
                            showCheckbox = inSelectionMode,
                            isPickerMode = isPickerMode,
                            onClick = {
                                when {
                                    isPickerMode -> {
                                        if (allowMultiple) {
                                            selectedPaths = togglePath(selectedPaths, entry)
                                        } else {
                                            onReturnPickedFiles(listOf(entry))
                                        }
                                    }
                                    selectedPaths.isNotEmpty() -> {
                                        selectedPaths = togglePath(selectedPaths, entry)
                                    }
                                    entry.isMedia -> {
                                        activeViewerPath = entry.file.absolutePath
                                    }
                                    entry.isBrowserPreviewable -> {
                                        onOpenInBrowserTab(entry)
                                    }
                                    else -> {
                                        onOpenExternal(entry)
                                    }
                                }
                            },
                            onLongClick = { selectedPaths = togglePath(selectedPaths, entry) },
                            onOpenGallery = { activeViewerPath = entry.file.absolutePath },
                            onOpenInTab = { onOpenInBrowserTab(entry) },
                            onOpenExternal = { onOpenExternal(entry) },
                            onSaveToGallery = { onSaveToGallery(listOf(entry)) },
                            onShare = { onShareFile(entry) },
                            onRename = { renameTarget = entry },
                            onDelete = { deleteConfirmTargets = listOf(entry) },
                        )
                    }
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(filteredEntries, key = { it.file.absolutePath }) { entry ->
                        val isSelected = entry.file.absolutePath in selectedPaths
                        VaultListRow(
                            entry = entry,
                            isSelected = isSelected,
                            showCheckbox = inSelectionMode,
                            isPickerMode = isPickerMode,
                            onClick = {
                                when {
                                    isPickerMode -> {
                                        if (allowMultiple) {
                                            selectedPaths = togglePath(selectedPaths, entry)
                                        } else {
                                            onReturnPickedFiles(listOf(entry))
                                        }
                                    }
                                    selectedPaths.isNotEmpty() -> {
                                        selectedPaths = togglePath(selectedPaths, entry)
                                    }
                                    entry.isMedia -> {
                                        activeViewerPath = entry.file.absolutePath
                                    }
                                    entry.isBrowserPreviewable -> {
                                        onOpenInBrowserTab(entry)
                                    }
                                    else -> {
                                        onOpenExternal(entry)
                                    }
                                }
                            },
                            onLongClick = { selectedPaths = togglePath(selectedPaths, entry) },
                            onOpenGallery = { activeViewerPath = entry.file.absolutePath },
                            onOpenInTab = { onOpenInBrowserTab(entry) },
                            onOpenExternal = { onOpenExternal(entry) },
                            onSaveToGallery = { onSaveToGallery(listOf(entry)) },
                            onShare = { onShareFile(entry) },
                            onRename = { renameTarget = entry },
                            onDelete = { deleteConfirmTargets = listOf(entry) },
                        )
                    }
                }
            }
        }
    }

    // Full-screen Built-in Gallery Viewer for Images and Videos
    activeViewerPath?.let { viewerPath ->
        if (mediaEntries.isEmpty()) {
            activeViewerPath = null
        } else {
            VaultMediaViewer(
                mediaEntries = mediaEntries,
                initialPath = viewerPath,
                onClose = { activeViewerPath = null },
                onActivePathChanged = { newPath -> activeViewerPath = newPath },
                onSaveToGallery = { entry -> onSaveToGallery(listOf(entry)) },
                onOpenInTab = { entry ->
                    activeViewerPath = null
                    onOpenInBrowserTab(entry)
                },
                onOpenExternal = { entry -> onOpenExternal(entry) },
                onShare = { entry -> onShareFile(entry) },
                onRename = { entry -> renameTarget = entry },
                onDelete = { entry -> deleteConfirmTargets = listOf(entry) },
            )
        }
    }

    if (showImportDialog) {
        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            title = { Text("Add Files to Private Vault") },
            text = {
                Text("Imported files are copied into Kitsune Vault's private storage and hidden from your Android Gallery.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showImportDialog = false
                        onImportGalleryMedia()
                    },
                ) {
                    Text("Photos & Videos")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showImportDialog = false
                        onImportAnyFiles()
                    },
                ) {
                    Text("All Files / Docs")
                }
            },
        )
    }

    renameTarget?.let { target ->
        var text by remember(target) { mutableStateOf(target.name) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Rename Vault File") },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val next = text
                        renameTarget = null
                        onRenameFile(target, next)
                    },
                ) {
                    Text("Rename")
                }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) {
                    Text("Cancel")
                }
            },
        )
    }

    deleteConfirmTargets?.let { targets ->
        AlertDialog(
            onDismissRequest = { deleteConfirmTargets = null },
            title = { Text("Delete from Private Vault?") },
            text = {
                Text("Permanently remove ${targets.size} file(s) from internal vault storage?")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val deletedSet = targets.map { it.file.absolutePath }.toSet()
                        val remainingMedia = mediaEntries.filterNot { it.file.absolutePath in deletedSet }
                        deleteConfirmTargets = null
                        selectedPaths = emptySet()
                        val currentViewerPath = activeViewerPath
                        if (currentViewerPath != null && currentViewerPath in deletedSet) {
                            activeViewerPath = remainingMedia.firstOrNull()?.file?.absolutePath
                        }
                        onDeleteFiles(targets)
                    },
                ) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteConfirmTargets = null }) {
                    Text("Cancel")
                }
            },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun VaultMediaViewer(
    mediaEntries: List<VaultEntry>,
    initialPath: String,
    onClose: () -> Unit,
    onActivePathChanged: (String) -> Unit,
    onSaveToGallery: (VaultEntry) -> Unit,
    onOpenInTab: (VaultEntry) -> Unit,
    onOpenExternal: (VaultEntry) -> Unit,
    onShare: (VaultEntry) -> Unit,
    onRename: (VaultEntry) -> Unit,
    onDelete: (VaultEntry) -> Unit,
) {
    val startIndex = remember(initialPath, mediaEntries) {
        mediaEntries.indexOfFirst { it.file.absolutePath == initialPath }.coerceAtLeast(0)
    }
    val pagerState = rememberPagerState(initialPage = startIndex) { mediaEntries.size }
    var showChrome by remember { mutableStateOf(true) }
    var isCurrentPageZoomed by remember { mutableStateOf(false) }
    var menuExpanded by remember { mutableStateOf(false) }

    BackHandler {
        onClose()
    }

    LaunchedEffect(pagerState.currentPage, mediaEntries) {
        isCurrentPageZoomed = false
        mediaEntries.getOrNull(pagerState.currentPage)?.let {
            onActivePathChanged(it.file.absolutePath)
        }
    }

    val currentEntry = mediaEntries.getOrNull(pagerState.currentPage) ?: return

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        HorizontalPager(
            state = pagerState,
            userScrollEnabled = !isCurrentPageZoomed,
            key = { index -> mediaEntries[index].file.absolutePath },
            modifier = Modifier.fillMaxSize(),
        ) { page ->
            val entry = mediaEntries[page]
            val isActive = page == pagerState.currentPage
            if (entry.isVideo) {
                VaultVideoPlayerPage(
                    entry = entry,
                    isActivePage = isActive,
                    showControls = showChrome,
                    onToggleChrome = { showChrome = !showChrome },
                )
            } else {
                VaultZoomableImagePage(
                    entry = entry,
                    isActivePage = isActive,
                    onToggleChrome = { showChrome = !showChrome },
                    onZoomChanged = { zoomed ->
                        if (isActive) {
                            isCurrentPageZoomed = zoomed
                        }
                    },
                )
            }
        }

        // Top Overlay Toolbar
        AnimatedVisibility(
            visible = showChrome,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Black.copy(alpha = 0.78f), Color.Transparent),
                        ),
                    )
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onClose) {
                    Icon(
                        painter = painterResource(iconsR.drawable.mozac_ic_back_24),
                        contentDescription = "Close Gallery",
                        tint = Color.White,
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = currentEntry.name,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "${pagerState.currentPage + 1} / ${mediaEntries.size} • ${PrivateVaultStorage.formatSize(currentEntry.sizeBytes)}",
                        color = Color.White.copy(alpha = 0.75f),
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
                IconButton(onClick = { onSaveToGallery(currentEntry) }) {
                    Icon(
                        painter = painterResource(iconsR.drawable.mozac_ic_download_24),
                        contentDescription = "Save to Gallery",
                        tint = Color.White,
                    )
                }
                IconButton(onClick = { onShare(currentEntry) }) {
                    Icon(
                        painter = painterResource(iconsR.drawable.mozac_ic_share_android_24),
                        contentDescription = "Share",
                        tint = Color.White,
                    )
                }
                Box {
                    IconButton(onClick = { menuExpanded = true }) {
                        Icon(
                            painter = painterResource(iconsR.drawable.mozac_ic_more_vertical_round_24),
                            contentDescription = "More options",
                            tint = Color.White,
                        )
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                    ) {
                        DropdownMenuItem(
                            text = { Text("Open in Browser Tab") },
                            onClick = {
                                menuExpanded = false
                                onOpenInTab(currentEntry)
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Open with External App") },
                            onClick = {
                                menuExpanded = false
                                onOpenExternal(currentEntry)
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Rename") },
                            onClick = {
                                menuExpanded = false
                                onRename(currentEntry)
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                            onClick = {
                                menuExpanded = false
                                onDelete(currentEntry)
                            },
                        )
                    }
                }
            }
        }

        // Subtle Bottom Quick Bar for Images (videos show their own scrubber bar)
        AnimatedVisibility(
            visible = showChrome && !currentEntry.isVideo,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f)),
                        ),
                    )
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { onSaveToGallery(currentEntry) }) {
                    Icon(
                        painter = painterResource(iconsR.drawable.mozac_ic_download_24),
                        contentDescription = "Save to Gallery",
                        tint = Color.White,
                    )
                }
                IconButton(onClick = { onShare(currentEntry) }) {
                    Icon(
                        painter = painterResource(iconsR.drawable.mozac_ic_share_android_24),
                        contentDescription = "Share",
                        tint = Color.White,
                    )
                }
                IconButton(onClick = { onRename(currentEntry) }) {
                    Icon(
                        painter = painterResource(iconsR.drawable.mozac_ic_edit_24),
                        contentDescription = "Rename",
                        tint = Color.White,
                    )
                }
                IconButton(onClick = { onDelete(currentEntry) }) {
                    Icon(
                        painter = painterResource(iconsR.drawable.mozac_ic_delete_24),
                        contentDescription = "Delete",
                        tint = Color(0xFFF87171),
                    )
                }
            }
        }
    }
}

@Composable
private fun VaultZoomableImagePage(
    entry: VaultEntry,
    isActivePage: Boolean,
    onToggleChrome: () -> Unit,
    onZoomChanged: (Boolean) -> Unit,
) {
    val imageBitmap by produceState<ImageBitmap?>(
        initialValue = null,
        entry.file.absolutePath,
        entry.lastModified,
    ) {
        value = withContext(Dispatchers.IO) {
            VaultBitmapHelper.decodeSampledOrientedImage(entry.file, 2048)?.asImageBitmap()
        }
    }

    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }

    LaunchedEffect(isActivePage) {
        if (!isActivePage) {
            scale = 1f
            offset = Offset.Zero
        }
    }

    LaunchedEffect(scale) {
        onZoomChanged(scale > 1.05f)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { containerSize = it }
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { onToggleChrome() },
                    onDoubleTap = {
                        if (scale > 1.05f) {
                            scale = 1f
                            offset = Offset.Zero
                        } else {
                            scale = 2.5f
                        }
                    },
                )
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        val pointerCount = event.changes.count { it.pressed }
                        val zoomChange = event.calculateZoom()
                        val panChange = event.calculatePan()

                        if (pointerCount > 1 || scale > 1.02f) {
                            val newScale = (scale * zoomChange).coerceIn(1f, 5f)
                            scale = newScale
                            if (newScale <= 1.02f) {
                                offset = Offset.Zero
                            } else {
                                val maxX = (containerSize.width * (newScale - 1f)) / 2f
                                val maxY = (containerSize.height * (newScale - 1f)) / 2f
                                val candidate = offset + panChange
                                offset = Offset(
                                    x = candidate.x.coerceIn(-maxX, maxX),
                                    y = candidate.y.coerceIn(-maxY, maxY),
                                )
                            }
                            event.changes.forEach { it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        if (imageBitmap != null) {
            Image(
                bitmap = imageBitmap!!,
                contentDescription = entry.name,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer(
                        scaleX = scale,
                        scaleY = scale,
                        translationX = offset.x,
                        translationY = offset.y,
                    ),
            )
        } else {
            CircularProgressIndicator(color = Color.White)
        }
    }
}

@Composable
private fun VaultVideoPlayerPage(
    entry: VaultEntry,
    isActivePage: Boolean,
    showControls: Boolean,
    onToggleChrome: () -> Unit,
) {
    var videoViewRef by remember { mutableStateOf<VideoView?>(null) }
    var isPrepared by remember { mutableStateOf(false) }
    var isPlaying by remember { mutableStateOf(false) }
    var currentPosMs by remember { mutableIntStateOf(0) }
    var durationMs by remember { mutableIntStateOf(0) }
    var isScrubbing by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(isActivePage, isPrepared) {
        val vv = videoViewRef ?: return@LaunchedEffect
        if (!isPrepared) return@LaunchedEffect
        if (isActivePage) {
            runCatching {
                vv.start()
                isPlaying = true
            }
        } else {
            runCatching {
                if (vv.isPlaying) {
                    vv.pause()
                }
                isPlaying = false
            }
        }
    }

    LaunchedEffect(isActivePage, isPlaying, isPrepared) {
        while (isActivePage && isPrepared) {
            val vv = videoViewRef
            if (vv != null && !isScrubbing) {
                currentPosMs = vv.currentPosition.coerceAtLeast(0)
                if (durationMs <= 0) {
                    durationMs = vv.duration.coerceAtLeast(0)
                }
                isPlaying = runCatching { vv.isPlaying }.getOrDefault(false)
            }
            delay(250L)
        }
    }

    DisposableEffect(entry.file.absolutePath) {
        onDispose {
            runCatching { videoViewRef?.stopPlayback() }
            videoViewRef = null
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(onTap = { onToggleChrome() })
            },
        contentAlignment = Alignment.Center,
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                val container = FrameLayout(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
                }
                val vv = VideoView(ctx).apply {
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        Gravity.CENTER,
                    )
                    setOnPreparedListener { mp ->
                        durationMs = mp.duration.coerceAtLeast(0)
                        isPrepared = true
                        if (isActivePage) {
                            start()
                            isPlaying = true
                        } else {
                            seekTo(1)
                            isPlaying = false
                        }
                    }
                    setOnCompletionListener {
                        isPlaying = false
                        currentPosMs = durationMs
                    }
                    setOnErrorListener { _, _, _ ->
                        errorText = "Unable to play this video format inside the built-in player."
                        true
                    }
                    setVideoPath(entry.file.absolutePath)
                }
                videoViewRef = vv
                container.addView(vv)
                container
            },
        )

        if (!isPrepared && errorText == null) {
            CircularProgressIndicator(color = Color.White)
        }

        errorText?.let { err ->
            Surface(
                color = Color.Black.copy(alpha = 0.8f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.padding(24.dp),
            ) {
                Text(
                    text = err,
                    color = Color.White,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(16.dp),
                )
            }
        }

        AnimatedVisibility(
            visible = showControls && isPrepared && errorText == null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                // Center Transport Controls
                Row(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalArrangement = Arrangement.spacedBy(24.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        color = Color.Black.copy(alpha = 0.6f),
                        shape = CircleShape,
                    ) {
                        IconButton(
                            onClick = {
                                val vv = videoViewRef ?: return@IconButton
                                val next = (vv.currentPosition - 10_000).coerceAtLeast(0)
                                vv.seekTo(next)
                                currentPosMs = next
                            },
                            modifier = Modifier.size(48.dp),
                        ) {
                            Icon(
                                painter = painterResource(iconsR.drawable.mozac_ic_playback_rewind_24),
                                contentDescription = "Rewind 10s",
                                tint = Color.White,
                            )
                        }
                    }

                    Surface(
                        color = Color.Black.copy(alpha = 0.72f),
                        shape = CircleShape,
                    ) {
                        IconButton(
                            onClick = {
                                val vv = videoViewRef ?: return@IconButton
                                if (vv.isPlaying) {
                                    vv.pause()
                                    isPlaying = false
                                } else {
                                    vv.start()
                                    isPlaying = true
                                }
                            },
                            modifier = Modifier.size(64.dp),
                        ) {
                            Icon(
                                painter = painterResource(
                                    if (isPlaying) iconsR.drawable.mozac_ic_pause_fill_24
                                    else iconsR.drawable.mozac_ic_play_fill_24,
                                ),
                                contentDescription = if (isPlaying) "Pause" else "Play",
                                tint = Color.White,
                                modifier = Modifier.size(32.dp),
                            )
                        }
                    }

                    Surface(
                        color = Color.Black.copy(alpha = 0.6f),
                        shape = CircleShape,
                    ) {
                        IconButton(
                            onClick = {
                                val vv = videoViewRef ?: return@IconButton
                                val next = (vv.currentPosition + 10_000).coerceAtMost(durationMs)
                                vv.seekTo(next)
                                currentPosMs = next
                            },
                            modifier = Modifier.size(48.dp),
                        ) {
                            Icon(
                                painter = painterResource(iconsR.drawable.mozac_ic_playback_forward_24),
                                contentDescription = "Forward 10s",
                                tint = Color.White,
                            )
                        }
                    }
                }

                // Bottom Seekbar
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.82f)),
                            ),
                        )
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                ) {
                    val safeMax = durationMs.coerceAtLeast(1).toFloat()
                    Slider(
                        value = currentPosMs.coerceIn(0, safeMax.toInt()).toFloat(),
                        onValueChange = { pos ->
                            isScrubbing = true
                            currentPosMs = pos.toInt()
                        },
                        onValueChangeFinished = {
                            videoViewRef?.seekTo(currentPosMs)
                            isScrubbing = false
                        },
                        valueRange = 0f..safeMax,
                        colors = SliderDefaults.colors(
                            thumbColor = Color(0xFF38BDF8),
                            activeTrackColor = Color(0xFF38BDF8),
                            inactiveTrackColor = Color.White.copy(alpha = 0.3f),
                        ),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = formatDurationMs(currentPosMs),
                            color = Color.White,
                            style = MaterialTheme.typography.labelSmall,
                        )
                        Text(
                            text = formatDurationMs(durationMs),
                            color = Color.White.copy(alpha = 0.8f),
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                }
            }
        }
    }
}

private fun formatDurationMs(ms: Int): String {
    val totalSec = (ms / 1000).coerceAtLeast(0)
    val hrs = totalSec / 3600
    val mins = (totalSec % 3600) / 60
    val secs = totalSec % 60
    return if (hrs > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hrs, mins, secs)
    } else {
        String.format(Locale.US, "%02d:%02d", mins, secs)
    }
}

private fun togglePath(current: Set<String>, entry: VaultEntry): Set<String> {
    val path = entry.file.absolutePath
    return if (path in current) current - path else current + path
}

@Composable
private fun VaultThumbnail(
    entry: VaultEntry,
    modifier: Modifier = Modifier,
) {
    val thumb by produceState<ImageBitmap?>(initialValue = null, entry.file.absolutePath, entry.lastModified) {
        value = VaultThumbCache.load(entry)
    }

    Box(
        modifier = modifier.background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        if (thumb != null) {
            Image(
                bitmap = thumb!!,
                contentDescription = entry.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            if (entry.isVideo) {
                Surface(
                    color = Color.Black.copy(alpha = 0.62f),
                    shape = CircleShape,
                ) {
                    Icon(
                        painter = painterResource(iconsR.drawable.mozac_ic_play_fill_24),
                        contentDescription = "Play video",
                        tint = Color.White,
                        modifier = Modifier
                            .padding(8.dp)
                            .size(20.dp),
                    )
                }
            }
        } else {
            val iconRes = when {
                entry.isImage -> iconsR.drawable.mozac_ic_image_24
                entry.isVideo -> iconsR.drawable.mozac_ic_play_fill_24
                entry.isDoc -> iconsR.drawable.mozac_ic_reading_list_24
                else -> iconsR.drawable.mozac_ic_folder_24
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    painter = painterResource(iconRes),
                    contentDescription = null,
                    modifier = Modifier.size(32.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val ext = entry.file.extension.uppercase()
                if (ext.isNotEmpty()) {
                    Text(
                        text = ext.take(6),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun VaultGridCard(
    entry: VaultEntry,
    isSelected: Boolean,
    showCheckbox: Boolean,
    isPickerMode: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onOpenGallery: () -> Unit,
    onOpenInTab: () -> Unit,
    onOpenExternal: () -> Unit,
    onSaveToGallery: () -> Unit,
    onShare: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            },
        ),
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1.25f),
            ) {
                VaultThumbnail(entry = entry, modifier = Modifier.fillMaxSize())
                if (showCheckbox) {
                    Checkbox(
                        checked = isSelected,
                        onCheckedChange = { onLongClick() },
                        modifier = Modifier.align(Alignment.TopStart),
                    )
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = entry.name,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        text = PrivateVaultStorage.formatSize(entry.sizeBytes),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (!isPickerMode) {
                    Box {
                        IconButton(
                            onClick = { menuExpanded = true },
                            modifier = Modifier.size(32.dp),
                        ) {
                            Icon(
                                painter = painterResource(iconsR.drawable.mozac_ic_more_vertical_round_24),
                                contentDescription = "Options",
                            )
                        }
                        VaultItemDropdown(
                            expanded = menuExpanded,
                            entry = entry,
                            onDismiss = { menuExpanded = false },
                            onOpenGallery = onOpenGallery,
                            onOpenInTab = onOpenInTab,
                            onOpenExternal = onOpenExternal,
                            onSaveToGallery = onSaveToGallery,
                            onShare = onShare,
                            onRename = onRename,
                            onDelete = onDelete,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun VaultListRow(
    entry: VaultEntry,
    isSelected: Boolean,
    showCheckbox: Boolean,
    isPickerMode: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onOpenGallery: () -> Unit,
    onOpenInTab: () -> Unit,
    onOpenExternal: () -> Unit,
    onSaveToGallery: () -> Unit,
    onShare: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            },
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showCheckbox) {
                Checkbox(
                    checked = isSelected,
                    onCheckedChange = { onLongClick() },
                )
            }
            VaultThumbnail(
                entry = entry,
                modifier = Modifier
                    .size(52.dp)
                    .clip(RoundedCornerShape(8.dp)),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = entry.name,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                )
                val dateLabel = DateUtils.getRelativeTimeSpanString(
                    entry.lastModified,
                    System.currentTimeMillis(),
                    DateUtils.MINUTE_IN_MILLIS,
                )
                Text(
                    text = "${PrivateVaultStorage.formatSize(entry.sizeBytes)} • $dateLabel",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (!isPickerMode) {
                Box {
                    IconButton(onClick = { menuExpanded = true }) {
                        Icon(
                            painter = painterResource(iconsR.drawable.mozac_ic_more_vertical_round_24),
                            contentDescription = "Options",
                        )
                    }
                    VaultItemDropdown(
                        expanded = menuExpanded,
                        entry = entry,
                        onDismiss = { menuExpanded = false },
                        onOpenGallery = onOpenGallery,
                        onOpenInTab = onOpenInTab,
                        onOpenExternal = onOpenExternal,
                        onSaveToGallery = onSaveToGallery,
                        onShare = onShare,
                        onRename = onRename,
                        onDelete = onDelete,
                    )
                }
            }
        }
    }
}

@Composable
private fun VaultItemDropdown(
    expanded: Boolean,
    entry: VaultEntry,
    onDismiss: () -> Unit,
    onOpenGallery: () -> Unit,
    onOpenInTab: () -> Unit,
    onOpenExternal: () -> Unit,
    onSaveToGallery: () -> Unit,
    onShare: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
    ) {
        if (entry.isMedia) {
            DropdownMenuItem(
                text = { Text("Open in In-App Gallery") },
                onClick = {
                    onDismiss()
                    onOpenGallery()
                },
            )
        }
        if (entry.isBrowserPreviewable) {
            DropdownMenuItem(
                text = { Text("Open in Browser Tab") },
                onClick = {
                    onDismiss()
                    onOpenInTab()
                },
            )
        }
        DropdownMenuItem(
            text = { Text("Open with External App") },
            onClick = {
                onDismiss()
                onOpenExternal()
            },
        )
        DropdownMenuItem(
            text = {
                Text(if (entry.isMedia) "Save to Gallery" else "Export to Public Downloads")
            },
            onClick = {
                onDismiss()
                onSaveToGallery()
            },
        )
        DropdownMenuItem(
            text = { Text("Share") },
            onClick = {
                onDismiss()
                onShare()
            },
        )
        DropdownMenuItem(
            text = { Text("Rename") },
            onClick = {
                onDismiss()
                onRename()
            },
        )
        DropdownMenuItem(
            text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
            onClick = {
                onDismiss()
                onDelete()
            },
        )
    }
}
