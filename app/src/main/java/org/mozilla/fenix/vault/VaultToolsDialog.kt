/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.vault

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import mozilla.components.support.utils.PrivateVaultStorage

internal enum class VaultTool { SMART_FOLDERS, DUPLICATES, RECYCLE_BIN }

internal data class VaultSmartView(
    val key: String,
    val label: String,
    val duplicatePaths: Set<String> = emptySet(),
)

@Composable
internal fun VaultToolsDialog(
    tool: VaultTool,
    files: List<File>,
    sourceByPath: Map<String, String>,
    bin: VaultRecycleBin,
    onSelect: (VaultSmartView) -> Unit,
    onChanged: (File) -> Unit,
    onStatus: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    when (tool) {
        VaultTool.SMART_FOLDERS -> {
            var byWebsite by remember { mutableStateOf(false) }
            val groups by produceState<List<VaultOrganization.Folder>?>(null, files, byWebsite, sourceByPath) {
                value = null
                value = withContext(Dispatchers.IO) {
                    if (byWebsite) VaultOrganization.websiteFolders(files, sourceByPath)
                    else VaultOrganization.typeFolders(files, PrivateVaultStorage::guessMimeType)
                }
            }
            AlertDialog(
                onDismissRequest = onDismiss,
                title = { Text("Smart folders") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Browse all Vault downloads without moving any files.")
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { byWebsite = false }, enabled = byWebsite) { Text("File type") }
                            OutlinedButton(onClick = { byWebsite = true }, enabled = !byWebsite) { Text("Website") }
                        }
                        val folders = groups
                        if (folders == null) {
                            CircularProgressIndicator()
                        } else if (folders.isEmpty()) {
                            Text("No files to organize yet.")
                        } else {
                            LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                                items(folders, key = { it.key }) { folder ->
                                    Column(
                                        modifier = Modifier.fillMaxWidth().clickable {
                                            onSelect(VaultSmartView(folder.key, folder.label))
                                        }.padding(vertical = 12.dp),
                                    ) {
                                        Text(folder.label, style = MaterialTheme.typography.titleMedium)
                                        Text("${folder.files.size} files", style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
            )
        }

        VaultTool.DUPLICATES -> {
            val groups by produceState<List<List<File>>?>(null, files) {
                value = null
                value = withContext(Dispatchers.IO) {
                    VaultOrganization.duplicates(files) { ensureActive() }
                }
            }
            AlertDialog(
                onDismissRequest = onDismiss,
                title = { Text("Find duplicates") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Exact copies only. Nothing is removed automatically.")
                        val result = groups
                        if (result == null) {
                            CircularProgressIndicator()
                            Text("Comparing file contents…")
                        } else if (result.isEmpty()) {
                            Text("No exact duplicates found.")
                        } else {
                            LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                                items(result) { group ->
                                    Column(
                                        modifier = Modifier.fillMaxWidth().clickable {
                                            onSelect(
                                                VaultSmartView(
                                                    key = "duplicates",
                                                    label = "Duplicate files",
                                                    duplicatePaths = group.map { it.absolutePath }.toSet(),
                                                ),
                                            )
                                        }.padding(vertical = 12.dp),
                                    ) {
                                        Text("${group.size} identical files", style = MaterialTheme.typography.titleMedium)
                                        Text(group.take(3).joinToString("\n") { it.name }, style = MaterialTheme.typography.bodySmall)
                                        Text(
                                            "Potential space saving: " +
                                                PrivateVaultStorage.formatSize(group.first().length() * (group.size - 1)),
                                            style = MaterialTheme.typography.bodySmall,
                                        )
                                    }
                                }
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
            )
        }

        VaultTool.RECYCLE_BIN -> {
            val scope = rememberCoroutineScope()
            var entries by remember { mutableStateOf<List<VaultRecycleBin.Entry>?>(null) }
            var revision by remember { mutableIntStateOf(0) }
            var busy by remember { mutableStateOf(false) }
            var confirmDelete by remember { mutableStateOf<VaultRecycleBin.Entry?>(null) }
            LaunchedEffect(bin, revision) {
                entries = withContext(Dispatchers.IO) { bin.entries() }
            }
            AlertDialog(
                onDismissRequest = { if (!busy) onDismiss() },
                title = { Text("Recycle bin") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Deleted items stay private until you restore or permanently delete them.")
                        val result = entries
                        if (result == null || busy) {
                            CircularProgressIndicator()
                        }
                        if (result != null && result.isEmpty()) {
                            Text("Recycle bin is empty.")
                        } else if (result != null) {
                            LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                                items(result, key = { it.id }) { entry ->
                                    Column(modifier = Modifier.padding(vertical = 8.dp)) {
                                        Text(entry.originalPath, style = MaterialTheme.typography.bodyMedium)
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            TextButton(
                                                enabled = !busy,
                                                onClick = {
                                                    busy = true
                                                    scope.launch {
                                                        val restored = withContext(Dispatchers.IO) { bin.restore(entry.id) }
                                                        restored.onSuccess {
                                                            onChanged(it)
                                                            onStatus("Restored ${it.name}")
                                                        }.onFailure {
                                                            onStatus(it.message ?: "Restore failed")
                                                        }
                                                        revision++
                                                        busy = false
                                                    }
                                                },
                                            ) { Text("Restore") }
                                            TextButton(
                                                enabled = !busy,
                                                onClick = { confirmDelete = entry },
                                            ) { Text("Delete forever", color = MaterialTheme.colorScheme.error) }
                                        }
                                    }
                                }
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("Close") } },
            )
            confirmDelete?.let { entry ->
                AlertDialog(
                    onDismissRequest = { confirmDelete = null },
                    title = { Text("Permanently delete?") },
                    text = { Text("${entry.originalPath} cannot be recovered after this.") },
                    confirmButton = {
                        TextButton(onClick = {
                            confirmDelete = null
                            busy = true
                            scope.launch {
                                val removed = withContext(Dispatchers.IO) { bin.deleteForever(entry.id) }
                                removed.onSuccess { onStatus("Permanently deleted") }
                                    .onFailure { onStatus(it.message ?: "Delete failed") }
                                revision++
                                busy = false
                            }
                        }) { Text("Delete forever", color = MaterialTheme.colorScheme.error) }
                    },
                    dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Cancel") } },
                )
            }
        }
    }
}
