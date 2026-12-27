/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.vault

import java.io.File
import java.io.IOException
import java.net.URI
import java.nio.file.Files
import java.nio.file.LinkOption
import java.security.MessageDigest
import java.util.Locale
import java.util.Properties
import java.util.UUID

/** Smart folders are views over existing vault files. They never move a download. */
internal object VaultOrganization {
    data class Folder(val key: String, val label: String, val files: List<File>)

    fun fileType(mime: String): String = when {
        mime.startsWith("image/") -> "Images"
        mime.startsWith("video/") -> "Videos"
        mime.startsWith("audio/") -> "Audio"
        mime == "application/pdf" || mime.startsWith("text/") ||
            mime.contains("document") || mime.contains("sheet") ||
            mime.contains("presentation") || mime in setOf("application/json", "application/xml") -> "Documents"
        mime == "application/vnd.android.package-archive" -> "APKs"
        mime.contains("zip") || mime.contains("archive") || mime.contains("rar") ||
            mime.contains("compressed") -> "Archives"
        else -> "Other"
    }

    fun website(url: String?): String? = runCatching {
        val uri = URI(url ?: return null)
        if (uri.scheme?.lowercase(Locale.US) !in setOf("http", "https")) return null
        uri.host?.lowercase(Locale.US)?.removePrefix("www.")?.takeIf { it.isNotBlank() }
    }.getOrNull()

    fun typeFolders(files: List<File>, mime: (File) -> String): List<Folder> =
        files.groupBy { fileType(mime(it)) }.toSortedMap().map { (type, contents) ->
            Folder("type:$type", type, contents)
        }

    fun websiteFolders(files: List<File>, sourceByPath: Map<String, String>): List<Folder> =
        files.groupBy { sourceByPath[it.absolutePath] ?: "Unknown source" }.toSortedMap().map { (site, contents) ->
            Folder("site:$site", site, contents)
        }

    /**
     * Only equal-size candidates are read. A SHA-256 digest confirms exact-byte duplicates.
     * A file that changes during hashing is ignored. Nothing is deleted by the scan itself.
     */
    fun duplicates(files: List<File>, checkCancelled: () -> Unit = {}): List<List<File>> {
        val groups = mutableListOf<List<File>>()
        files.filter { it.isFile && !Files.isSymbolicLink(it.toPath()) }
            .distinctBy { it.absolutePath }
            .groupBy { it.length() }
            .filterValues { it.size > 1 }
            .forEach { (_, candidates) ->
                val digests = mutableMapOf<String, MutableList<File>>()
                candidates.forEach { file ->
                    checkCancelled()
                    // Only catch I/O errors; cancellation must propagate to the caller.
                    val hash = try {
                        digest(file, checkCancelled)
                    } catch (_: IOException) {
                        null
                    }
                    if (hash != null) digests.getOrPut(hash) { mutableListOf() }.add(file)
                }
                groups.addAll(digests.values.filter { it.size > 1 })
            }
        return groups.sortedByDescending { group -> group.first().length() * (group.size - 1) }
    }

    private fun digest(file: File, checkCancelled: () -> Unit): String? {
        val size = file.length()
        val modified = file.lastModified()
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(256 * 1024)
        var read = 0L
        file.inputStream().buffered().use { stream ->
            while (true) {
                checkCancelled()
                val count = stream.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
                read += count
            }
        }
        if (!file.isFile || file.length() != size || file.lastModified() != modified || read != size) return null
        return digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }
}

/**
 * Recoverable deletion. The bin lives outside the vault root, so existing gallery, folder,
 * file-picker and summary scans never see deleted files. All moves are within app-private storage.
 * No automatic expiry or deletion; permanent removal requires a separate UI action.
 */
internal class VaultRecycleBin(
    private val vault: File,
    private val bin: File,
) {
    data class Entry(val id: String, val originalPath: String, val deletedAt: Long, val isDirectory: Boolean)

    fun entries(): List<Entry> = synchronized(lock) {
        bin.listFiles().orEmpty().mapNotNull { readEntry(it) }.sortedByDescending { it.deletedAt }
    }

    fun trash(item: File): Result<Entry> = synchronized(lock) {
        runCatching {
            val root = vault.canonicalFile
            val original = item.canonicalFile
            require(original.path.startsWith(root.path + File.separator) && original.exists()) {
                "Item is not inside the vault"
            }
            require(!Files.isSymbolicLink(item.toPath())) { "Cannot trash a symbolic link" }
            val relative = original.relativeTo(root).path
            require(relative.split(File.separatorChar).none { it.startsWith(".") || it.endsWith(".part") }) {
                "Temporary or hidden files cannot be trashed"
            }
            check(bin.isDirectory || bin.mkdirs()) { "Cannot create recycle bin" }
            val id = UUID.randomUUID().toString()
            val holder = File(bin, id)
            check(holder.mkdir()) { "Cannot create recycle bin entry" }
            val payload = File(holder, PAYLOAD)
            val entry = Entry(id, relative, System.currentTimeMillis(), original.isDirectory)
            try {
                val properties = Properties().apply {
                    setProperty("path", relative)
                    setProperty("deletedAt", entry.deletedAt.toString())
                    setProperty("directory", entry.isDirectory.toString())
                }
                File(holder, RECORD).outputStream().use { properties.store(it, null) }
                // Do not copy or delete as a fallback: a failed move leaves the original safe.
                Files.move(original.toPath(), payload.toPath())
                entry
            } catch (error: Exception) {
                // Never delete a payload that may already have moved.
                if (!payload.exists()) {
                    File(holder, RECORD).delete()
                    holder.delete()
                }
                throw error
            }
        }
    }

    fun restore(id: String): Result<File> = synchronized(lock) {
        runCatching {
            val holder = holder(id)
            val entry = readEntry(holder) ?: throw IOException("Recycle bin item not found")
            val root = vault.canonicalFile
            val original = File(root, entry.originalPath).absoluteFile
            require(original.path.startsWith(root.path + File.separator)) { "Invalid restore path" }
            val parent = original.parentFile ?: throw IOException("Invalid restore directory")
            val candidateParent = parent.canonicalFile
            require(candidateParent == root || candidateParent.path.startsWith(root.path + File.separator)) {
                "Invalid restore directory"
            }
            check(parent.isDirectory || parent.mkdirs()) { "Cannot recreate original folder" }
            val verifiedParent = parent.canonicalFile
            require(verifiedParent == root || verifiedParent.path.startsWith(root.path + File.separator)) {
                "Invalid restore directory"
            }
            val target = uniqueName(verifiedParent, original.name, entry.isDirectory)
            Files.move(File(holder, PAYLOAD).toPath(), target.toPath())
            // Payload is now restored. Leftover metadata is deliberately harmless if cleanup fails.
            File(holder, RECORD).delete()
            holder.delete()
            target
        }
    }

    fun deleteForever(id: String): Result<Unit> = synchronized(lock) {
        runCatching {
            val holder = holder(id)
            readEntry(holder) ?: throw IOException("Recycle bin item not found")
            // Files.walk does not follow symbolic links; delete only this verified entry.
            Files.walk(File(holder, PAYLOAD).toPath()).use { paths ->
                paths.sorted(Comparator.reverseOrder()).forEach { Files.delete(it) }
            }
            Files.deleteIfExists(File(holder, RECORD).toPath())
            Files.deleteIfExists(holder.toPath())
            Unit
        }
    }

    private fun holder(id: String): File {
        require(runCatching { UUID.fromString(id).toString() == id }.getOrDefault(false)) { "Invalid recycle bin ID" }
        val root = bin.canonicalFile
        val entry = File(root, id)
        require(!Files.isSymbolicLink(entry.toPath()) && entry.canonicalFile.parentFile == root) { "Invalid recycle bin entry" }
        return entry
    }

    private fun readEntry(candidate: File): Entry? = runCatching {
        val holder = holder(candidate.name)
        val payload = File(holder, PAYLOAD)
        if (!Files.exists(payload.toPath(), LinkOption.NOFOLLOW_LINKS) || Files.isSymbolicLink(payload.toPath())) return null
        val value = Properties().apply { File(holder, RECORD).inputStream().use(::load) }
        val originalPath = value.getProperty("path") ?: return null
        if (File(originalPath).isAbsolute || originalPath.split(File.separatorChar).any { it.isEmpty() || it == "." || it == ".." }) return null
        Entry(holder.name, originalPath, value.getProperty("deletedAt").toLong(), payload.isDirectory)
    }.getOrNull()

    private fun uniqueName(parent: File, name: String, directory: Boolean): File {
        val dot = if (directory) -1 else name.lastIndexOf('.')
        val base = if (dot > 0) name.substring(0, dot) else name
        val extension = if (dot > 0) name.substring(dot) else ""
        var result = File(parent, name)
        var suffix = 1
        while (Files.exists(result.toPath(), LinkOption.NOFOLLOW_LINKS)) {
            result = File(parent, "$base (restored ${suffix++})$extension")
        }
        return result
    }

    companion object {
        private val lock = Any()
        private const val PAYLOAD = "payload"
        private const val RECORD = "entry.properties"
    }
}
