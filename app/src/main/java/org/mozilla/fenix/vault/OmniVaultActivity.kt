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
import android.graphics.pdf.PdfRenderer
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.text.format.DateUtils
import android.util.LruCache
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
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
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.io.File
import kotlinx.coroutines.Dispatchers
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
                    entry.isImage -> decodeSampledImage(entry.file, 260)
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

    private fun decodeSampledImage(file: File, targetSize: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= targetSize &&
            bounds.outHeight / (sample * 2) >= targetSize
        ) {
            sample *= 2
        }
        return BitmapFactory.decodeFile(
            file.absolutePath,
            BitmapFactory.Options().apply { inSampleSize = sample },
        )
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
 * Omni Browser-inspired Private Vault space for Iceraven.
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
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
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

    if (showImportDialog) {
        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            title = { Text("Add Files to Private Vault") },
            text = {
                Text("Imported files are copied into Iceraven's private storage and hidden from your Android Gallery.")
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
                Text(
                    if (targets.size == 1) {
                        "Permanently delete ${targets.first().name}?"
                    } else {
                        "Permanently delete ${targets.size} selected files?"
                    },
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        deleteConfirmTargets = null
                        selectedPaths = emptySet()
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
            if (!isPickerMode && selectedPaths.isEmpty()) {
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
                            text = "Isolated Vault • Hidden from Gallery",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                        Text(
                            text = "${allEntries.size} files • ${PrivateVaultStorage.formatSize(totalBytes)}",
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
                            text = "Downloads from Iceraven save here automatically, or tap + Add Files to copy/move items from your phone.",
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
                                if (isPickerMode) {
                                    if (allowMultiple) {
                                        selectedPaths = togglePath(selectedPaths, entry)
                                    } else {
                                        onReturnPickedFiles(listOf(entry))
                                    }
                                } else if (selectedPaths.isNotEmpty()) {
                                    selectedPaths = togglePath(selectedPaths, entry)
                                } else if (entry.isBrowserPreviewable) {
                                    onOpenInBrowserTab(entry)
                                } else {
                                    onOpenExternal(entry)
                                }
                            },
                            onLongClick = { selectedPaths = togglePath(selectedPaths, entry) },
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
                                if (isPickerMode) {
                                    if (allowMultiple) {
                                        selectedPaths = togglePath(selectedPaths, entry)
                                    } else {
                                        onReturnPickedFiles(listOf(entry))
                                    }
                                } else if (selectedPaths.isNotEmpty()) {
                                    selectedPaths = togglePath(selectedPaths, entry)
                                } else if (entry.isBrowserPreviewable) {
                                    onOpenInBrowserTab(entry)
                                } else {
                                    onOpenExternal(entry)
                                }
                            },
                            onLongClick = { selectedPaths = togglePath(selectedPaths, entry) },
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
                    color = MaterialTheme.colorScheme.scrim.copy(alpha = 0.55f),
                    shape = RoundedCornerShape(8.dp),
                ) {
                    Text(
                        text = "VIDEO",
                        color = MaterialTheme.colorScheme.onPrimary,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
        } else {
            val iconRes = when {
                entry.isImage -> iconsR.drawable.mozac_ic_image_24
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
                Text(if (entry.isImage || entry.isVideo) "Save to Gallery" else "Export to Public Downloads")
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
