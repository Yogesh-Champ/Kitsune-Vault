/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package mozilla.components.support.utils

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.util.Locale

/**
 * Manages Kitsune Vault's isolated private download vault inside [Context.getFilesDir].
 * Files saved here are hidden from Android's MediaStore and system Gallery unless
 * explicitly exported via [exportToGalleryOrDownloads].
 */
object PrivateVaultStorage {

    const val VAULT_DIR_NAME = "vault_downloads"
    const val ACTION_PICK_VAULT_FILE_SUFFIX = ".ACTION_PICK_VAULT_FILE"
    const val EXTRA_MIME_TYPES = "org.mozilla.fenix.vault.EXTRA_MIME_TYPES"
    private const val FILE_PROVIDER_EXTENSION = ".feature.downloads.fileprovider"

    @Volatile
    private var cachedVaultPath: String? = null

    fun init(context: Context) {
        getVaultDir(context.applicationContext)
    }

    fun getVaultDir(context: Context): File {
        val dir = File(context.applicationContext.filesDir, VAULT_DIR_NAME)
        if (!dir.exists()) {
            dir.mkdirs()
        }
        val nomedia = File(dir, ".nomedia")
        if (!nomedia.exists()) {
            runCatching { nomedia.createNewFile() }
        }
        cachedVaultPath = dir.absolutePath
        return dir
    }

    fun getVaultDirPath(context: Context): String = getVaultDir(context).absolutePath

    fun getCachedVaultDirPathOrFallback(fallback: String): String = cachedVaultPath ?: fallback

    fun isVaultDirectory(context: Context, directoryPath: String?): Boolean {
        if (directoryPath.isNullOrBlank()) return false
        if (directoryPath.startsWith("content://")) return false
        val vaultDir = getVaultDir(context)
        return runCatching {
            val targetCanonical = File(directoryPath).canonicalPath
            val rootCanonical = vaultDir.canonicalPath
            targetCanonical == rootCanonical || targetCanonical.startsWith(rootCanonical + File.separator)
        }.getOrElse {
            directoryPath.trimEnd('/') == vaultDir.absolutePath.trimEnd('/')
        }
    }

    fun getFileProviderUri(context: Context, file: File): Uri {
        return FileProvider.getUriForFile(
            context.applicationContext,
            context.packageName + FILE_PROVIDER_EXTENSION,
            file,
        )
    }

    fun listVaultFiles(context: Context, mimeFilter: Array<String>? = null): List<File> {
        val dir = getVaultDir(context)
        return dir.walkTopDown()
            .filter { it.isFile && !it.name.startsWith(".") && !it.name.endsWith(".part") }
            .filter { matchesMimeFilter(guessMimeType(it), mimeFilter) }
            .sortedByDescending { it.lastModified() }
            .toList()
    }

    fun listDirectoryItems(
        context: Context,
        directory: File,
        mimeFilter: Array<String>? = null,
    ): List<File> {
        val appContext = context.applicationContext
        val rootDir = getVaultDir(appContext)
        val targetDir = if (isInsideOrRootVault(appContext, directory) && directory.isDirectory) {
            directory
        } else {
            rootDir
        }
        val entries = targetDir.listFiles() ?: return emptyList()
        val folders = entries
            .filter { it.isDirectory && !it.name.startsWith(".") }
            .sortedBy { it.name.lowercase(Locale.US) }
        val files = entries
            .filter { it.isFile && !it.name.startsWith(".") && !it.name.endsWith(".part") }
            .filter { matchesMimeFilter(guessMimeType(it), mimeFilter) }
            .sortedByDescending { it.lastModified() }
        return folders + files
    }

    fun listAllFolders(context: Context): List<File> {
        val root = getVaultDir(context.applicationContext)
        val subdirs = root.walkTopDown()
            .filter { it.isDirectory && !it.name.startsWith(".") && it.canonicalPath != root.canonicalPath }
            .sortedBy { it.relativeTo(root).path.lowercase(Locale.US) }
            .toList()
        return listOf(root) + subdirs
    }

    fun createVaultFolder(context: Context, parentDir: File, folderNameInput: String): Result<File> {
        val appContext = context.applicationContext
        val root = getVaultDir(appContext)
        val targetParent = if (isInsideOrRootVault(appContext, parentDir) && parentDir.isDirectory) {
            parentDir
        } else {
            root
        }
        val cleanName = sanitizeFileName(folderNameInput)
        if (cleanName.isBlank()) {
            return Result.failure(IllegalArgumentException("Folder name cannot be empty"))
        }
        val newFolder = File(targetParent, cleanName)
        if (newFolder.exists()) {
            return Result.failure(IOException("A folder or file named \"$cleanName\" already exists"))
        }
        return if (newFolder.mkdir()) {
            val nomedia = File(newFolder, ".nomedia")
            if (!nomedia.exists()) {
                runCatching { nomedia.createNewFile() }
            }
            Result.success(newFolder)
        } else {
            Result.failure(IOException("Unable to create folder"))
        }
    }

    fun moveVaultItem(context: Context, item: File, targetDir: File): Result<File> {
        val appContext = context.applicationContext
        if (!isInsideVault(appContext, item) || !item.exists()) {
            return Result.failure(IOException("Item not found in Private Vault"))
        }
        if (!isInsideOrRootVault(appContext, targetDir) || !targetDir.isDirectory) {
            return Result.failure(IOException("Invalid destination folder"))
        }
        val itemCanonical = runCatching { item.canonicalPath }.getOrNull()
        val targetCanonical = runCatching { targetDir.canonicalPath }.getOrNull()
        if (itemCanonical == null || targetCanonical == null) {
            return Result.failure(IOException("Unable to resolve vault path"))
        }
        if (item.isDirectory &&
            (targetCanonical == itemCanonical || targetCanonical.startsWith(itemCanonical + File.separator))
        ) {
            return Result.failure(IllegalArgumentException("Cannot move a folder into itself"))
        }
        if (item.parentFile?.canonicalPath == targetCanonical) {
            return Result.success(item)
        }
        val dest = allocateUniqueFile(targetDir, item.name)
        if (item.renameTo(dest)) {
            return Result.success(dest)
        }
        return runCatching {
            if (item.isDirectory) {
                item.copyRecursively(dest, overwrite = false)
                item.deleteRecursively()
            } else {
                item.copyTo(dest, overwrite = false)
                item.delete()
            }
            dest
        }
    }

    fun importUriToVault(
        context: Context,
        sourceUri: Uri,
        targetDir: File = getVaultDir(context.applicationContext),
    ): Result<File> {
        val appContext = context.applicationContext
        val resolver = appContext.contentResolver
        val rootDir = getVaultDir(appContext)
        val destDir = if (isInsideOrRootVault(appContext, targetDir) && targetDir.isDirectory) {
            targetDir
        } else {
            rootDir
        }

        val mimeType = resolver.getType(sourceUri)
        val displayName = resolveDisplayName(appContext, sourceUri, mimeType)
        val targetFile = allocateUniqueFile(destDir, displayName)
        val tempFile = File(destDir, "${targetFile.name}.part")

        return runCatching {
            val input = resolver.openInputStream(sourceUri)
                ?: throw IOException("Unable to open selected file")
            input.use { stream ->
                BufferedOutputStream(FileOutputStream(tempFile), 512 * 1024).use { out ->
                    stream.copyTo(out, 256 * 1024)
                    out.flush()
                }
            }
            val resolvedTarget = normalizeExtensionFromContent(destDir, targetFile, tempFile)
            if (!tempFile.renameTo(resolvedTarget)) {
                tempFile.copyTo(resolvedTarget, overwrite = true)
                tempFile.delete()
            }
            resolvedTarget
        }.onFailure {
            tempFile.delete()
        }
    }

    fun getDeviceFreeSpaceBytes(): Long {
        return runCatching {
            val stat = StatFs(Environment.getExternalStorageDirectory().path)
            stat.availableBytes
        }.getOrDefault(-1L)
    }

    fun exportToGalleryOrDownloads(context: Context, file: File): Result<Uri> =
        moveToGalleryOrDownloads(context = context, file = file, keepCopy = true)

    @Suppress("NestedBlockDepth", "ReturnCount")
    fun moveToGalleryOrDownloads(
        context: Context,
        file: File,
        keepCopy: Boolean = false,
        onProgress: (Long, Long) -> Unit = { _, _ -> },
        shouldCancel: () -> Boolean = { false },
    ): Result<Uri> {
        val appContext = context.applicationContext
        if (!isInsideVault(appContext, file) || !file.exists() || file.isDirectory) {
            return Result.failure(IOException("File not found in Private Vault"))
        }

        val totalBytes = file.length()
        val freeBytes = getDeviceFreeSpaceBytes()
        if (freeBytes in 1L until totalBytes) {
            return Result.failure(
                IOException(
                    "Not enough free space (need ${formatSize(totalBytes)}, available ${formatSize(freeBytes)})",
                ),
            )
        }

        val mime = guessMimeType(file)
        val exportName = buildNameWithMimeExtension(file.name, mime)
        val isImage = mime.startsWith("image/")
        val isVideo = mime.startsWith("video/")

        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val resolver = appContext.contentResolver
                val (collection, relativePath) = when {
                    isImage ->
                        MediaStore.Images.Media.EXTERNAL_CONTENT_URI to
                            "${Environment.DIRECTORY_PICTURES}/KitsuneVault"
                    isVideo ->
                        MediaStore.Video.Media.EXTERNAL_CONTENT_URI to
                            "${Environment.DIRECTORY_MOVIES}/KitsuneVault"
                    else ->
                        MediaStore.Downloads.EXTERNAL_CONTENT_URI to
                            Environment.DIRECTORY_DOWNLOADS
                }

                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, exportName)
                    put(MediaStore.MediaColumns.MIME_TYPE, mime)
                    put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }

                val itemUri = resolver.insert(collection, values)
                    ?: throw IOException("Failed to create MediaStore entry")

                try {
                    var copied = 0L
                    resolver.openOutputStream(itemUri)?.use { out ->
                        BufferedOutputStream(out, 1024 * 1024).use { bufOut ->
                            FileInputStream(file).use { input ->
                                val buf = ByteArray(1024 * 1024)
                                while (true) {
                                    if (shouldCancel()) throw IOException("Transfer canceled")
                                    val n = input.read(buf)
                                    if (n == -1) break
                                    bufOut.write(buf, 0, n)
                                    copied += n
                                    onProgress(copied, totalBytes)
                                }
                                bufOut.flush()
                            }
                        }
                    } ?: throw IOException("Failed to open destination stream")

                    if (totalBytes > 0L && copied != totalBytes) {
                        throw IOException("Incomplete transfer ($copied / $totalBytes bytes)")
                    }
                    values.clear()
                    values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                    resolver.update(itemUri, values, null, null)
                    if (!keepCopy) {
                        file.delete()
                    }
                    itemUri
                } catch (t: Throwable) {
                    resolver.delete(itemUri, null, null)
                    throw t
                }
            } else {
                @Suppress("DEPRECATION")
                val baseDir = when {
                    isImage -> File(
                        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
                        "KitsuneVault",
                    )
                    isVideo -> File(
                        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES),
                        "KitsuneVault",
                    )
                    else -> Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                }
                if (!baseDir.exists()) baseDir.mkdirs()
                val target = allocateUniqueFile(baseDir, exportName)
                var copied = 0L
                try {
                    BufferedOutputStream(FileOutputStream(target), 1024 * 1024).use { bufOut ->
                        FileInputStream(file).use { input ->
                            val buf = ByteArray(1024 * 1024)
                            while (true) {
                                if (shouldCancel()) throw IOException("Transfer canceled")
                                val n = input.read(buf)
                                if (n == -1) break
                                bufOut.write(buf, 0, n)
                                copied += n
                                onProgress(copied, totalBytes)
                            }
                            bufOut.flush()
                        }
                    }
                    if (totalBytes > 0L && copied != totalBytes) {
                        throw IOException("Incomplete transfer ($copied / $totalBytes bytes)")
                    }
                } catch (t: Throwable) {
                    target.delete()
                    throw t
                }
                if (!keepCopy) {
                    file.delete()
                }
                MediaScannerConnection.scanFile(
                    appContext,
                    arrayOf(target.absolutePath),
                    arrayOf(mime),
                    null,
                )
                Uri.fromFile(target)
            }
        }
    }

    fun renameVaultFile(context: Context, file: File, newNameInput: String): Result<File> {
        val appContext = context.applicationContext
        if (!isInsideVault(appContext, file) || !file.exists()) {
            return Result.failure(IOException("Item not found in Private Vault"))
        }
        val clean = sanitizeFileName(newNameInput)
        if (clean.isBlank()) {
            return Result.failure(IllegalArgumentException("Name cannot be empty"))
        }
        val finalName = if (file.isDirectory) {
            clean
        } else {
            val oldExt = file.extension
            if (clean.contains('.') || oldExt.isBlank()) clean else "$clean.$oldExt"
        }
        if (finalName == file.name) return Result.success(file)
        val parentDir = file.parentFile ?: getVaultDir(appContext)
        val target = if (file.isDirectory) {
            val candidate = File(parentDir, finalName)
            if (candidate.exists()) {
                return Result.failure(IOException("A folder or file named \"$finalName\" already exists"))
            }
            candidate
        } else {
            allocateUniqueFile(parentDir, finalName)
        }
        return if (file.renameTo(target)) {
            Result.success(target)
        } else {
            Result.failure(IOException("Unable to rename item"))
        }
    }

    fun deleteVaultFile(context: Context, file: File): Boolean {
        if (!isInsideVault(context.applicationContext, file)) return false
        return if (file.isDirectory) file.deleteRecursively() else file.delete()
    }

    fun guessMimeType(file: File): String {
        if (file.isDirectory) return "inode/directory"
        val ext = file.extension.lowercase(Locale.US)
        val explicitMime = when (ext) {
            "jpg", "jpeg", "jpe", "jfif" -> "image/jpeg"
            "png", "apng" -> "image/png"
            "webp" -> "image/webp"
            "gif" -> "image/gif"
            "bmp", "dib" -> "image/bmp"
            "heic", "heif", "hif" -> "image/heic"
            "avif" -> "image/avif"
            "jxl" -> "image/jxl"
            "ico" -> "image/x-icon"
            "svg" -> "image/svg+xml"
            "mp4", "m4v", "f4v" -> "video/mp4"
            "mov", "qt" -> "video/quicktime"
            "webm" -> "video/webm"
            "mkv" -> "video/x-matroska"
            "avi" -> "video/x-msvideo"
            "3gp", "3gpp", "3g2" -> "video/3gpp"
            "ts", "m2ts", "mts" -> "video/mp2t"
            "flv" -> "video/x-flv"
            "wmv", "asf" -> "video/x-ms-wmv"
            "mpg", "mpeg", "mpe" -> "video/mpeg"
            "ogv" -> "video/ogg"
            "mp3" -> "audio/mpeg"
            "m4a", "aac" -> "audio/mp4"
            "wav" -> "audio/wav"
            "ogg", "opus" -> "audio/ogg"
            "flac" -> "audio/flac"
            "pdf" -> "application/pdf"
            "html", "htm" -> "text/html"
            "txt", "log", "csv" -> "text/plain"
            "json" -> "application/json"
            "xml" -> "application/xml"
            else -> null
        }
        if (explicitMime != null) return explicitMime

        if (ext.isNotEmpty() && ext !in GENERIC_BINARY_EXTENSIONS) {
            val mapped = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
            if (!mapped.isNullOrBlank() && mapped != "application/octet-stream") {
                return mapped
            }
        }

        return sniffMagicMimeType(file) ?: "application/octet-stream"
    }

    private val GENERIC_BINARY_EXTENSIONS = setOf(
        "bin", "dat", "tmp", "part", "download", "file", "raw", "octet-stream", "unknown",
    )

    private val RECOGNIZED_EXTENSIONS = setOf(
        "jpg", "jpeg", "jpe", "jfif", "png", "apng", "webp", "gif", "bmp", "dib",
        "heic", "heif", "hif", "avif", "jxl", "ico", "svg",
        "mp4", "m4v", "f4v", "mov", "qt", "webm", "mkv", "avi", "3gp", "3gpp",
        "3g2", "ts", "m2ts", "mts", "flv", "wmv", "asf", "mpg", "mpeg", "mpe", "ogv",
        "mp3", "m4a", "aac", "wav", "ogg", "opus", "flac",
        "pdf", "txt", "log", "csv", "json", "xml", "html", "htm",
        "doc", "docx", "xls", "xlsx", "ppt", "pptx", "zip", "rar", "7z", "tar", "gz", "apk",
    )

    fun hasRecognizedExtension(fileName: String): Boolean {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.US)
        return ext.isNotEmpty() && ext !in GENERIC_BINARY_EXTENSIONS &&
            (ext in RECOGNIZED_EXTENSIONS || MimeTypeMap.getSingleton().hasExtension(ext))
    }

    fun resolveVaultTargetFile(
        targetDir: File,
        desiredName: String,
        contentFile: File,
        expectedContentType: String? = null,
        responseContentType: String? = null,
        contentDisposition: String? = null,
    ): File {
        val cleanDesired = sanitizeFileName(desiredName.ifBlank { "download_${System.currentTimeMillis()}" })
        if (hasRecognizedExtension(cleanDesired)) {
            return allocateUniqueFile(targetDir, cleanDesired)
        }

        val dispExt = extractExtensionFromDisposition(contentDisposition)
        if (!dispExt.isNullOrBlank()) {
            val base = stripGenericExtension(cleanDesired)
            return allocateUniqueFile(targetDir, "$base.$dispExt")
        }

        val sniffedMime = sniffMagicMimeType(contentFile)
        val cleanRespMime = cleanMime(responseContentType)
        val cleanExpectedMime = cleanMime(expectedContentType)
        val resolvedMime = sniffedMime
            ?: cleanRespMime?.takeIf { it != "application/octet-stream" }
            ?: cleanExpectedMime?.takeIf { it != "application/octet-stream" }

        val inferredExt = extensionForMimeType(resolvedMime)
        if (inferredExt.isNullOrBlank()) {
            return allocateUniqueFile(targetDir, cleanDesired)
        }
        val base = stripGenericExtension(cleanDesired)
        return allocateUniqueFile(targetDir, "$base.$inferredExt")
    }

    private fun buildNameWithMimeExtension(name: String, mime: String): String {
        if (hasRecognizedExtension(name)) return name
        val ext = extensionForMimeType(mime) ?: return name
        val base = stripGenericExtension(name)
        return "$base.$ext"
    }

    private fun stripGenericExtension(name: String): String {
        val dot = name.lastIndexOf('.')
        if (dot <= 0) return name
        val ext = name.substring(dot + 1).lowercase(Locale.US)
        return if (ext in GENERIC_BINARY_EXTENSIONS || ext.contains(':')) {
            name.substring(0, dot).ifBlank { name }
        } else {
            name
        }
    }

    private fun cleanMime(raw: String?): String? {
        val stripped = raw?.substringBefore(';')?.trim()?.lowercase(Locale.US)
        return stripped?.takeIf { it.isNotBlank() && it != "binary/octet-stream" && it != "application/unknown" }
    }

    private fun extractExtensionFromDisposition(contentDisposition: String?): String? {
        if (contentDisposition.isNullOrBlank()) return null
        val match = Regex("""filename[*]?=(?:UTF-8''|")?([^";\r\n]+)""", RegexOption.IGNORE_CASE)
            .find(contentDisposition) ?: return null
        val rawName = Uri.decode(match.groupValues[1].trim().trim('"'))
        val ext = rawName.substringAfterLast('.', "").lowercase(Locale.US)
        return ext.takeIf { it.isNotEmpty() && hasRecognizedExtension("a.$it") }
    }

    private fun extensionForMimeType(mime: String?): String? {
        val clean = cleanMime(mime) ?: return null
        return when (clean) {
            "image/jpeg", "image/jpg" -> "jpg"
            "image/png" -> "png"
            "image/webp" -> "webp"
            "image/gif" -> "gif"
            "image/bmp", "image/x-ms-bmp" -> "bmp"
            "image/heic", "image/heif" -> "heic"
            "image/avif" -> "avif"
            "image/svg+xml" -> "svg"
            "video/mp4" -> "mp4"
            "video/webm" -> "webm"
            "video/x-matroska", "video/mkv" -> "mkv"
            "video/quicktime" -> "mov"
            "video/x-msvideo" -> "avi"
            "video/3gpp", "video/3gpp2" -> "3gp"
            "video/mp2t" -> "ts"
            "video/x-flv" -> "flv"
            "video/x-ms-wmv" -> "wmv"
            "video/mpeg" -> "mpg"
            "video/ogg" -> "ogv"
            "audio/mpeg" -> "mp3"
            "audio/mp4" -> "m4a"
            "audio/wav", "audio/x-wav" -> "wav"
            "audio/ogg" -> "ogg"
            "audio/flac" -> "flac"
            "application/pdf" -> "pdf"
            "application/zip" -> "zip"
            else -> MimeTypeMap.getSingleton().getExtensionFromMimeType(clean)
        }
    }

    private fun normalizeExtensionFromContent(destDir: File, targetFile: File, tempFile: File): File {
        if (hasRecognizedExtension(targetFile.name)) return targetFile
        return resolveVaultTargetFile(
            targetDir = destDir,
            desiredName = targetFile.name,
            contentFile = tempFile,
        )
    }

    private fun sniffMagicMimeType(file: File): String? {
        if (!file.isFile || file.length() < 4L) return null
        val buf = ByteArray(384)
        val read = runCatching {
            FileInputStream(file).use { input -> input.read(buf) }
        }.getOrDefault(0)
        if (read < 4) return null

        val b0 = buf[0].toInt() and 0xFF
        val b1 = buf[1].toInt() and 0xFF
        val b2 = buf[2].toInt() and 0xFF
        val b3 = buf[3].toInt() and 0xFF

        if (b0 == 0xFF && b1 == 0xD8 && b2 == 0xFF) return "image/jpeg"
        if (read >= 8 && b0 == 0x89 && b1 == 0x50 && b2 == 0x4E && b3 == 0x47 &&
            (buf[4].toInt() and 0xFF) == 0x0D && (buf[5].toInt() and 0xFF) == 0x0A
        ) return "image/png"
        if (b0 == 0x47 && b1 == 0x49 && b2 == 0x46 && b3 == 0x38) return "image/gif"
        if (b0 == 0x42 && b1 == 0x4D) return "image/bmp"

        if (read >= 12 && b0 == 0x52 && b1 == 0x49 && b2 == 0x46 && b3 == 0x46) {
            val tag = String(buf, 8, 4, Charsets.US_ASCII)
            if (tag == "WEBP") return "image/webp"
            if (tag == "AVI ") return "video/x-msvideo"
        }

        if (b0 == 0x1A && b1 == 0x45 && b2 == 0xDF && b3 == 0xA3) {
            val headerStr = String(buf, 0, minOf(read, 96), Charsets.ISO_8859_1).lowercase(Locale.US)
            return if (headerStr.contains("webm")) "video/webm" else "video/x-matroska"
        }

        if (read >= 12 &&
            buf[4] == 'f'.code.toByte() && buf[5] == 't'.code.toByte() &&
            buf[6] == 'y'.code.toByte() && buf[7] == 'p'.code.toByte()
        ) {
            val majorBrand = String(buf, 8, 4, Charsets.US_ASCII).lowercase(Locale.US)
            val allBrands = String(buf, 8, minOf(read - 8, 56), Charsets.US_ASCII).lowercase(Locale.US)
            return when {
                majorBrand == "avif" || majorBrand == "avis" || allBrands.contains("avif") -> "image/avif"
                majorBrand in setOf("heic", "heix", "hevc", "hevx", "mif1", "msf1", "heim", "heis") -> "image/heic"
                majorBrand == "qt  " -> "video/quicktime"
                majorBrand.startsWith("3gp") || majorBrand.startsWith("3g2") -> "video/3gpp"
                majorBrand == "m4a " -> "audio/mp4"
                else -> "video/mp4"
            }
        }

        if (b0 == 0x46 && b1 == 0x4C && b2 == 0x56 && b3 == 0x01) return "video/x-flv"
        if (read >= 8 && b0 == 0x30 && b1 == 0x26 && b2 == 0xB2 && b3 == 0x75) return "video/x-ms-wmv"
        if (b0 == 0x00 && b1 == 0x00 && b2 == 0x01 && (b3 == 0xBA || b3 == 0xB3)) return "video/mpeg"
        if (read >= 189 && b0 == 0x47 && (buf[188].toInt() and 0xFF) == 0x47) return "video/mp2t"
        if (b0 == 0x4F && b1 == 0x67 && b2 == 0x67 && b3 == 0x53) {
            val headStr = String(buf, 0, minOf(read, 96), Charsets.ISO_8859_1).lowercase(Locale.US)
            return if (headStr.contains("theora")) "video/ogg" else "audio/ogg"
        }
        if (b0 == 0x52 && b1 == 0x49 && b2 == 0x46 && b3 == 0x46 && read >= 12 &&
            String(buf, 8, 4, Charsets.US_ASCII) == "WAVE"
        ) return "audio/wav"
        if (b0 == 0x66 && b1 == 0x4C && b2 == 0x61 && b3 == 0x43) return "audio/flac"
        if ((b0 == 0x49 && b1 == 0x44 && b2 == 0x33) || (b0 == 0xFF && (b1 and 0xE0) == 0xE0)) return "audio/mpeg"
        if (read >= 5 && String(buf, 0, 5, Charsets.US_ASCII) == "%PDF-") return "application/pdf"
        if (b0 == 0x50 && b1 == 0x4B && b2 == 0x03 && b3 == 0x04) return "application/zip"
        val textHead = String(buf, 0, minOf(read, 64), Charsets.UTF_8).trimStart().lowercase(Locale.US)
        if (textHead.startsWith("<svg") || (textHead.startsWith("<?xml") && textHead.contains("<svg"))) {
            return "image/svg+xml"
        }
        return null
    }

    fun formatSize(bytes: Long): String {
        if (bytes < 1024L) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
        val gb = mb / 1024.0
        return String.format(Locale.US, "%.2f GB", gb)
    }

    private fun isInsideVault(context: Context, file: File): Boolean {
        val vaultCanonical = runCatching { getVaultDir(context).canonicalPath }.getOrNull() ?: return false
        val fileCanonical = runCatching { file.canonicalPath }.getOrNull() ?: return false
        return fileCanonical.startsWith(vaultCanonical + File.separator)
    }

    private fun isInsideOrRootVault(context: Context, dir: File): Boolean {
        val vaultCanonical = runCatching { getVaultDir(context).canonicalPath }.getOrNull() ?: return false
        val dirCanonical = runCatching { dir.canonicalPath }.getOrNull() ?: return false
        return dirCanonical == vaultCanonical || dirCanonical.startsWith(vaultCanonical + File.separator)
    }

    private fun resolveDisplayName(context: Context, uri: Uri, mimeType: String?): String {
        var name: String? = null
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) name = c.getString(idx)
            }
        }
        var clean = sanitizeFileName(
            name ?: uri.lastPathSegment?.substringAfterLast('/') ?: "vault_${System.currentTimeMillis()}",
        )
        if (clean.isBlank()) {
            clean = "vault_${System.currentTimeMillis()}"
        }
        if (!clean.contains('.') && !mimeType.isNullOrBlank()) {
            val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mimeType)
            if (!ext.isNullOrBlank()) {
                clean = "$clean.$ext"
            }
        }
        return clean
    }

    private fun sanitizeFileName(raw: String): String {
        return raw.replace(Regex("[\\\\/:*?\"<>|\r\n]"), "_").trim('.', ' ').take(120)
    }

    private fun allocateUniqueFile(dir: File, desiredName: String): File {
        var candidate = File(dir, desiredName)
        if (!candidate.exists()) return candidate
        val dot = desiredName.lastIndexOf('.')
        val base = if (dot > 0) desiredName.substring(0, dot) else desiredName
        val ext = if (dot > 0) desiredName.substring(dot) else ""
        var index = 1
        while (candidate.exists()) {
            candidate = File(dir, "$base ($index)$ext")
            index++
        }
        return candidate
    }

    private fun matchesMimeFilter(fileMime: String, filters: Array<String>?): Boolean {
        if (filters.isNullOrEmpty()) return true
        if (filters.any { it == "*/*" || it.isBlank() }) return true
        return filters.any { raw ->
            val filter = raw.trim().lowercase(Locale.US)
            when {
                filter == "*/*" -> true
                filter.endsWith("/*") -> fileMime.startsWith(filter.removeSuffix("*"), ignoreCase = true)
                filter.startsWith(".") -> {
                    val mapped = MimeTypeMap.getSingleton().getMimeTypeFromExtension(filter.removePrefix("."))
                    mapped != null && fileMime.equals(mapped, ignoreCase = true)
                }
                else -> fileMime.equals(filter, ignoreCase = true)
            }
        }
    }
}
