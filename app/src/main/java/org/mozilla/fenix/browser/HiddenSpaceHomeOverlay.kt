/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.browser

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import mozilla.components.support.utils.HiddenSpaceStorage
import mozilla.components.support.utils.PrivateVaultStorage
import mozilla.components.ui.icons.R as iconsR
import org.mozilla.fenix.R
import org.mozilla.fenix.theme.FirefoxTheme
import org.mozilla.fenix.vault.OmniVaultActivity

private val TilePalette = listOf(
    listOf(Color(0xFF6366F1), Color(0xFF8B5CF6)),
    listOf(Color(0xFFEC4899), Color(0xFFF43F5E)),
    listOf(Color(0xFF06B6D4), Color(0xFF3B82F6)),
    listOf(Color(0xFF10B981), Color(0xFF14B8A6)),
    listOf(Color(0xFFF59E0B), Color(0xFFEF4444)),
    listOf(Color(0xFF8B5CF6), Color(0xFFD946EF)),
)

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Suppress("LongMethod", "CognitiveComplexMethod")
@Composable
internal fun HiddenSpaceHomeOverlay(
    topPaddingPx: Int,
    bottomPaddingPx: Int,
    onSearchClick: () -> Unit,
    onOpenUrl: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val topPaddingDp = with(density) { topPaddingPx.toDp() }
    val bottomPaddingDp = with(density) { bottomPaddingPx.toDp() }

    val shortcuts by HiddenSpaceStorage.shortcutsFlow.collectAsState()
    val historyEntries by HiddenSpaceStorage.historyFlow.collectAsState()
    val wallpaperVer by HiddenSpaceStorage.hiddenWallpaperVersionFlow.collectAsState()

    var customBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var showAddShortcutDialog by remember { mutableStateOf(false) }
    var editingShortcut by remember { mutableStateOf<HiddenSpaceStorage.HiddenShortcut?>(null) }
    var showWallpaperMenu by remember { mutableStateOf(false) }
    var showVaultWallpaperPicker by remember { mutableStateOf(false) }
    var showHistoryDialog by remember { mutableStateOf(false) }

    LaunchedEffect(wallpaperVer) {
        customBitmap = withContext(Dispatchers.IO) {
            val file = HiddenSpaceStorage.getCustomWallpaperFile(context, isHidden = true)
            if (file.exists() && file.length() > 0L) {
                runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()
            } else {
                null
            }
        }
    }

    val pickGalleryLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent(),
    ) { uri: Uri? ->
        val safeUri = uri ?: return@rememberLauncherForActivityResult
        scope.launch(Dispatchers.IO) {
            HiddenSpaceStorage.saveCustomWallpaper(context, safeUri, isHidden = true)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        val wp = customBitmap
        if (wp != null) {
            Image(
                bitmap = wp.asImageBitmap(),
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                alignment = Alignment.Center,
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Black.copy(alpha = 0.42f),
                                Color(0xFF0A0D18).copy(alpha = 0.68f),
                            ),
                        ),
                    ),
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color(0xFF0B1021),
                                Color(0xFF161B36),
                                Color(0xFF1E1332),
                                Color(0xFF090C16),
                            ),
                        ),
                    ),
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = topPaddingDp + 14.dp, bottom = bottomPaddingDp + 16.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = Color(0x9E141624),
                    contentColor = Color.White,
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.20f)),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            painter = painterResource(id = iconsR.drawable.mozac_ic_lock_slash_24),
                            contentDescription = null,
                            tint = Color(0xFFC4B5FD),
                            modifier = Modifier.size(15.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Hidden Space",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }

                Surface(
                    onClick = { showWallpaperMenu = true },
                    shape = RoundedCornerShape(24.dp),
                    color = Color(0x9E141624),
                    contentColor = Color.White,
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.20f)),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            painter = painterResource(id = iconsR.drawable.mozac_ic_wallpaper_24),
                            contentDescription = null,
                            tint = Color(0xFFC4B5FD),
                            modifier = Modifier.size(15.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Wallpaper",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            Surface(
                shape = RoundedCornerShape(22.dp),
                color = Color(0x70141626),
                contentColor = Color.White,
                border = BorderStroke(1.dp, Color(0x66A78BFA)),
                modifier = Modifier.size(68.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_splash_logo),
                        contentDescription = null,
                        modifier = Modifier
                            .size(54.dp)
                            .clip(RoundedCornerShape(16.dp)),
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = "Kitsune Hidden Space",
                color = Color.White,
                fontSize = 23.sp,
                fontWeight = FontWeight.Bold,
            )

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = "Isolated tabs • Separate history • Private vault",
                color = Color.White.copy(alpha = 0.78f),
                fontSize = 13.sp,
            )

            Spacer(modifier = Modifier.height(20.dp))

            Surface(
                onClick = onSearchClick,
                shape = RoundedCornerShape(28.dp),
                color = Color(0x9E141624),
                contentColor = Color.White,
                border = BorderStroke(1.dp, Color(0x66A78BFA)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        painter = painterResource(id = iconsR.drawable.mozac_ic_search_24),
                        contentDescription = null,
                        tint = Color(0xFFC4B5FD),
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = "Search or enter website...",
                        color = Color.White.copy(alpha = 0.88f),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            Surface(
                shape = RoundedCornerShape(24.dp),
                color = Color(0x8810121E),
                contentColor = Color.White,
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Shortcuts",
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        TextButton(
                            onClick = { showAddShortcutDialog = true },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = "+ Add Shortcut",
                                color = Color(0xFFC4B5FD),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        maxItemsInEachRow = 4,
                    ) {
                        shortcuts.forEach { shortcut ->
                            val gradient = TilePalette[abs(shortcut.url.hashCode()) % TilePalette.size]
                            val letter = shortcut.title.firstOrNull()?.uppercaseChar()?.toString() ?: "W"
                            Column(
                                modifier = Modifier
                                    .width(68.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .combinedClickable(
                                        onClick = { onOpenUrl(shortcut.url) },
                                        onLongClick = { editingShortcut = shortcut },
                                    )
                                    .padding(vertical = 4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = Color.White.copy(alpha = 0.12f),
                                    contentColor = Color.White,
                                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.20f)),
                                    modifier = Modifier.size(54.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(5.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(Brush.linearGradient(gradient)),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = letter,
                                            color = Color.White,
                                            fontSize = 20.sp,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = shortcut.title,
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }

                        Column(
                            modifier = Modifier
                                .width(68.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { showAddShortcutDialog = true }
                                .padding(vertical = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = Color.White.copy(alpha = 0.08f),
                                contentColor = Color.White,
                                border = BorderStroke(1.dp, Color(0x66A78BFA)),
                                modifier = Modifier.size(54.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        painter = painterResource(id = iconsR.drawable.mozac_ic_plus_24),
                                        contentDescription = "Add Shortcut",
                                        tint = Color(0xFFC4B5FD),
                                        modifier = Modifier.size(24.dp),
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Add",
                                color = Color.White.copy(alpha = 0.90f),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    onClick = { showHistoryDialog = true },
                    shape = RoundedCornerShape(24.dp),
                    color = Color(0x9E141624),
                    contentColor = Color.White,
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.20f)),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            painter = painterResource(id = iconsR.drawable.mozac_ic_history_24),
                            contentDescription = null,
                            tint = Color(0xFFC4B5FD),
                            modifier = Modifier.size(17.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "History (${historyEntries.size})",
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }

                Surface(
                    onClick = {
                        context.startActivity(Intent(context, OmniVaultActivity::class.java))
                    },
                    shape = RoundedCornerShape(24.dp),
                    color = Color(0x9E141624),
                    contentColor = Color.White,
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.20f)),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            painter = painterResource(id = iconsR.drawable.mozac_ic_lock_24),
                            contentDescription = null,
                            tint = Color(0xFFC4B5FD),
                            modifier = Modifier.size(17.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Vault",
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }

    if (showAddShortcutDialog) {
        ShortcutEditorDialog(
            dialogTitle = "Add Hidden Shortcut",
            initialTitle = "",
            initialUrl = "",
            showDelete = false,
            onDismiss = { showAddShortcutDialog = false },
            onSave = { title, url ->
                HiddenSpaceStorage.addShortcut(title = title, rawUrl = url, context = context)
                showAddShortcutDialog = false
            },
            onDelete = {},
        )
    }

    editingShortcut?.let { current ->
        ShortcutEditorDialog(
            dialogTitle = "Edit Shortcut",
            initialTitle = current.title,
            initialUrl = current.url,
            showDelete = true,
            onDismiss = { editingShortcut = null },
            onSave = { title, url ->
                HiddenSpaceStorage.updateShortcut(id = current.id, title = title, rawUrl = url, context = context)
                editingShortcut = null
            },
            onDelete = {
                HiddenSpaceStorage.removeShortcut(id = current.id, context = context)
                editingShortcut = null
            },
        )
    }

    if (showWallpaperMenu) {
        AlertDialog(
            onDismissRequest = { showWallpaperMenu = false },
            title = { Text("Hidden Space Wallpaper") },
            text = { Text("Set a separate background only for Hidden Space.") },
            confirmButton = {
                Column(horizontalAlignment = Alignment.End) {
                    TextButton(
                        onClick = {
                            showWallpaperMenu = false
                            pickGalleryLauncher.launch("image/*")
                        },
                    ) {
                        Text("Choose from Gallery")
                    }
                    TextButton(
                        onClick = {
                            showWallpaperMenu = false
                            showVaultWallpaperPicker = true
                        },
                    ) {
                        Text("Choose from Private Vault")
                    }
                    if (customBitmap != null) {
                        TextButton(
                            onClick = {
                                showWallpaperMenu = false
                                HiddenSpaceStorage.clearCustomWallpaper(context, isHidden = true)
                            },
                        ) {
                            Text("Reset Wallpaper", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { showWallpaperMenu = false }) {
                    Text("Cancel")
                }
            },
        )
    }

    if (showVaultWallpaperPicker) {
        val vaultImages = remember {
            PrivateVaultStorage.listVaultFiles(context).filter { file ->
                PrivateVaultStorage.guessMimeType(file).startsWith("image/")
            }
        }
        AlertDialog(
            onDismissRequest = { showVaultWallpaperPicker = false },
            title = { Text("Pick Image from Vault") },
            text = {
                if (vaultImages.isEmpty()) {
                    Text("No images found in Private Vault yet.")
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
                        items(vaultImages, key = { it.absolutePath }) { file ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        showVaultWallpaperPicker = false
                                        scope.launch(Dispatchers.IO) {
                                            HiddenSpaceStorage.saveCustomWallpaperFile(context, file, isHidden = true)
                                        }
                                    }
                                    .padding(vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    painter = painterResource(id = iconsR.drawable.mozac_ic_image_24),
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp),
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = file.name,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            HorizontalDivider()
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showVaultWallpaperPicker = false }) {
                    Text("Close")
                }
            },
        )
    }

    if (showHistoryDialog) {
        AlertDialog(
            onDismissRequest = { showHistoryDialog = false },
            title = { Text("Hidden History") },
            text = {
                if (historyEntries.isEmpty()) {
                    Text("No saved hidden history yet.")
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
                        items(historyEntries, key = { "${it.url}_${it.timestamp}" }) { entry ->
                            val timeLabel = DateUtils.getRelativeTimeSpanString(
                                entry.timestamp,
                                System.currentTimeMillis(),
                                DateUtils.MINUTE_IN_MILLIS,
                            ).toString()
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        showHistoryDialog = false
                                        onOpenUrl(entry.url)
                                    }
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = entry.title.ifBlank { entry.url },
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "${entry.url} • $timeLabel",
                                        style = FirefoxTheme.typography.caption,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                IconButton(
                                    onClick = { HiddenSpaceStorage.deleteEntry(entry.url, context) },
                                ) {
                                    Icon(
                                        painter = painterResource(id = iconsR.drawable.mozac_ic_delete_24),
                                        contentDescription = "Delete",
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                            HorizontalDivider()
                        }
                    }
                }
            },
            confirmButton = {
                if (historyEntries.isNotEmpty()) {
                    TextButton(
                        onClick = {
                            HiddenSpaceStorage.clearHistory(context)
                            showHistoryDialog = false
                        },
                    ) {
                        Text("Clear History", color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { showHistoryDialog = false }) {
                    Text("Close")
                }
            },
        )
    }
}

@Composable
private fun ShortcutEditorDialog(
    dialogTitle: String,
    initialTitle: String,
    initialUrl: String,
    showDelete: Boolean,
    onDismiss: () -> Unit,
    onSave: (title: String, url: String) -> Unit,
    onDelete: () -> Unit,
) {
    var title by remember { mutableStateOf(initialTitle) }
    var url by remember { mutableStateOf(initialUrl) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(dialogTitle) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Name (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("Website URL") },
                    placeholder = { Text("https://example.com") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (showDelete) {
                    TextButton(onClick = onDelete) {
                        Text("Delete", color = MaterialTheme.colorScheme.error)
                    }
                }
                Button(
                    onClick = { onSave(title, url) },
                    enabled = url.trim().isNotEmpty(),
                ) {
                    Text("Save")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}
