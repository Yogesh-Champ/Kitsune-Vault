/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.tabstray.ui.tabpage

import android.text.format.DateUtils
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import mozilla.components.compose.base.button.FilledButton
import mozilla.components.compose.draggable.ItemInteractionHandler
import mozilla.components.support.utils.HiddenSpaceStorage
import mozilla.components.ui.icons.R as iconsR
import org.mozilla.fenix.R
import org.mozilla.fenix.ext.isLargeWindow
import org.mozilla.fenix.tabstray.TabsTrayTestTag
import org.mozilla.fenix.tabstray.data.TabsTrayItem
import org.mozilla.fenix.tabstray.redux.state.TabsTrayState.HiddenBrowsingState
import org.mozilla.fenix.tabstray.redux.state.TabsTrayState.Mode
import org.mozilla.fenix.tabstray.redux.state.TabsTrayState.TabsTrayConfig
import org.mozilla.fenix.theme.FirefoxTheme

private val EmptyHiddenWidth = 240.dp

@Suppress("LongParameterList", "LongMethod")
@Composable
internal fun HiddenTabsPage(
    state: HiddenBrowsingState,
    config: TabsTrayConfig,
    onTabClose: (TabsTrayItem.Tab) -> Unit,
    onItemClick: (TabsTrayItem) -> Unit,
    onItemLongClick: (TabsTrayItem) -> Unit,
    itemInteractionHandler: ItemInteractionHandler,
    onUnlockHiddenClick: () -> Unit,
    onLockHiddenClick: () -> Unit,
    onOpenHiddenUrlClick: (String) -> Unit,
    onClearHiddenDataClick: (closeTabs: Boolean) -> Unit,
) {
    val context = LocalContext.current
    var showHistoryDialog by remember { mutableStateOf(false) }
    var showClearDialog by remember { mutableStateOf(false) }
    val historyEntries by HiddenSpaceStorage.historyFlow.collectAsState()

    if (!state.isUnlocked) {
        val fillWidthFraction = if (context.isLargeWindow()) 0.5f else 1.0f
        Scaffold(
            bottomBar = {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 32.dp),
                    horizontalArrangement = Arrangement.Center,
                ) {
                    FilledButton(
                        text = stringResource(id = R.string.hidden_space_unlock_button),
                        modifier = Modifier.fillMaxWidth(fillWidthFraction),
                        onClick = onUnlockHiddenClick,
                    )
                }
            },
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(horizontal = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(
                    painter = painterResource(id = iconsR.drawable.mozac_ic_lock_24),
                    contentDescription = null,
                    modifier = Modifier.size(44.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = stringResource(id = R.string.hidden_space_locked_title),
                    style = FirefoxTheme.typography.headline6,
                    textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = stringResource(id = R.string.hidden_space_locked_subtitle),
                    style = FirefoxTheme.typography.body2,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
        return
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilledTonalButton(
                onClick = { showHistoryDialog = true },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
            ) {
                Icon(
                    painter = painterResource(id = iconsR.drawable.mozac_ic_history_24),
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(id = R.string.hidden_space_history_button, historyEntries.size),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            OutlinedButton(
                onClick = { showClearDialog = true },
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) {
                Icon(
                    painter = painterResource(id = iconsR.drawable.mozac_ic_delete_24),
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = stringResource(id = R.string.hidden_space_clear_history_button),
                    maxLines = 1,
                )
            }

            OutlinedButton(
                onClick = onLockHiddenClick,
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
            ) {
                Icon(
                    painter = painterResource(id = iconsR.drawable.mozac_ic_lock_24),
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = stringResource(id = R.string.hidden_space_lock_button),
                    maxLines = 1,
                )
            }
        }

        if (state.tabs.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    modifier = Modifier.width(EmptyHiddenWidth),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        painter = painterResource(id = iconsR.drawable.mozac_ic_lock_slash_24),
                        contentDescription = null,
                        modifier = Modifier.size(36.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = stringResource(id = R.string.hidden_space_empty_title),
                        style = FirefoxTheme.typography.headline7,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = stringResource(id = R.string.hidden_space_empty_subtitle),
                        style = FirefoxTheme.typography.body2,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        } else {
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                TabLayout(
                    tabs = state.tabs,
                    displayTabsInGrid = config.displayTabsInGrid,
                    itemInteractionHandler = itemInteractionHandler,
                    selectedItemIndex = state.selectedItemIndex,
                    selectionMode = Mode.Normal,
                    modifier = Modifier.testTag(TabsTrayTestTag.HIDDEN_TABS_LIST),
                    onTabClose = onTabClose,
                    onItemClick = onItemClick,
                    onItemLongClick = onItemLongClick,
                    onEditTabGroupClick = {},
                    onCloseTabGroupClick = {},
                    onShareTabGroupClick = {},
                    onDeleteTabGroupClick = {},
                    onUngroupTabGroupClick = {},
                    onTabGroupOnboardingDismiss = {},
                    dragAndDropEnabled = false,
                    displayTabGroupOnboarding = false,
                    focusEnabled = true,
                    liveReorderEnabled = true,
                )
            }
        }
    }

    if (showHistoryDialog) {
        var filterQuery by remember { mutableStateOf("") }
        val filteredHistory = remember(historyEntries, filterQuery) {
            val q = filterQuery.trim().lowercase()
            if (q.isEmpty()) {
                historyEntries
            } else {
                historyEntries.filter {
                    it.title.lowercase().contains(q) || it.url.lowercase().contains(q)
                }
            }
        }

        AlertDialog(
            onDismissRequest = { showHistoryDialog = false },
            title = {
                Text(
                    text = stringResource(id = R.string.hidden_space_history_title),
                    style = FirefoxTheme.typography.headline6,
                )
            },
            text = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = filterQuery,
                        onValueChange = { filterQuery = it },
                        placeholder = { Text("Search hidden history") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    if (filteredHistory.isEmpty()) {
                        Text(
                            text = stringResource(id = R.string.hidden_space_history_empty),
                            style = FirefoxTheme.typography.body2,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 24.dp),
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 340.dp),
                        ) {
                            items(filteredHistory, key = { "${it.url}_${it.timestamp}" }) { entry ->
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
                                            onOpenHiddenUrlClick(entry.url)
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
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showHistoryDialog = false
                        showClearDialog = true
                    },
                ) {
                    Text(
                        text = stringResource(id = R.string.hidden_space_clear_history_button),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showHistoryDialog = false }) {
                    Text("Close")
                }
            },
        )
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text(stringResource(id = R.string.hidden_space_clear_dialog_title)) },
            text = { Text(stringResource(id = R.string.hidden_space_clear_dialog_message)) },
            confirmButton = {
                Column(horizontalAlignment = Alignment.End) {
                    TextButton(
                        onClick = {
                            showClearDialog = false
                            onClearHiddenDataClick(false)
                        },
                    ) {
                        Text(stringResource(id = R.string.hidden_space_clear_history_only))
                    }
                    TextButton(
                        onClick = {
                            showClearDialog = false
                            onClearHiddenDataClick(true)
                        },
                    ) {
                        Text(
                            text = stringResource(id = R.string.hidden_space_clear_all),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) {
                    Text("Cancel")
                }
            },
        )
    }
}
