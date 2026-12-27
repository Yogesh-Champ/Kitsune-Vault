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
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.graphics.RectF
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.text.format.DateUtils
import android.util.LruCache
import android.view.TextureView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.foundation.text.KeyboardOptions
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Job
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material3.FilterChipDefaults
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
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import mozilla.components.browser.state.state.content.DownloadState
import mozilla.components.support.utils.PrivateVaultStorage
import mozilla.components.ui.icons.R as iconsR
import org.mozilla.fenix.ext.components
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
    val isDirectory: Boolean = file.isDirectory,
    val childCount: Int = 0,
    val locationLabel: String? = null,
) {
    val isImage: Boolean get() = !isDirectory && mimeType.startsWith("image/")
    val isVideo: Boolean get() = !isDirectory && mimeType.startsWith("video/")
    val isMedia: Boolean get() = isImage || isVideo
    val isPdf: Boolean get() = !isDirectory && mimeType == "application/pdf"
    val isDoc: Boolean
        get() = !isDirectory && (
            isPdf || mimeType.startsWith("text/") ||
                mimeType.contains("document") || mimeType.contains("sheet") ||
                mimeType.contains("presentation") || mimeType == "application/json" ||
                mimeType == "application/xml"
            )
    val isBrowserPreviewable: Boolean
        get() = !isDirectory && (
            isImage || isVideo || isPdf || mimeType.startsWith("text/") ||
                mimeType == "application/xhtml+xml" || mimeType.startsWith("audio/")
            )

    val category: VaultCategory
        get() = when {
            isDirectory -> VaultCategory.ALL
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
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            return decodeWithImageDecoder(file, targetSize)
        }
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= targetSize &&
            bounds.outHeight / (sample * 2) >= targetSize
        ) {
            sample *= 2
        }
        val raw = runCatching {
            BitmapFactory.decodeFile(
                file.absolutePath,
                BitmapFactory.Options().apply { inSampleSize = sample },
            )
        }.getOrNull() ?: decodeWithImageDecoder(file, targetSize) ?: return null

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

    private fun decodeWithImageDecoder(file: File, targetSize: Int): Bitmap? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return null
        return runCatching {
            val source = ImageDecoder.createSource(file)
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val w = info.size.width
                val h = info.size.height
                val maxDim = max(w, h)
                if (maxDim > targetSize && targetSize > 0) {
                    val scale = targetSize.toFloat() / maxDim.toFloat()
                    decoder.setTargetSize(
                        (w * scale).toInt().coerceAtLeast(1),
                        (h * scale).toInt().coerceAtLeast(1),
                    )
                }
            }
        }.getOrNull()
    }

    fun rotateBitmap(source: Bitmap, degrees: Int): Bitmap {
        val norm = ((degrees % 360) + 360) % 360
        if (norm == 0) return source
        val matrix = Matrix().apply { postRotate(norm.toFloat()) }
        return runCatching {
            Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
        }.getOrDefault(source)
    }

    fun cropAndSave(
        context: android.content.Context,
        sourceFile: File,
        rotationDegrees: Int,
        normRect: RectF,
        replaceOriginal: Boolean,
    ): Result<File> = runCatching {
        val base = decodeSampledOrientedImage(sourceFile, 4096)
            ?: error("Unable to decode image")
        val rotated = rotateBitmap(base, rotationDegrees)
        if (rotated !== base) {
            base.recycle()
        }

        val left = (normRect.left * rotated.width).toInt().coerceIn(0, (rotated.width - 1).coerceAtLeast(0))
        val top = (normRect.top * rotated.height).toInt().coerceIn(0, (rotated.height - 1).coerceAtLeast(0))
        val right = (normRect.right * rotated.width).toInt().coerceIn(left + 1, rotated.width.coerceAtLeast(left + 1))
        val bottom = (normRect.bottom * rotated.height).toInt().coerceIn(top + 1, rotated.height.coerceAtLeast(top + 1))
        val cropW = (right - left).coerceAtLeast(1)
        val cropH = (bottom - top).coerceAtLeast(1)

        val cropped = Bitmap.createBitmap(rotated, left, top, cropW, cropH)
        if (cropped !== rotated) {
            rotated.recycle()
        }

        val ext = sourceFile.extension.lowercase(Locale.US)
        val compressFormat = when (ext) {
            "png" -> Bitmap.CompressFormat.PNG
            "webp" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Bitmap.CompressFormat.WEBP_LOSSY
            } else {
                @Suppress("DEPRECATION")
                Bitmap.CompressFormat.WEBP
            }
            else -> Bitmap.CompressFormat.JPEG
        }

        val targetFile = if (replaceOriginal) {
            sourceFile
        } else {
            val targetDir = sourceFile.parentFile ?: PrivateVaultStorage.getVaultDir(context)
            val stem = sourceFile.nameWithoutExtension.ifBlank { "image" }
            val outExt = if (ext in listOf("png", "webp", "jpg", "jpeg")) ext else "jpg"
            var candidate = File(targetDir, "${stem}_cropped.$outExt")
            var index = 1
            while (candidate.exists()) {
                candidate = File(targetDir, "${stem}_cropped_${index++}.$outExt")
            }
            candidate
        }

        val tmpFile = File(targetFile.parentFile, ".crop_tmp_${System.currentTimeMillis()}_${targetFile.name}")
        try {
            FileOutputStream(tmpFile).use { out ->
                val ok = cropped.compress(compressFormat, 95, out)
                check(ok) { "Failed to encode cropped image" }
                out.flush()
            }
            if (targetFile.exists() && !targetFile.delete()) {
                error("Could not overwrite original file")
            }
            if (!tmpFile.renameTo(targetFile)) {
                tmpFile.copyTo(targetFile, overwrite = true)
                tmpFile.delete()
            }
            targetFile.setLastModified(System.currentTimeMillis())
        } finally {
            cropped.recycle()
            if (tmpFile.exists()) tmpFile.delete()
        }
        targetFile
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
            val setOk = runCatching { retriever.setDataSource(file.absolutePath) }.isSuccess
            if (!setOk) {
                FileInputStream(file).use { retriever.setDataSource(it.fd) }
            }
            retriever.getFrameAtTime(500_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: retriever.frameAtTime
        } catch (_: Throwable) {
            null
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
class OmniVaultActivity : FragmentActivity() {

    private var refreshSignal by mutableIntStateOf(0)
    private var pendingImportDir: File? = null
    private var pendingImportedSourceUris by mutableStateOf<List<Uri>>(emptyList())
    private var statusMessage by mutableStateOf<String?>(null)
    private var offerDeleteOriginal by mutableStateOf(false)
    private var isVaultUnlocked by mutableStateOf(false)
    private var suppressNextAutoLock = false
    private var transferJob: Job? = null
    private var transferCancelFlag = AtomicBoolean(false)
    private var transferState by mutableStateOf<VaultTransferProgress?>(null)
    private var pendingExportEntries by mutableStateOf<List<VaultEntry>?>(null)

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
        val initialOpenPath = intent?.getStringExtra(EXTRA_OPEN_PATH)
        isVaultUnlocked = !VaultLockManager.isLockEnabled(this) || VaultLockManager.isSessionUnlocked

        setContent {
            FirefoxTheme {
                if (VaultLockManager.isLockEnabled(this@OmniVaultActivity) && !isVaultUnlocked) {
                    VaultLockGateScreen(
                        canUseBiometric = VaultLockManager.isBiometricEnabled(this@OmniVaultActivity) &&
                            VaultLockManager.canUseBiometric(this@OmniVaultActivity),
                        onTryBiometric = { promptBiometricUnlock() },
                        onVerifyPin = { pin ->
                            val ok = VaultLockManager.verifyPin(this@OmniVaultActivity, pin)
                            if (ok) isVaultUnlocked = true
                            ok
                        },
                        onCancel = {
                            setResult(Activity.RESULT_CANCELED)
                            finish()
                        },
                    )
                } else {
                    OmniVaultScreen(
                    isPickerMode = isPickerMode,
                    allowMultiple = allowMultiple,
                    mimeFilter = mimeFilter,
                    initialOpenPath = initialOpenPath,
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
                    onImportAnyFiles = { targetDir ->
                        pendingImportDir = targetDir
                        suppressNextAutoLock = true
                        addDocumentsLauncher.launch(arrayOf("*/*"))
                    },
                    onImportGalleryMedia = { targetDir ->
                        pendingImportDir = targetDir
                        suppressNextAutoLock = true
                        addMediaLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo),
                        )
                    },
                    onCreateFolder = { parentDir, folderName -> createFolder(parentDir, folderName) },
                    onMoveItems = { entries, destDir -> moveEntries(entries, destDir) },
                    onReturnPickedFiles = { selected -> returnPickedFiles(selected) },
                    onOpenInBrowserTab = { entry -> openInBrowserTab(entry) },
                    onOpenExternal = { entry -> openWithExternalApp(entry) },
                    onShareFile = { entry -> shareFile(entry) },
                    onSaveToGallery = { entries -> exportEntriesToGallery(entries) },
                    onRenameFile = { entry, newName -> renameEntry(entry, newName) },
                    onDeleteFiles = { entries -> deleteEntries(entries) },
                    onNotifyStatus = { msg -> statusMessage = msg },
                    onRefreshVault = {
                        VaultThumbCache.invalidate(it)
                        refreshSignal++
                    },
                    onLockNow = {
                        if (VaultLockManager.isLockEnabled(this@OmniVaultActivity)) {
                            VaultLockManager.lockNow()
                            isVaultUnlocked = false
                        } else {
                            statusMessage = "Set a PIN in Settings → Kitsune Vault Labs"
                        }
                    },
                )
                }

                pendingExportEntries?.let { targets ->
                    val totalSize = targets.sumOf { it.sizeBytes }
                    val freeBytes = remember(targets) { PrivateVaultStorage.getDeviceFreeSpaceBytes() }
                    AlertDialog(
                        onDismissRequest = { pendingExportEntries = null },
                        title = {
                            Text(if (targets.size == 1) "Move to Device Storage?" else "Move ${targets.size} files to Device Storage?")
                        },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = "Total size: ${PrivateVaultStorage.formatSize(totalSize)}" +
                                        if (freeBytes > 0L) " • Free: ${PrivateVaultStorage.formatSize(freeBytes)}" else "",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = "Moving transfers directly to Gallery/Downloads and deletes the Vault copy once verified (no leftover duplicate).",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                                if (freeBytes in 1L until totalSize) {
                                    Text(
                                        text = "Warning: Free space may be too low during transfer.",
                                        color = MaterialTheme.colorScheme.error,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                        },
                        confirmButton = {
                            Button(onClick = {
                                pendingExportEntries = null
                                startDeviceTransfer(targets, keepCopy = false)
                            }) {
                                Text("Move (No Duplicate)")
                            }
                        },
                        dismissButton = {
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                TextButton(onClick = {
                                    pendingExportEntries = null
                                    startDeviceTransfer(targets, keepCopy = true)
                                }) {
                                    Text("Copy")
                                }
                                TextButton(onClick = { pendingExportEntries = null }) {
                                    Text("Cancel")
                                }
                            }
                        },
                    )
                }

                transferState?.let { prog ->
                    val pct = if (prog.totalBytes > 0L) {
                        (prog.bytesCopied.toFloat() / prog.totalBytes.toFloat()).coerceIn(0f, 1f)
                    } else 0f
                    AlertDialog(
                        onDismissRequest = {},
                        title = { Text(if (prog.keepCopy) "Copying to Device..." else "Moving to Device...") },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = "${prog.fileIndex}/${prog.fileCount}: ${prog.currentFileName}",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.bodySmall,
                                )
                                LinearProgressIndicator(
                                    progress = { pct },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Text(
                                    text = "${PrivateVaultStorage.formatSize(prog.bytesCopied)} / ${PrivateVaultStorage.formatSize(prog.totalBytes)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        },
                        confirmButton = {
                            TextButton(onClick = {
                                transferCancelFlag.set(true)
                                transferJob?.cancel()
                            }) {
                                Text("Cancel", color = MaterialTheme.colorScheme.error)
                            }
                        },
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshSignal++
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations && !suppressNextAutoLock && transferState == null) {
            if (VaultLockManager.isLockEnabled(this)) {
                VaultLockManager.lockNow()
                isVaultUnlocked = false
            }
        }
        suppressNextAutoLock = false
    }

    private fun promptBiometricUnlock() {
        if (!VaultLockManager.canUseBiometric(this)) return
        val executor = ContextCompat.getMainExecutor(this)
        val prompt = BiometricPrompt(
            this,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    VaultLockManager.isSessionUnlocked = true
                    isVaultUnlocked = true
                }
            },
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock Private Vault")
            .setSubtitle("Use your fingerprint to view saved files")
            .setNegativeButtonText("Use PIN")
            .setAllowedAuthenticators(
                BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    BiometricManager.Authenticators.BIOMETRIC_WEAK,
            )
            .build()
        prompt.authenticate(info)
    }

    private fun startDeviceTransfer(entries: List<VaultEntry>, keepCopy: Boolean) {
        if (entries.isEmpty()) return
        transferCancelFlag.set(false)
        transferJob = lifecycleScope.launch {
            var completed = 0
            var failedMsg: String? = null
            var hasGalleryMedia = false
            entries.forEachIndexed { idx, entry ->
                if (transferCancelFlag.get()) return@forEachIndexed
                val fileSize = entry.sizeBytes.coerceAtLeast(0L)
                transferState = VaultTransferProgress(
                    currentFileName = entry.name,
                    fileIndex = idx + 1,
                    fileCount = entries.size,
                    bytesCopied = 0L,
                    totalBytes = fileSize,
                    keepCopy = keepCopy,
                )
                val res = withContext(Dispatchers.IO) {
                    var lastEmit = 0L
                    PrivateVaultStorage.moveToGalleryOrDownloads(
                        context = this@OmniVaultActivity,
                        file = entry.file,
                        keepCopy = keepCopy,
                        onProgress = { copied, total ->
                            val now = android.os.SystemClock.elapsedRealtime()
                            if (now - lastEmit >= 120L || copied == total) {
                                lastEmit = now
                                runOnUiThread {
                                    transferState = transferState?.copy(bytesCopied = copied, totalBytes = total)
                                }
                            }
                        },
                        shouldCancel = { transferCancelFlag.get() },
                    )
                }
                res.onSuccess {
                    completed++
                    if (entry.isImage || entry.isVideo) hasGalleryMedia = true
                    if (!keepCopy) VaultThumbCache.invalidate(entry.file)
                }.onFailure { err ->
                    failedMsg = err.message ?: "Transfer failed"
                }
            }
            transferState = null
            refreshSignal++
            statusMessage = when {
                transferCancelFlag.get() -> "Transfer canceled (Vault originals kept)"
                completed == 0 -> failedMsg ?: "Transfer failed"
                keepCopy && hasGalleryMedia -> "Copied $completed item(s) to Gallery (KitsuneVault)"
                !keepCopy && hasGalleryMedia -> "Moved $completed item(s) to Gallery — Vault copy removed"
                keepCopy -> "Copied $completed file(s) to Downloads"
                else -> "Moved $completed file(s) to Downloads — Vault copy removed"
            }
        }
    }

    private fun importPickedUris(uris: List<Uri>) {
        val targetDir = pendingImportDir ?: PrivateVaultStorage.getVaultDir(this)
        val importedSources = mutableListOf<Uri>()
        var successCount = 0
        uris.forEach { uri ->
            PrivateVaultStorage.importUriToVault(this, uri, targetDir).onSuccess {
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

    private fun createFolder(parentDir: File, folderName: String) {
        PrivateVaultStorage.createVaultFolder(this, parentDir, folderName)
            .onSuccess { folder ->
                refreshSignal++
                statusMessage = "Created folder \"${folder.name}\""
            }
            .onFailure { err ->
                statusMessage = err.message ?: "Unable to create folder"
            }
    }

    private fun moveEntries(entries: List<VaultEntry>, targetDir: File) {
        var movedCount = 0
        var lastError: String? = null
        entries.forEach { entry ->
            PrivateVaultStorage.moveVaultItem(this, entry.file, targetDir)
                .onSuccess {
                    VaultThumbCache.invalidate(entry.file)
                    movedCount++
                }
                .onFailure { err ->
                    lastError = err.message
                }
        }
        refreshSignal++
        statusMessage = when {
            movedCount > 0 -> "Moved $movedCount item(s)"
            lastError != null -> lastError
            else -> "No items moved"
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
            suppressNextAutoLock = true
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
        suppressNextAutoLock = true
        startActivity(Intent.createChooser(shareIntent, entry.name))
    }

    private fun exportEntriesToGallery(entries: List<VaultEntry>) {
        if (entries.isEmpty()) return
        pendingExportEntries = entries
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
        val root = PrivateVaultStorage.getVaultDir(this)
        val bin = VaultRecycleBin(root, File(filesDir, "vault_recycle_bin"))
        val active = components.core.store.state.downloads.values
            .filter { it.status in setOf(DownloadState.Status.INITIATED, DownloadState.Status.DOWNLOADING, DownloadState.Status.PAUSED) }
            .map { it.filePath }
        lifecycleScope.launch {
            val moved = withContext(Dispatchers.IO) {
                entries.filter { entry ->
                    // Do not move files or folders that contain an active download.
                    active.none { path ->
                        path == entry.file.absolutePath ||
                            (entry.isDirectory && path.startsWith(entry.file.absolutePath + File.separator))
                    } && bin.trash(entry.file).isSuccess
                }
            }
            moved.forEach { VaultThumbCache.invalidate(it.file) }
            refreshSignal++
            statusMessage = if (moved.size == entries.size) {
                "Moved ${moved.size} item(s) to Recycle bin"
            } else {
                "Moved ${moved.size} of ${entries.size} item(s). Active or unavailable files were left in place."
            }
        }
    }

    companion object {
        const val EXTRA_PICKER_MODE = "extra_picker_mode"
        const val EXTRA_OPEN_PATH = "extra_open_path"
        const val RESULT_OPEN_IN_TAB_URI = "result_open_in_tab_uri"
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
private fun OmniVaultScreen(
    isPickerMode: Boolean,
    allowMultiple: Boolean,
    mimeFilter: Array<String>?,
    initialOpenPath: String? = null,
    refreshTrigger: Int,
    statusMessage: String?,
    offerDeleteOriginal: Boolean,
    onClearStatus: () -> Unit,
    onDeleteOriginalsRequested: () -> Unit,
    onBack: () -> Unit,
    onImportAnyFiles: (File) -> Unit,
    onImportGalleryMedia: (File) -> Unit,
    onCreateFolder: (File, String) -> Unit,
    onMoveItems: (List<VaultEntry>, File) -> Unit,
    onReturnPickedFiles: (List<VaultEntry>) -> Unit,
    onOpenInBrowserTab: (VaultEntry) -> Unit,
    onOpenExternal: (VaultEntry) -> Unit,
    onShareFile: (VaultEntry) -> Unit,
    onSaveToGallery: (List<VaultEntry>) -> Unit,
    onRenameFile: (VaultEntry, String) -> Unit,
    onDeleteFiles: (List<VaultEntry>) -> Unit,
    onNotifyStatus: (String) -> Unit,
    onRefreshVault: (File) -> Unit,
    onLockNow: () -> Unit = {},
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()

    val rootDir = remember { PrivateVaultStorage.getVaultDir(context) }
    var currentDir by remember { mutableStateOf(rootDir) }
    var showAllInPicker by remember { mutableStateOf(false) }
    var isGridView by remember { mutableStateOf(true) }
    var searchVisible by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var headerExpanded by remember { mutableStateOf(true) }
    var selectedCategory by remember { mutableStateOf(VaultCategory.ALL) }
    var selectedPaths by remember { mutableStateOf(setOf<String>()) }
    var showImportDialog by remember { mutableStateOf(false) }
    var showCreateFolderDialog by remember { mutableStateOf(false) }
    var showMoveHerePicker by remember { mutableStateOf(false) }
    var pendingMoveAfterFolderCreate by remember { mutableStateOf<List<VaultEntry>?>(null) }
    var moveTargets by remember { mutableStateOf<List<VaultEntry>?>(null) }
    var renameTarget by remember { mutableStateOf<VaultEntry?>(null) }
    var deleteConfirmTargets by remember { mutableStateOf<List<VaultEntry>?>(null) }
    var activeViewerPath by remember(initialOpenPath) {
        mutableStateOf(
            initialOpenPath?.takeIf { File(it).isFile && PrivateVaultStorage.guessMimeType(File(it)).let { m -> m.startsWith("image/") || m.startsWith("video/") } },
        )
    }
    var cropTarget by remember { mutableStateOf<VaultEntry?>(null) }
    var vaultTool by remember { mutableStateOf<VaultTool?>(null) }
    var smartView by remember { mutableStateOf<VaultSmartView?>(null) }
    val recycleBin = remember(rootDir) { VaultRecycleBin(rootDir, File(context.filesDir, "vault_recycle_bin")) }

    val isAtRoot = remember(currentDir, rootDir) {
        currentDir.canonicalPath == rootDir.canonicalPath
    }

    BackHandler(enabled = (!isAtRoot || smartView != null) && activeViewerPath == null && cropTarget == null) {
        selectedPaths = emptySet()
        searchVisible = false
        searchQuery = ""
        headerExpanded = true
        if (smartView != null) {
            smartView = null
            currentDir = rootDir
            selectedCategory = VaultCategory.ALL
        } else {
            currentDir = currentDir.parentFile ?: rootDir
        }
    }

    val vaultTotalFiles = remember(refreshTrigger, showAllInPicker, isPickerMode) {
        val filter = if (isPickerMode && !showAllInPicker) mimeFilter else null
        PrivateVaultStorage.listVaultFiles(context, filter)
    }
    // Use only existing download metadata. Never create new website history for imported files
    // or private sessions; an unrecorded source appears as Unknown source.
    val downloadSnapshot = remember(refreshTrigger, vaultTool, smartView) {
        context.components.core.store.state.downloads.values.toList()
    }
    val activePaths = remember(downloadSnapshot) {
        downloadSnapshot.filter { it.status != DownloadState.Status.COMPLETED }.map { it.filePath }.toSet()
    }
    val organizationFiles = remember(vaultTotalFiles, activePaths) {
        vaultTotalFiles.filterNot { it.absolutePath in activePaths }
    }
    val sourceByPath = remember(downloadSnapshot) {
        downloadSnapshot.filter { it.status == DownloadState.Status.COMPLETED }
            .sortedBy { it.createdTime }
            .mapNotNull { download ->
                val source = VaultOrganization.website(download.referrerUrl) ?: VaultOrganization.website(download.url)
                source?.let { download.filePath to it }
            }.toMap()
    }

    val dirItems = remember(currentDir, refreshTrigger, showAllInPicker, isPickerMode, smartView, organizationFiles, sourceByPath) {
        val filter = if (isPickerMode && !showAllInPicker) mimeFilter else null
        val view = smartView
        val visibleFiles = when {
            view == null -> PrivateVaultStorage.listDirectoryItems(context, currentDir, filter)
            view.key == "duplicates" -> organizationFiles.filter { it.absolutePath in view.duplicatePaths }
            view.key.startsWith("type:") -> organizationFiles.filter {
                VaultOrganization.fileType(PrivateVaultStorage.guessMimeType(it)) == view.label
            }
            else -> organizationFiles.filter { (sourceByPath[it.absolutePath] ?: "Unknown source") == view.label }
        }
        visibleFiles.map { f ->
            val isDir = f.isDirectory
            val count = if (isDir) {
                f.listFiles()?.count { child -> !child.name.startsWith(".") && !child.name.endsWith(".part") } ?: 0
            } else {
                0
            }
            VaultEntry(
                file = f,
                name = f.name,
                sizeBytes = if (isDir) 0L else f.length(),
                lastModified = f.lastModified(),
                mimeType = PrivateVaultStorage.guessMimeType(f),
                isDirectory = isDir,
                childCount = count,
                locationLabel = if (view != null) f.parentFile?.relativeTo(rootDir)?.path
                    ?.takeIf { it.isNotBlank() && it != "." } ?: "Vault" else null,
            )
        }
    }

    val totalBytes = remember(vaultTotalFiles) { vaultTotalFiles.sumOf { it.length() } }

    val filteredEntries = remember(dirItems, selectedCategory, searchQuery) {
        dirItems.filter { entry ->
            val catMatch = if (entry.isDirectory) {
                selectedCategory == VaultCategory.ALL || searchQuery.isNotBlank()
            } else {
                selectedCategory == VaultCategory.ALL || entry.category == selectedCategory
            }
            val queryMatch = searchQuery.isBlank() || entry.name.contains(searchQuery, ignoreCase = true)
            catMatch && queryMatch
        }
    }

    val mediaEntries = remember(filteredEntries) {
        filteredEntries.filter { it.isMedia }
    }

    val autoHideScrollConnection = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (available.y < -8f) {
                    headerExpanded = false
                    if (searchVisible && searchQuery.isBlank()) {
                        searchVisible = false
                    }
                } else if (available.y > 12f) {
                    headerExpanded = true
                }
                return Offset.Zero
            }
        }
    }

    LaunchedEffect(currentDir) {
        headerExpanded = true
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
                        when {
                            selectedPaths.isNotEmpty() && !isPickerMode -> selectedPaths = emptySet()
                            smartView != null -> {
                                smartView = null
                                currentDir = rootDir
                                searchVisible = false
                                searchQuery = ""
                                selectedCategory = VaultCategory.ALL
                            }
                            !isAtRoot -> {
                                searchVisible = false
                                searchQuery = ""
                                currentDir = currentDir.parentFile ?: rootDir
                            }
                            else -> onBack()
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
                        Column {
                            Text(
                                text = when {
                                    selectedPaths.isNotEmpty() -> "${selectedPaths.size} selected"
                                    smartView != null -> smartView?.label.orEmpty()
                                    !isAtRoot -> currentDir.name
                                    isPickerMode -> "Select from Vault"
                                    else -> "Private Vault"
                                },
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (selectedPaths.isEmpty() && !isPickerMode) {
                                Text(
                                    text = if (smartView != null) "${dirItems.size} files • Smart view"
                                    else "${vaultTotalFiles.size} files • ${PrivateVaultStorage.formatSize(totalBytes)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                },
                actions = {
                    if (selectedPaths.isNotEmpty() && !isPickerMode) {
                        val selectedEntries = dirItems.filter { it.file.absolutePath in selectedPaths }
                        val selectedFilesOnly = selectedEntries.filter { !it.isDirectory }
                        IconButton(onClick = { moveTargets = selectedEntries }) {
                            Icon(
                                painter = painterResource(iconsR.drawable.mozac_ic_folder_24),
                                contentDescription = "Move to Folder",
                            )
                        }
                        if (selectedFilesOnly.isNotEmpty()) {
                            IconButton(onClick = {
                                onSaveToGallery(selectedFilesOnly)
                                selectedPaths = emptySet()
                            }) {
                                Icon(
                                    painter = painterResource(iconsR.drawable.mozac_ic_download_24),
                                    contentDescription = "Save to Gallery",
                                )
                            }
                        }
                        IconButton(onClick = { deleteConfirmTargets = selectedEntries }) {
                            Icon(
                                painter = painterResource(iconsR.drawable.mozac_ic_delete_24),
                                contentDescription = "Delete",
                            )
                        }
                    } else {
                        if (!isPickerMode && smartView == null) {
                            IconButton(onClick = { showCreateFolderDialog = true }) {
                                Icon(
                                    painter = painterResource(iconsR.drawable.mozac_ic_folder_24),
                                    contentDescription = "New Folder",
                                )
                            }
                        }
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
                        if (!isPickerMode) {
                            IconButton(onClick = onLockNow) {
                                Icon(
                                    painter = painterResource(iconsR.drawable.mozac_ic_lock_24),
                                    contentDescription = "Lock Vault",
                                )
                            }
                        }
                    }
                },
            )
        },
        floatingActionButton = {
            if (!isPickerMode && smartView == null && selectedPaths.isEmpty() && activeViewerPath == null && cropTarget == null) {
                FloatingActionButton(onClick = { showImportDialog = true }) {
                    Icon(
                        painter = painterResource(iconsR.drawable.mozac_ic_plus_24),
                        contentDescription = "Add Files",
                    )
                }
            }
        },
        bottomBar = {
            when {
                isPickerMode -> {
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
                                val selectedEntries = dirItems.filter { !it.isDirectory && it.file.absolutePath in selectedPaths }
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
                selectedPaths.isNotEmpty() -> {
                    val selectedEntries = dirItems.filter { it.file.absolutePath in selectedPaths }
                    val selectedFilesOnly = selectedEntries.filter { !it.isDirectory }
                    Surface(tonalElevation = 4.dp) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .navigationBarsPadding()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Button(
                                onClick = { moveTargets = selectedEntries },
                                modifier = Modifier.weight(1f),
                            ) {
                                Text("Move to Folder")
                            }
                            if (selectedFilesOnly.isNotEmpty()) {
                                OutlinedButton(onClick = {
                                    onSaveToGallery(selectedFilesOnly)
                                    selectedPaths = emptySet()
                                }) {
                                    Text("To Phone")
                                }
                            }
                            OutlinedButton(onClick = { deleteConfirmTargets = selectedEntries }) {
                                Text("Delete", color = MaterialTheme.colorScheme.error)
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
                .padding(innerPadding)
                .nestedScroll(autoHideScrollConnection),
        ) {
            if (!isAtRoot) {
                val breadcrumbs = remember(currentDir, rootDir) {
                    val chain = mutableListOf<Pair<String, File>>()
                    chain.add("Vault" to rootDir)
                    val rel = currentDir.relativeTo(rootDir).path
                    if (rel.isNotBlank() && rel != ".") {
                        var acc = rootDir
                        rel.split(File.separatorChar).filter { it.isNotBlank() }.forEach { seg ->
                            acc = File(acc, seg)
                            chain.add(seg to acc)
                        }
                    }
                    chain
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    breadcrumbs.forEachIndexed { idx, (label, dir) ->
                        if (idx > 0) {
                            Text(
                                text = "/",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                        TextButton(
                            onClick = {
                                if (dir.canonicalPath != currentDir.canonicalPath) {
                                    selectedPaths = emptySet()
                                    currentDir = dir
                                }
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = label,
                                fontWeight = if (idx == breadcrumbs.lastIndex) FontWeight.Bold else FontWeight.Normal,
                            )
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = headerExpanded,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                Column {
                    // Organization views do not modify folder structure or download locations.
                    if (!isPickerMode && isAtRoot && smartView == null && selectedPaths.isEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                                .padding(horizontal = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            TextButton(onClick = {
                                onRefreshVault(rootDir)
                                vaultTool = VaultTool.SMART_FOLDERS
                            }) { Text("Smart folders") }
                            TextButton(onClick = {
                                onRefreshVault(rootDir)
                                vaultTool = VaultTool.DUPLICATES
                            }) { Text("Duplicates") }
                            TextButton(onClick = { vaultTool = VaultTool.RECYCLE_BIN }) { Text("Recycle bin") }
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
                            text = if (smartView != null) "No matching files"
                            else if (isAtRoot) "Private Vault is empty" else "\"${currentDir.name}\" is empty",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = if (smartView != null) {
                                "Files appear here automatically when they match this smart folder."
                            } else if (isAtRoot) {
                                "Downloads from Kitsune Vault save here automatically, or tap + Add Files to copy/move photos, videos, or files from your phone."
                            } else {
                                "Move already-saved files from your Vault into this folder or add new files from your phone."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (!isAtRoot && !isPickerMode && vaultTotalFiles.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(14.dp))
                            Button(onClick = { showMoveHerePicker = true }) {
                                Text("+ Move Existing Vault Files Here")
                            }
                        }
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
                                    entry.isDirectory -> {
                                        selectedPaths = emptySet()
                                        searchVisible = false
                                        searchQuery = ""
                                        currentDir = entry.file
                                    }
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
                            onOpenGallery = {
                                if (entry.isDirectory) {
                                    currentDir = entry.file
                                } else {
                                    activeViewerPath = entry.file.absolutePath
                                }
                            },
                            onCropImage = { cropTarget = entry },
                            onMoveToFolder = { moveTargets = listOf(entry) },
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
                                    entry.isDirectory -> {
                                        selectedPaths = emptySet()
                                        searchVisible = false
                                        searchQuery = ""
                                        currentDir = entry.file
                                    }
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
                            onOpenGallery = {
                                if (entry.isDirectory) {
                                    currentDir = entry.file
                                } else {
                                    activeViewerPath = entry.file.absolutePath
                                }
                            },
                            onCropImage = { cropTarget = entry },
                            onMoveToFolder = { moveTargets = listOf(entry) },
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

    vaultTool?.let { tool ->
        VaultToolsDialog(
            tool = tool,
            files = organizationFiles,
            sourceByPath = sourceByPath,
            bin = recycleBin,
            onSelect = { view ->
                smartView = view
                vaultTool = null
                currentDir = rootDir
                selectedPaths = emptySet()
                selectedCategory = VaultCategory.ALL
                searchVisible = false
                searchQuery = ""
                headerExpanded = true
            },
            onChanged = onRefreshVault,
            onStatus = onNotifyStatus,
            onDismiss = { vaultTool = null },
        )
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
                onCrop = { entry -> cropTarget = entry },
                onMove = { entry -> moveTargets = listOf(entry) },
                onRename = { entry -> renameTarget = entry },
                onDelete = { entry -> deleteConfirmTargets = listOf(entry) },
            )
        }
    }

    // Full-screen Built-in Image Crop Editor
    cropTarget?.let { targetEntry ->
        VaultImageCropScreen(
            entry = targetEntry,
            onDismiss = { cropTarget = null },
            onSaveCrop = { rotationDeg, normRect, replaceOriginal ->
                coroutineScope.launch {
                    val result = withContext(Dispatchers.IO) {
                        VaultBitmapHelper.cropAndSave(
                            context = context,
                            sourceFile = targetEntry.file,
                            rotationDegrees = rotationDeg,
                            normRect = normRect,
                            replaceOriginal = replaceOriginal,
                        )
                    }
                    result.onSuccess { savedFile ->
                        onRefreshVault(targetEntry.file)
                        onRefreshVault(savedFile)
                        if (activeViewerPath != null) {
                            activeViewerPath = savedFile.absolutePath
                        }
                        cropTarget = null
                        onNotifyStatus(
                            if (replaceOriginal) "Replaced image in Private Vault"
                            else "Saved cropped copy: ${savedFile.name}",
                        )
                    }.onFailure { err ->
                        onNotifyStatus(err.message ?: "Failed to save cropped image")
                    }
                }
            },
        )
    }

    if (showImportDialog) {
        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            title = { Text("Add to Private Vault") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Imported files are saved privately in \"${if (isAtRoot) "Vault" else currentDir.name}\" and hidden from your Android Gallery.")
                    if (!isPickerMode) {
                        if (!isAtRoot && vaultTotalFiles.isNotEmpty()) {
                            Button(
                                onClick = {
                                    showImportDialog = false
                                    showMoveHerePicker = true
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text("Move Saved Vault Files Here")
                            }
                        }
                        OutlinedButton(
                            onClick = {
                                showImportDialog = false
                                showCreateFolderDialog = true
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("+ Create New Folder Here")
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showImportDialog = false
                        onImportGalleryMedia(currentDir)
                    },
                ) {
                    Text("Photos & Videos")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showImportDialog = false
                        onImportAnyFiles(currentDir)
                    },
                ) {
                    Text("All Files / Docs")
                }
            },
        )
    }

    if (showCreateFolderDialog) {
        var folderName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = {
                showCreateFolderDialog = false
                pendingMoveAfterFolderCreate = null
            },
            title = { Text("New Vault Folder") },
            text = {
                OutlinedTextField(
                    value = folderName,
                    onValueChange = { folderName = it },
                    placeholder = { Text("Folder name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val name = folderName
                        val toMove = pendingMoveAfterFolderCreate
                        showCreateFolderDialog = false
                        pendingMoveAfterFolderCreate = null
                        if (!toMove.isNullOrEmpty()) {
                            PrivateVaultStorage.createVaultFolder(context, currentDir, name)
                                .onSuccess { newFolder ->
                                    selectedPaths = emptySet()
                                    onMoveItems(toMove, newFolder)
                                }
                                .onFailure { err ->
                                    onNotifyStatus(err.message ?: "Unable to create folder")
                                }
                        } else {
                            onCreateFolder(currentDir, name)
                        }
                    },
                    enabled = folderName.isNotBlank(),
                ) {
                    Text(if (!pendingMoveAfterFolderCreate.isNullOrEmpty()) "Create & Move" else "Create")
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showCreateFolderDialog = false
                    pendingMoveAfterFolderCreate = null
                }) {
                    Text("Cancel")
                }
            },
        )
    }

    if (showMoveHerePicker) {
        val movableFiles = remember(vaultTotalFiles, currentDir, rootDir) {
            val currentCanonical = currentDir.canonicalPath
            vaultTotalFiles
                .filter { it.parentFile?.canonicalPath != currentCanonical }
                .map { f ->
                    VaultEntry(
                        file = f,
                        name = f.name,
                        sizeBytes = f.length(),
                        lastModified = f.lastModified(),
                        mimeType = PrivateVaultStorage.guessMimeType(f),
                    )
                }
        }
        var checkedPaths by remember(showMoveHerePicker) { mutableStateOf(setOf<String>()) }
        AlertDialog(
            onDismissRequest = { showMoveHerePicker = false },
            title = { Text("Move into \"${if (isAtRoot) "Vault" else currentDir.name}\"") },
            text = {
                if (movableFiles.isEmpty()) {
                    Text("All Vault files are already in this folder.")
                } else {
                    LazyColumn(
                        modifier = Modifier.height(300.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        items(movableFiles, key = { it.file.absolutePath }) { item ->
                            val isChecked = item.file.absolutePath in checkedPaths
                            val parentLabel = item.file.parentFile?.let { p ->
                                if (p.canonicalPath == rootDir.canonicalPath) "Vault (Root)"
                                else p.relativeTo(rootDir).path.replace(File.separatorChar, '/')
                            } ?: "Vault"
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        checkedPaths = togglePath(checkedPaths, item)
                                    }
                                    .padding(vertical = 6.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(
                                    checked = isChecked,
                                    onCheckedChange = { checkedPaths = togglePath(checkedPaths, item) },
                                )
                                VaultThumbnail(
                                    entry = item,
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(RoundedCornerShape(6.dp)),
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.name,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                    Text(
                                        text = "$parentLabel • ${PrivateVaultStorage.formatSize(item.sizeBytes)}",
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val chosen = movableFiles.filter { it.file.absolutePath in checkedPaths }
                        showMoveHerePicker = false
                        onMoveItems(chosen, currentDir)
                    },
                    enabled = checkedPaths.isNotEmpty(),
                ) {
                    Text(if (checkedPaths.isEmpty()) "Move Here" else "Move Here (${checkedPaths.size})")
                }
            },
            dismissButton = {
                TextButton(onClick = { showMoveHerePicker = false }) {
                    Text("Cancel")
                }
            },
        )
    }

    moveTargets?.let { targets ->
        val blockedCanonical = remember(targets) {
            targets.filter { it.isDirectory }.mapNotNull { runCatching { it.file.canonicalPath }.getOrNull() }
        }
        val availableFolders = remember(refreshTrigger, blockedCanonical) {
            PrivateVaultStorage.listAllFolders(context).filter { folder ->
                val fc = runCatching { folder.canonicalPath }.getOrNull() ?: return@filter false
                blockedCanonical.none { b -> fc == b || fc.startsWith(b + File.separator) }
            }
        }
        AlertDialog(
            onDismissRequest = { moveTargets = null },
            title = { Text("Move ${targets.size} item(s) to") },
            text = {
                LazyColumn(
                    modifier = Modifier.height(260.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    items(availableFolders, key = { it.absolutePath }) { folder ->
                        val isRootFolder = folder.canonicalPath == rootDir.canonicalPath
                        val label = if (isRootFolder) {
                            "Private Vault (Root)"
                        } else {
                            folder.relativeTo(rootDir).path.replace(File.separatorChar, '/')
                        }
                        val isCurrentFolder = folder.canonicalPath == currentDir.canonicalPath
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(enabled = !isCurrentFolder) {
                                    moveTargets = null
                                    selectedPaths = emptySet()
                                    onMoveItems(targets, folder)
                                }
                                .padding(horizontal = 10.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                painter = painterResource(iconsR.drawable.mozac_ic_folder_24),
                                contentDescription = null,
                                tint = if (isCurrentFolder) {
                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                } else {
                                    MaterialTheme.colorScheme.primary
                                },
                                modifier = Modifier.size(22.dp),
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = if (isCurrentFolder) "$label (current)" else label,
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (isCurrentFolder) {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingMoveAfterFolderCreate = targets
                        moveTargets = null
                        showCreateFolderDialog = true
                    },
                ) {
                    Text("+ New Folder")
                }
            },
            dismissButton = {
                TextButton(onClick = { moveTargets = null }) {
                    Text("Cancel")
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
            title = { Text("Move to Recycle bin?") },
            text = {
                Text("Move ${targets.size} item(s) to the private Recycle bin? You can restore them later.")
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
                    Text("Move to bin")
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
    onCrop: (VaultEntry) -> Unit,
    onMove: (VaultEntry) -> Unit,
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
                    onOpenExternal = { onOpenExternal(entry) },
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
                    onOpenExternal = { onOpenExternal(entry) },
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
                        if (currentEntry.isImage) {
                            DropdownMenuItem(
                                text = { Text("Crop & Rotate") },
                                onClick = {
                                    menuExpanded = false
                                    onCrop(currentEntry)
                                },
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Move to Folder") },
                            onClick = {
                                menuExpanded = false
                                onMove(currentEntry)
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
                IconButton(onClick = { onCrop(currentEntry) }) {
                    Icon(
                        painter = painterResource(iconsR.drawable.mozac_ic_edit_24),
                        contentDescription = "Crop",
                        tint = Color(0xFF38BDF8),
                    )
                }
                IconButton(onClick = { onRename(currentEntry) }) {
                    Icon(
                        painter = painterResource(iconsR.drawable.mozac_ic_reading_list_24),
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
    onOpenExternal: () -> Unit,
) {
    var decodeFinished by remember(entry.file.absolutePath, entry.lastModified) { mutableStateOf(false) }
    val imageBitmap by produceState<ImageBitmap?>(
        initialValue = null,
        entry.file.absolutePath,
        entry.lastModified,
    ) {
        decodeFinished = false
        value = withContext(Dispatchers.IO) {
            VaultBitmapHelper.decodeSampledOrientedImage(entry.file, 2048)?.asImageBitmap()
        }
        decodeFinished = true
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
        } else if (!decodeFinished) {
            CircularProgressIndicator(color = Color.White)
        } else {
            Surface(
                color = Color.Black.copy(alpha = 0.82f),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.padding(24.dp),
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "Unable to display this image inside the built-in viewer.",
                        color = Color.White,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Button(onClick = onOpenExternal) {
                        Text("Open with Phone Gallery")
                    }
                }
            }
        }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun VaultVideoPlayerPage(
    entry: VaultEntry,
    isActivePage: Boolean,
    showControls: Boolean,
    onToggleChrome: () -> Unit,
    onOpenExternal: () -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var isPrepared by remember(entry.file.absolutePath) { mutableStateOf(false) }
    var isPlaying by remember(entry.file.absolutePath) { mutableStateOf(false) }
    var currentPosMs by remember(entry.file.absolutePath) { mutableLongStateOf(0L) }
    var durationMs by remember(entry.file.absolutePath) { mutableLongStateOf(0L) }
    var isScrubbing by remember(entry.file.absolutePath) { mutableStateOf(false) }
    var isMuted by remember(entry.file.absolutePath) { mutableStateOf(false) }
    var playbackSpeed by remember(entry.file.absolutePath) { mutableFloatStateOf(1f) }
    var videoAspectRatio by remember(entry.file.absolutePath) { mutableFloatStateOf(16f / 9f) }
    var errorText by remember(entry.file.absolutePath) { mutableStateOf<String?>(null) }

    val exoPlayer = remember(entry.file.absolutePath) {
        val renderersFactory = DefaultRenderersFactory(context).setEnableDecoderFallback(true)
        val extractorsFactory = DefaultExtractorsFactory().setConstantBitrateSeekingEnabled(true)
        ExoPlayer.Builder(context, renderersFactory)
            .setMediaSourceFactory(DefaultMediaSourceFactory(context, extractorsFactory))
            .build()
            .apply {
                videoScalingMode = C.VIDEO_SCALING_MODE_SCALE_TO_FIT
                setMediaItem(MediaItem.fromUri(Uri.fromFile(entry.file)))
                prepare()
            }
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) {
                    isPrepared = true
                    val d = exoPlayer.duration
                    if (d != C.TIME_UNSET && d > 0L) durationMs = d
                } else if (playbackState == Player.STATE_ENDED) {
                    isPlaying = false
                    if (durationMs > 0L) currentPosMs = durationMs
                }
            }

            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                    val ratio = (videoSize.width.toFloat() * videoSize.pixelWidthHeightRatio) / videoSize.height.toFloat()
                    if (ratio > 0.05f && ratio.isFinite()) {
                        videoAspectRatio = ratio
                    }
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                errorText = "Unable to decode this video (${error.errorCodeName}). You can open it in VLC or your phone's player."
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    LaunchedEffect(isActivePage) {
        exoPlayer.playWhenReady = isActivePage
    }

    LaunchedEffect(isMuted) {
        exoPlayer.volume = if (isMuted) 0f else 1f
    }

    LaunchedEffect(playbackSpeed) {
        exoPlayer.setPlaybackSpeed(playbackSpeed)
    }

    LaunchedEffect(isActivePage, isPrepared, isPlaying) {
        while (isActivePage && isPrepared) {
            if (!isScrubbing) {
                currentPosMs = exoPlayer.currentPosition.coerceAtLeast(0L)
                val d = exoPlayer.duration
                if (d != C.TIME_UNSET && d > 0L) durationMs = d
            }
            delay(200L)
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
        BoxWithConstraints(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            val containerRatio = (maxWidth.value / maxHeight.value.coerceAtLeast(1f)).coerceAtLeast(0.1f)
            val targetRatio = videoAspectRatio.coerceIn(0.2f, 5f)
            val fitModifier = if (targetRatio >= containerRatio) {
                Modifier.fillMaxWidth().aspectRatio(targetRatio)
            } else {
                Modifier.fillMaxHeight().aspectRatio(targetRatio)
            }
            AndroidView(
                modifier = fitModifier,
                factory = { ctx ->
                    TextureView(ctx).also { tv ->
                        exoPlayer.setVideoTextureView(tv)
                    }
                },
                update = { tv ->
                    exoPlayer.setVideoTextureView(tv)
                },
            )
        }

        if (!isPrepared && errorText == null) {
            CircularProgressIndicator(color = Color.White)
        }

        errorText?.let { err ->
            Surface(
                color = Color.Black.copy(alpha = 0.85f),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.padding(24.dp),
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = err,
                        color = Color.White,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Button(onClick = onOpenExternal) {
                        Text("Open with VLC / Gallery")
                    }
                }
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
                                val next = (exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L)
                                exoPlayer.seekTo(next)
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
                                if (exoPlayer.playbackState == Player.STATE_ENDED) {
                                    exoPlayer.seekTo(0L)
                                    exoPlayer.playWhenReady = true
                                } else if (exoPlayer.isPlaying) {
                                    exoPlayer.pause()
                                } else {
                                    exoPlayer.play()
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
                                val maxDur = durationMs.takeIf { it > 0L } ?: Long.MAX_VALUE
                                val next = (exoPlayer.currentPosition + 10_000L).coerceAtMost(maxDur)
                                exoPlayer.seekTo(next)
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

                // Bottom Seekbar + Speed & Mute controls
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f)),
                            ),
                        )
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                ) {
                    val safeMax = durationMs.coerceAtLeast(1L).toFloat()
                    Slider(
                        value = currentPosMs.coerceIn(0L, durationMs.coerceAtLeast(1L)).toFloat(),
                        onValueChange = { pos ->
                            isScrubbing = true
                            currentPosMs = pos.toLong()
                        },
                        onValueChangeFinished = {
                            exoPlayer.seekTo(currentPosMs)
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
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "${formatDurationMs(currentPosMs)} / ${formatDurationMs(durationMs)}",
                            color = Color.White,
                            style = MaterialTheme.typography.labelSmall,
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Surface(
                                onClick = {
                                    playbackSpeed = when (playbackSpeed) {
                                        1f -> 1.5f
                                        1.5f -> 2f
                                        else -> 1f
                                    }
                                },
                                color = Color.White.copy(alpha = 0.16f),
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Text(
                                    text = if (playbackSpeed == 1f) "1x" else "${playbackSpeed}x",
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                )
                            }
                            Surface(
                                onClick = { isMuted = !isMuted },
                                color = Color.White.copy(alpha = 0.16f),
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Text(
                                    text = if (isMuted) "Muted" else "Sound",
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun formatDurationMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val hrs = totalSec / 3600L
    val mins = (totalSec % 3600L) / 60L
    val secs = totalSec % 60L
    return if (hrs > 0L) {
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
        if (entry.isDirectory) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(iconsR.drawable.mozac_ic_folder_24),
                    contentDescription = "Folder",
                    modifier = Modifier.size(38.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        } else if (thumb != null) {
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
    onCropImage: () -> Unit,
    onMoveToFolder: () -> Unit,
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
                if (showCheckbox && !(isPickerMode && entry.isDirectory)) {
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
                        text = if (entry.isDirectory) {
                            if (entry.childCount == 1) "1 item" else "${entry.childCount} items"
                        } else {
                            PrivateVaultStorage.formatSize(entry.sizeBytes)
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    entry.locationLabel?.let { location ->
                        Text(
                            text = location,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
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
                            onCropImage = onCropImage,
                            onMoveToFolder = onMoveToFolder,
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
    onCropImage: () -> Unit,
    onMoveToFolder: () -> Unit,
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
            if (showCheckbox && !(isPickerMode && entry.isDirectory)) {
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
                    text = if (entry.isDirectory) {
                        val countLabel = if (entry.childCount == 1) "1 item" else "${entry.childCount} items"
                        "$countLabel • Folder"
                    } else {
                        "${PrivateVaultStorage.formatSize(entry.sizeBytes)} • $dateLabel"
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                entry.locationLabel?.let { location ->
                    Text(
                        text = location,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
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
                        onCropImage = onCropImage,
                        onMoveToFolder = onMoveToFolder,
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
    onCropImage: () -> Unit,
    onMoveToFolder: () -> Unit,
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
        if (entry.isDirectory) {
            DropdownMenuItem(
                text = { Text("Open Folder") },
                onClick = {
                    onDismiss()
                    onOpenGallery()
                },
            )
            DropdownMenuItem(
                text = { Text("Move to Folder") },
                onClick = {
                    onDismiss()
                    onMoveToFolder()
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
                text = { Text("Delete Folder", color = MaterialTheme.colorScheme.error) },
                onClick = {
                    onDismiss()
                    onDelete()
                },
            )
            return@DropdownMenu
        }
        if (entry.isMedia) {
            DropdownMenuItem(
                text = { Text(if (entry.isVideo) "Play" else "View") },
                onClick = {
                    onDismiss()
                    onOpenGallery()
                },
            )
        } else if (entry.isBrowserPreviewable) {
            DropdownMenuItem(
                text = { Text("Open in Browser Tab") },
                onClick = {
                    onDismiss()
                    onOpenInTab()
                },
            )
        }
        if (entry.isImage) {
            DropdownMenuItem(
                text = { Text("Crop & Rotate") },
                onClick = {
                    onDismiss()
                    onCropImage()
                },
            )
        }
        DropdownMenuItem(
            text = { Text("Move to Folder") },
            onClick = {
                onDismiss()
                onMoveToFolder()
            },
        )
        DropdownMenuItem(
            text = { Text("Move to Device Storage") },
            onClick = {
                onDismiss()
                onSaveToGallery()
            },
        )
        DropdownMenuItem(
            text = { Text("Open With...") },
            onClick = {
                onDismiss()
                onOpenExternal()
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

private enum class CropAspectPreset(val label: String, val ratio: Float?) {
    FREE("Free", null),
    SQUARE("1:1", 1f),
    FOUR_THREE("4:3", 4f / 3f),
    THREE_FOUR("3:4", 3f / 4f),
    SIXTEEN_NINE("16:9", 16f / 9f),
    NINE_SIXTEEN("9:16", 9f / 16f),
}

private enum class CropDragHandle {
    NONE,
    TOP_LEFT,
    TOP_RIGHT,
    BOTTOM_LEFT,
    BOTTOM_RIGHT,
    LEFT,
    TOP,
    RIGHT,
    BOTTOM,
    MOVE,
}

@Composable
private fun VaultImageCropScreen(
    entry: VaultEntry,
    onDismiss: () -> Unit,
    onSaveCrop: (rotationDegrees: Int, normRect: RectF, replaceOriginal: Boolean) -> Unit,
) {
    val density = LocalDensity.current
    var rotationDegrees by remember { mutableIntStateOf(0) }
    var selectedPreset by remember { mutableStateOf(CropAspectPreset.FREE) }
    var normLeft by remember { mutableFloatStateOf(0.08f) }
    var normTop by remember { mutableFloatStateOf(0.08f) }
    var normRight by remember { mutableFloatStateOf(0.92f) }
    var normBottom by remember { mutableFloatStateOf(0.92f) }
    var showSaveChoiceDialog by remember { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }

    val baseBitmap by produceState<Bitmap?>(
        initialValue = null,
        entry.file.absolutePath,
        entry.lastModified,
    ) {
        value = withContext(Dispatchers.IO) {
            VaultBitmapHelper.decodeSampledOrientedImage(entry.file, 1600)
        }
    }

    val displayBitmap = remember(baseBitmap, rotationDegrees) {
        baseBitmap?.let { VaultBitmapHelper.rotateBitmap(it, rotationDegrees) }
    }

    BackHandler {
        if (!isSaving) onDismiss()
    }

    fun applyAspectPreset(preset: CropAspectPreset, bmpW: Int, bmpH: Int) {
        selectedPreset = preset
        val ratio = preset.ratio ?: return
        if (bmpW <= 0 || bmpH <= 0) return

        val cx = ((normLeft + normRight) / 2f) * bmpW
        val cy = ((normTop + normBottom) / 2f) * bmpH
        var w = ((normRight - normLeft) * bmpW).coerceAtLeast(bmpW * 0.2f)
        var h = w / ratio
        if (h > bmpH * 0.9f) {
            h = bmpH * 0.9f
            w = h * ratio
        }
        if (w > bmpW * 0.9f) {
            w = bmpW * 0.9f
            h = w / ratio
        }
        val l = (cx - w / 2f).coerceIn(0f, (bmpW - w).coerceAtLeast(0f))
        val t = (cy - h / 2f).coerceIn(0f, (bmpH - h).coerceAtLeast(0f))
        normLeft = (l / bmpW).coerceIn(0f, 0.92f)
        normTop = (t / bmpH).coerceIn(0f, 0.92f)
        normRight = ((l + w) / bmpW).coerceIn(normLeft + 0.08f, 1f)
        normBottom = ((t + h) / bmpH).coerceIn(normTop + 0.08f, 1f)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        // Crop Top Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = { if (!isSaving) onDismiss() },
            ) {
                Icon(
                    painter = painterResource(iconsR.drawable.mozac_ic_back_24),
                    contentDescription = "Cancel Crop",
                    tint = Color.White,
                )
            }
            Text(
                text = "Crop & Rotate",
                color = Color.White,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = {
                    normLeft = 0.08f
                    normTop = 0.08f
                    normRight = 0.92f
                    normBottom = 0.92f
                    rotationDegrees = 0
                    selectedPreset = CropAspectPreset.FREE
                },
                enabled = !isSaving,
            ) {
                Text("Reset", color = Color.White.copy(alpha = 0.85f))
            }
            TextButton(
                onClick = {
                    rotationDegrees = (rotationDegrees + 90) % 360
                    normLeft = 0.08f
                    normTop = 0.08f
                    normRight = 0.92f
                    normBottom = 0.92f
                },
                enabled = !isSaving && displayBitmap != null,
            ) {
                Text("Rotate 90°", color = Color(0xFF38BDF8))
            }
            IconButton(
                onClick = { showSaveChoiceDialog = true },
                enabled = !isSaving && displayBitmap != null,
            ) {
                Icon(
                    painter = painterResource(iconsR.drawable.mozac_ic_checkmark_24),
                    contentDescription = "Save Crop",
                    tint = Color(0xFF34D399),
                )
            }
        }

        // Interactive Crop Canvas
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(16.dp)
                .onSizeChanged { boxSize = it },
            contentAlignment = Alignment.Center,
        ) {
            val bmp = displayBitmap
            if (bmp == null) {
                CircularProgressIndicator(color = Color.White)
            } else {
                val imageRect = remember(boxSize, bmp.width, bmp.height) {
                    computeFittedImageRect(boxSize, bmp.width, bmp.height)
                }
                val touchHitPx = with(density) { 36.dp.toPx() }
                val minCropPx = with(density) { 48.dp.toPx() }
                var activeHandle by remember { mutableStateOf(CropDragHandle.NONE) }

                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = entry.name,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )

                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(imageRect, selectedPreset, rotationDegrees) {
                            if (imageRect.width <= 1f || imageRect.height <= 1f) return@pointerInput
                            detectDragGestures(
                                onDragStart = { start ->
                                    val cL = imageRect.left + normLeft * imageRect.width
                                    val cT = imageRect.top + normTop * imageRect.height
                                    val cR = imageRect.left + normRight * imageRect.width
                                    val cB = imageRect.top + normBottom * imageRect.height

                                    activeHandle = detectCropHandle(
                                        point = start,
                                        l = cL,
                                        t = cT,
                                        r = cR,
                                        b = cB,
                                        hitRadius = touchHitPx,
                                        allowEdges = selectedPreset.ratio == null,
                                    )
                                },
                                onDragEnd = { activeHandle = CropDragHandle.NONE },
                                onDragCancel = { activeHandle = CropDragHandle.NONE },
                                onDrag = { change, dragAmount ->
                                    if (activeHandle == CropDragHandle.NONE) return@detectDragGestures
                                    change.consume()

                                    var l = imageRect.left + normLeft * imageRect.width
                                    var t = imageRect.top + normTop * imageRect.height
                                    var r = imageRect.left + normRight * imageRect.width
                                    var b = imageRect.top + normBottom * imageRect.height

                                    val iL = imageRect.left
                                    val iT = imageRect.top
                                    val iR = imageRect.right
                                    val iB = imageRect.bottom
                                    val ratio = selectedPreset.ratio

                                    when (activeHandle) {
                                        CropDragHandle.MOVE -> {
                                            val w = r - l
                                            val h = b - t
                                            val newL = (l + dragAmount.x).coerceIn(iL, (iR - w).coerceAtLeast(iL))
                                            val newT = (t + dragAmount.y).coerceIn(iT, (iB - h).coerceAtLeast(iT))
                                            l = newL
                                            t = newT
                                            r = newL + w
                                            b = newT + h
                                        }
                                        CropDragHandle.TOP_LEFT -> {
                                            l = (l + dragAmount.x).coerceIn(iL, r - minCropPx)
                                            t = (t + dragAmount.y).coerceIn(iT, b - minCropPx)
                                            if (ratio != null) {
                                                val maxW = r - iL
                                                val maxH = b - iT
                                                var w = r - l
                                                var h = w / ratio
                                                if (h > maxH) {
                                                    h = maxH
                                                    w = h * ratio
                                                }
                                                if (w > maxW) {
                                                    w = maxW
                                                    h = w / ratio
                                                }
                                                l = r - max(w, minCropPx)
                                                t = b - max(h, minCropPx / ratio)
                                            }
                                        }
                                        CropDragHandle.TOP_RIGHT -> {
                                            r = (r + dragAmount.x).coerceIn(l + minCropPx, iR)
                                            t = (t + dragAmount.y).coerceIn(iT, b - minCropPx)
                                            if (ratio != null) {
                                                val maxW = iR - l
                                                val maxH = b - iT
                                                var w = r - l
                                                var h = w / ratio
                                                if (h > maxH) {
                                                    h = maxH
                                                    w = h * ratio
                                                }
                                                if (w > maxW) {
                                                    w = maxW
                                                    h = w / ratio
                                                }
                                                r = l + max(w, minCropPx)
                                                t = b - max(h, minCropPx / ratio)
                                            }
                                        }
                                        CropDragHandle.BOTTOM_LEFT -> {
                                            l = (l + dragAmount.x).coerceIn(iL, r - minCropPx)
                                            b = (b + dragAmount.y).coerceIn(t + minCropPx, iB)
                                            if (ratio != null) {
                                                val maxW = r - iL
                                                val maxH = iB - t
                                                var w = r - l
                                                var h = w / ratio
                                                if (h > maxH) {
                                                    h = maxH
                                                    w = h * ratio
                                                }
                                                if (w > maxW) {
                                                    w = maxW
                                                    h = w / ratio
                                                }
                                                l = r - max(w, minCropPx)
                                                b = t + max(h, minCropPx / ratio)
                                            }
                                        }
                                        CropDragHandle.BOTTOM_RIGHT -> {
                                            r = (r + dragAmount.x).coerceIn(l + minCropPx, iR)
                                            b = (b + dragAmount.y).coerceIn(t + minCropPx, iB)
                                            if (ratio != null) {
                                                val maxW = iR - l
                                                val maxH = iB - t
                                                var w = r - l
                                                var h = w / ratio
                                                if (h > maxH) {
                                                    h = maxH
                                                    w = h * ratio
                                                }
                                                if (w > maxW) {
                                                    w = maxW
                                                    h = w / ratio
                                                }
                                                r = l + max(w, minCropPx)
                                                b = t + max(h, minCropPx / ratio)
                                            }
                                        }
                                        CropDragHandle.LEFT -> l = (l + dragAmount.x).coerceIn(iL, r - minCropPx)
                                        CropDragHandle.RIGHT -> r = (r + dragAmount.x).coerceIn(l + minCropPx, iR)
                                        CropDragHandle.TOP -> t = (t + dragAmount.y).coerceIn(iT, b - minCropPx)
                                        CropDragHandle.BOTTOM -> b = (b + dragAmount.y).coerceIn(t + minCropPx, iB)
                                        CropDragHandle.NONE -> Unit
                                    }

                                    normLeft = ((l - iL) / imageRect.width).coerceIn(0f, 1f)
                                    normTop = ((t - iT) / imageRect.height).coerceIn(0f, 1f)
                                    normRight = ((r - iL) / imageRect.width).coerceIn(normLeft + 0.02f, 1f)
                                    normBottom = ((b - iT) / imageRect.height).coerceIn(normTop + 0.02f, 1f)
                                },
                            )
                        },
                ) {
                    if (imageRect.width <= 1f || imageRect.height <= 1f) return@Canvas
                    val l = imageRect.left + normLeft * imageRect.width
                    val t = imageRect.top + normTop * imageRect.height
                    val r = imageRect.left + normRight * imageRect.width
                    val b = imageRect.top + normBottom * imageRect.height
                    val cropW = r - l
                    val cropH = b - t

                    // Outer dark scrim framed cleanly using even-odd path
                    val overlayPath = Path().apply {
                        addRect(androidx.compose.ui.geometry.Rect(imageRect.left, imageRect.top, imageRect.right, imageRect.bottom))
                        addRect(androidx.compose.ui.geometry.Rect(l, t, r, b))
                        fillType = androidx.compose.ui.graphics.PathFillType.EvenOdd
                    }
                    drawPath(overlayPath, color = Color.Black.copy(alpha = 0.62f))

                    // Crop rectangle border
                    drawRect(
                        color = Color.White,
                        topLeft = Offset(l, t),
                        size = Size(cropW, cropH),
                        style = Stroke(width = 2.dp.toPx()),
                    )

                    // Rule-of-thirds gridlines
                    val gridColor = Color.White.copy(alpha = 0.35f)
                    val gridStroke = 1.dp.toPx()
                    for (i in 1..2) {
                        val gx = l + (cropW * i / 3f)
                        drawLine(gridColor, Offset(gx, t), Offset(gx, b), strokeWidth = gridStroke)
                        val gy = t + (cropH * i / 3f)
                        drawLine(gridColor, Offset(l, gy), Offset(r, gy), strokeWidth = gridStroke)
                    }

                    // Highlighted cyan corner brackets
                    val cornerColor = Color(0xFF38BDF8)
                    val arm = min(22.dp.toPx(), min(cropW, cropH) / 3f)
                    val cornerStroke = 4.dp.toPx()
                    drawLine(cornerColor, Offset(l, t), Offset(l + arm, t), strokeWidth = cornerStroke, cap = StrokeCap.Round)
                    drawLine(cornerColor, Offset(l, t), Offset(l, t + arm), strokeWidth = cornerStroke, cap = StrokeCap.Round)

                    drawLine(cornerColor, Offset(r - arm, t), Offset(r, t), strokeWidth = cornerStroke, cap = StrokeCap.Round)
                    drawLine(cornerColor, Offset(r, t), Offset(r, t + arm), strokeWidth = cornerStroke, cap = StrokeCap.Round)

                    drawLine(cornerColor, Offset(l, b), Offset(l + arm, b), strokeWidth = cornerStroke, cap = StrokeCap.Round)
                    drawLine(cornerColor, Offset(l, b - arm), Offset(l, b), strokeWidth = cornerStroke, cap = StrokeCap.Round)

                    drawLine(cornerColor, Offset(r - arm, b), Offset(r, b), strokeWidth = cornerStroke, cap = StrokeCap.Round)
                    drawLine(cornerColor, Offset(r, b - arm), Offset(r, b), strokeWidth = cornerStroke, cap = StrokeCap.Round)
                }
            }
        }

        // Aspect Ratio Preset Chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CropAspectPreset.entries.forEach { preset ->
                FilterChip(
                    selected = selectedPreset == preset,
                    onClick = {
                        val bmp = displayBitmap ?: return@FilterChip
                        applyAspectPreset(preset, bmp.width, bmp.height)
                    },
                    label = { Text(preset.label) },
                    colors = FilterChipDefaults.filterChipColors(
                        labelColor = Color.White,
                        selectedLabelColor = Color.Black,
                        selectedContainerColor = Color(0xFF38BDF8),
                    ),
                )
            }
        }
    }

    if (showSaveChoiceDialog) {
        AlertDialog(
            onDismissRequest = { if (!isSaving) showSaveChoiceDialog = false },
            title = { Text("Save Cropped Image") },
            text = {
                Text("Save as a new copy inside your Private Vault or replace the original file?")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showSaveChoiceDialog = false
                        isSaving = true
                        onSaveCrop(
                            rotationDegrees,
                            RectF(normLeft, normTop, normRight, normBottom),
                            false,
                        )
                    },
                ) {
                    Text("Save Copy")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showSaveChoiceDialog = false
                        isSaving = true
                        onSaveCrop(
                            rotationDegrees,
                            RectF(normLeft, normTop, normRight, normBottom),
                            true,
                        )
                    },
                ) {
                    Text("Replace Original")
                }
            },
        )
    }
}

private fun computeFittedImageRect(container: IntSize, imgW: Int, imgH: Int): androidx.compose.ui.geometry.Rect {
    if (container.width <= 0 || container.height <= 0 || imgW <= 0 || imgH <= 0) {
        return androidx.compose.ui.geometry.Rect.Zero
    }
    val cw = container.width.toFloat()
    val ch = container.height.toFloat()
    val scale = min(cw / imgW.toFloat(), ch / imgH.toFloat())
    val drawnW = imgW * scale
    val drawnH = imgH * scale
    val left = (cw - drawnW) / 2f
    val top = (ch - drawnH) / 2f
    return androidx.compose.ui.geometry.Rect(left, top, left + drawnW, top + drawnH)
}

private fun detectCropHandle(
    point: Offset,
    l: Float,
    t: Float,
    r: Float,
    b: Float,
    hitRadius: Float,
    allowEdges: Boolean,
): CropDragHandle {
    fun near(ax: Float, ay: Float): Boolean =
        abs(point.x - ax) <= hitRadius && abs(point.y - ay) <= hitRadius

    return when {
        near(l, t) -> CropDragHandle.TOP_LEFT
        near(r, t) -> CropDragHandle.TOP_RIGHT
        near(l, b) -> CropDragHandle.BOTTOM_LEFT
        near(r, b) -> CropDragHandle.BOTTOM_RIGHT
        allowEdges && abs(point.x - l) <= hitRadius && point.y in t..b -> CropDragHandle.LEFT
        allowEdges && abs(point.x - r) <= hitRadius && point.y in t..b -> CropDragHandle.RIGHT
        allowEdges && abs(point.y - t) <= hitRadius && point.x in l..r -> CropDragHandle.TOP
        allowEdges && abs(point.y - b) <= hitRadius && point.x in l..r -> CropDragHandle.BOTTOM
        point.x in l..r && point.y in t..b -> CropDragHandle.MOVE
        else -> CropDragHandle.NONE
    }
}


private data class VaultTransferProgress(
    val currentFileName: String,
    val fileIndex: Int,
    val fileCount: Int,
    val bytesCopied: Long,
    val totalBytes: Long,
    val keepCopy: Boolean,
)

@Composable
private fun VaultLockGateScreen(
    canUseBiometric: Boolean,
    onTryBiometric: () -> Unit,
    onVerifyPin: (String) -> Boolean,
    onCancel: () -> Unit,
) {
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(canUseBiometric) {
        if (canUseBiometric) onTryBiometric()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0E101A))
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = Color(0xFF181B2B),
            contentColor = Color.White,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    painter = painterResource(iconsR.drawable.mozac_ic_lock_24),
                    contentDescription = null,
                    tint = Color(0xFFC4B5FD),
                    modifier = Modifier.size(44.dp),
                )
                Text(
                    text = "Private Vault Locked",
                    style = MaterialTheme.typography.titleLarge,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                )
                OutlinedTextField(
                    value = pin,
                    onValueChange = {
                        if (it.length <= 8 && it.all(Char::isDigit)) {
                            pin = it
                            error = null
                        }
                    },
                    label = { Text("Enter PIN", color = Color.White.copy(alpha = 0.75f)) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.fillMaxWidth(),
                )
                error?.let {
                    Text(
                        text = it,
                        color = Color(0xFFF87171),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Button(
                    onClick = {
                        if (!onVerifyPin(pin)) {
                            error = "Incorrect PIN"
                            pin = ""
                        }
                    },
                    enabled = pin.length >= 4,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Unlock")
                }
                if (canUseBiometric) {
                    OutlinedButton(
                        onClick = onTryBiometric,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Unlock with Fingerprint", color = Color.White)
                    }
                }
                TextButton(onClick = onCancel) {
                    Text("Cancel", color = Color.White.copy(alpha = 0.75f))
                }
            }
        }
    }
}
