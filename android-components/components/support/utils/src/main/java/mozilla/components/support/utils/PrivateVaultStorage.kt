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
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import java.io.File
import java.io.BufferedOutputStream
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
            if (!tempFile.renameTo(targetFile)) {
                tempFile.copyTo(targetFile, overwrite = true)
                tempFile.delete()
            }
            targetFile
        }.onFailure {
            tempFile.delete()
        }
    }

    fun exportToGalleryOrDownloads(context: Context, file: File): Result<Uri> {
        val appContext = context.applicationContext
        if (!isInsideVault(appContext, file) || !file.exists() || file.isDirectory) {
            return Result.failure(IOException("File not found in Private Vault"))
        }

        val mime = guessMimeType(file)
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
                    put(MediaStore.MediaColumns.DISPLAY_NAME, file.name)
                    put(MediaStore.MediaColumns.MIME_TYPE, mime)
                    put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }

                val itemUri = resolver.insert(collection, values)
                    ?: throw IOException("Failed to create MediaStore entry")

                try {
                    resolver.openOutputStream(itemUri)?.use { out ->
                        file.inputStream().use { input -> input.copyTo(out) }
                    } ?: throw IOException("Failed to open destination stream")

                    values.clear()
                    values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                    resolver.update(itemUri, values, null, null)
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
                val target = allocateUniqueFile(baseDir, file.name)
                file.inputStream().use { input ->
                    FileOutputStream(target).use { out -> input.copyTo(out) }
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
        if (ext.isNotEmpty()) {
            MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)?.let { return it }
        }
        return when (ext) {
            "webp" -> "image/webp"
            "avif" -> "image/avif"
            "svg" -> "image/svg+xml"
            "pdf" -> "application/pdf"
            "html", "htm" -> "text/html"
            "mp4", "m4v" -> "video/mp4"
            "webm" -> "video/webm"
            "mkv" -> "video/x-matroska"
            else -> "application/octet-stream"
        }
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
