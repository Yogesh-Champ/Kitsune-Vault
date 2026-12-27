/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.vault

import java.io.File
import java.util.concurrent.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class VaultOrganizationTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun smartFoldersAreVirtual() {
        val root = temp.newFolder("vault")
        val photo = File(root, "photo.jpg").apply { writeText("photo") }
        val video = File(root, "movie.mp4").apply { writeText("video") }
        val types = VaultOrganization.typeFolders(listOf(photo, video)) {
            if (it == photo) "image/jpeg" else "video/mp4"
        }
        assertEquals(listOf("Images", "Videos"), types.map { it.label })
        val sites = VaultOrganization.websiteFolders(listOf(photo, video), mapOf(photo.absolutePath to "example.org"))
        assertEquals(2, sites.size)
        assertEquals(listOf(photo), sites.single { it.label == "example.org" }.files)
        assertEquals(listOf(video), sites.single { it.label == "Unknown source" }.files)
        assertTrue(photo.exists())
        assertTrue(video.exists())
        assertEquals("example.org", VaultOrganization.website("https://www.EXAMPLE.org/image.jpg?q=1"))
        assertNull(VaultOrganization.website("file:///xyz"))
    }

    @Test fun duplicateScanComparesContentsAndDoesNotDelete() {
        val root = temp.newFolder("files")
        val a = File(root, "a.jpg").apply { writeText("same") }
        val b = File(root, "b.jpg").apply { writeText("same") }
        val c = File(root, "c.jpg").apply { writeText("diff") }
        val d = File(root, "d.jpg").apply { writeText("different size") }
        val groups = VaultOrganization.duplicates(listOf(a, b, c, d))
        assertEquals(1, groups.size)
        assertEquals(setOf(a, b), groups.single().toSet())
        assertTrue(listOf(a, b, c, d).all { it.exists() })
    }

    @Test(expected = CancellationException::class)
    fun duplicateScanCancellationPropagates() {
        val root = temp.newFolder("files")
        val a = File(root, "a").apply { writeText("same") }
        val b = File(root, "b").apply { writeText("same") }
        VaultOrganization.duplicates(listOf(a, b)) { throw CancellationException("stop") }
    }

    @Test fun recycleBinRestoresFileAndDoesNotOverwrite() {
        val root = temp.newFolder("vault")
        val binDir = temp.newFolder("recycle")
        val bin = VaultRecycleBin(root, binDir)
        val sub = File(root, "Pictures").apply { mkdir() }
        val photo = File(sub, "photo.jpg").apply { writeText("original") }
        val entry = bin.trash(photo).getOrThrow()
        assertFalse(photo.exists())
        assertEquals("Pictures/photo.jpg", bin.entries().single().originalPath)
        photo.writeText("new image")
        val restored = bin.restore(entry.id).getOrThrow()
        assertEquals("photo (restored 1).jpg", restored.name)
        assertEquals("original", restored.readText())
        assertEquals("new image", photo.readText())
        assertTrue(bin.entries().isEmpty())
    }

    @Test fun recycleBinRestoresDirectoryAndRejectsOutsideRoot() {
        val root = temp.newFolder("vault")
        val bin = VaultRecycleBin(root, temp.newFolder("recycle"))
        val folder = File(root, "Manga").apply { mkdir() }
        File(folder, "page.png").writeText("page")
        val outside = temp.newFile("outside")
        assertTrue(bin.trash(outside).isFailure)
        assertTrue(outside.exists())
        val entry = bin.trash(folder).getOrThrow()
        assertFalse(folder.exists())
        assertEquals("page", File(bin.restore(entry.id).getOrThrow(), "page.png").readText())
    }

    @Test fun permanentlyDeleteOnlyTheChosenEntry() {
        val root = temp.newFolder("vault")
        val bin = VaultRecycleBin(root, temp.newFolder("recycle"))
        val one = File(root, "one").apply { writeText("1") }
        val two = File(root, "two").apply { writeText("2") }
        val a = bin.trash(one).getOrThrow()
        val b = bin.trash(two).getOrThrow()
        assertTrue(bin.deleteForever("../vault").isFailure)
        bin.deleteForever(a.id).getOrThrow()
        assertEquals(listOf(b.id), bin.entries().map { it.id })
        assertEquals("2", bin.restore(b.id).getOrThrow().readText())
    }
}
