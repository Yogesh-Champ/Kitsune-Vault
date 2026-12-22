/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.home.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.Dp
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import mozilla.components.support.utils.HiddenSpaceStorage
import org.mozilla.fenix.home.AnimeNewsItem
import org.mozilla.fenix.home.AnimeNewsRepository
import org.mozilla.fenix.components.TorProxyController
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import android.graphics.Bitmap
import androidx.core.net.toUri
import mozilla.components.compose.base.modifier.thenConditional
import mozilla.components.compose.base.theme.Theme
import mozilla.components.feature.top.sites.TopSite
import mozilla.components.support.ktx.android.net.hostWithoutCommonPrefixes
import mozilla.components.ui.icons.R as iconsR
import mozilla.telemetry.glean.private.NoExtras
import org.mozilla.fenix.GleanMetrics.History
import org.mozilla.fenix.GleanMetrics.HomeBookmarks
import org.mozilla.fenix.GleanMetrics.RecentlyVisitedHomepage
import org.mozilla.fenix.R
import org.mozilla.fenix.components.appstate.AppAction
import org.mozilla.fenix.components.appstate.AppAction.ShortcutAction
import org.mozilla.fenix.components.appstate.setup.checklist.SetupChecklistState
import org.mozilla.fenix.components.components
import org.mozilla.fenix.compose.MessageCard
import org.mozilla.fenix.compose.home.HomeSectionHeader
import org.mozilla.fenix.ext.components
import org.mozilla.fenix.home.bookmarks.Bookmark
import org.mozilla.fenix.home.bookmarks.interactor.BookmarksInteractor
import org.mozilla.fenix.home.bookmarks.view.Bookmarks
import org.mozilla.fenix.home.bookmarks.view.BookmarksMenuItem
import org.mozilla.fenix.home.collections.Collections
import org.mozilla.fenix.home.collections.CollectionsMigrationPromoCard
import org.mozilla.fenix.home.collections.CollectionsMigrationPromoSource
import org.mozilla.fenix.home.collections.CollectionsState
import org.mozilla.fenix.home.collections.migration.CollectionsMigrationCardAction
import org.mozilla.fenix.home.collections.migration.CollectionsMigrationCardAction.ViewTabGroupsClicked
import org.mozilla.fenix.home.fake.FakeHomepagePreview
import org.mozilla.fenix.home.interactor.HomepageInteractor
import org.mozilla.fenix.home.recentsyncedtabs.view.RecentSyncedTab
import org.mozilla.fenix.home.recenttabs.RecentTab
import org.mozilla.fenix.home.recenttabs.interactor.RecentTabInteractor
import org.mozilla.fenix.home.recenttabs.view.RecentTabMenuItem
import org.mozilla.fenix.home.recenttabs.view.RecentTabs
import org.mozilla.fenix.home.recentvisits.RecentlyVisitedItem
import org.mozilla.fenix.home.recentvisits.RecentlyVisitedItem.RecentHistoryGroup
import org.mozilla.fenix.home.recentvisits.RecentlyVisitedItem.RecentHistoryHighlight
import org.mozilla.fenix.home.recentvisits.interactor.RecentVisitsInteractor
import org.mozilla.fenix.home.recentvisits.view.RecentVisitMenuItem
import org.mozilla.fenix.home.recentvisits.view.RecentlyVisited
import org.mozilla.fenix.home.sessioncontrol.CollectionInteractor
import org.mozilla.fenix.home.sessioncontrol.MessageCardInteractor
import org.mozilla.fenix.home.setup.ui.SetupChecklist
import org.mozilla.fenix.home.sports.ui.SportsWidget
import org.mozilla.fenix.home.store.HeaderState
import org.mozilla.fenix.home.store.HomepageState
import org.mozilla.fenix.home.store.MiddleSearchState
import org.mozilla.fenix.home.store.NimbusMessageState
import org.mozilla.fenix.home.store.RecentSyncedTabSectionState
import org.mozilla.fenix.home.termsofuse.PrivacyNoticeBanner
import org.mozilla.fenix.home.termsofuse.PrivacyNoticeBannerInteractor
import org.mozilla.fenix.home.topsites.AddShortcutEntryPoint
import org.mozilla.fenix.home.topsites.AddShortcutSource
import org.mozilla.fenix.home.topsites.TopSiteColors
import org.mozilla.fenix.home.topsites.TopSiteState
import org.mozilla.fenix.home.topsites.TopSites
import org.mozilla.fenix.home.topsites.interactor.TopSiteInteractor
import org.mozilla.fenix.home.topsites.store.DialogState
import org.mozilla.fenix.home.topsites.store.PopularSite
import org.mozilla.fenix.home.topsites.store.toPopularSite
import org.mozilla.fenix.home.topsites.ui.AddShortcutBottomSheet
import org.mozilla.fenix.home.topsites.ui.AddShortcutDialog
import org.mozilla.fenix.home.ui.HomepageTestTag.HOMEPAGE
import org.mozilla.fenix.theme.FirefoxTheme
import org.mozilla.fenix.trackingprotection.TrackersBlockedCard
import org.mozilla.fenix.utils.isLargeScreenSize
import org.mozilla.fenix.wallpapers.WallpaperTheme

private const val POPULAR_SITES_TO_SHOW = 8

/**
 * Top level composable for the homepage.
 *
 * @param state State representing the homepage.
 * @param interactor [HomepageInteractor] for interactions with the homepage UI.
 * @param onCollectionsMigrationCardAction Invoked with the [CollectionsMigrationCardAction] to dispatch.
 * @param onTopSitesItemBound Invoked during the composition of a top site item.
 * @param onMiddleSearchBarVisibilityChanged Invoked when the middle search bar is shown/hidden.
 * @param modifier [Modifier] to be applied to the layout.
 */
@Suppress("LongMethod", "CyclomaticComplexMethod", "CognitiveComplexMethod")
@Composable
internal fun Homepage(
    state: HomepageState,
    interactor: HomepageInteractor,
    onCollectionsMigrationCardAction: (CollectionsMigrationCardAction) -> Unit,
    onTopSitesItemBound: () -> Unit,
    onMiddleSearchBarVisibilityChanged: (isVisible: Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scrollState = rememberScrollState()
    val browsingModeChanged = interactor::onPrivateModeButtonClicked
    var shortcutsDialogState by remember { mutableStateOf<DialogState>(DialogState.Closed) }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        Column(
            modifier =
                Modifier.fillMaxSize()
                    .semantics {
                        testTagsAsResourceId = true
                        testTag = HOMEPAGE
                    }
                    .pointerInput(state.isSearchInProgress) {
                        if (state.isSearchInProgress) {
                            awaitEachGesture {
                                awaitFirstDown(false, PointerEventPass.Initial)
                                interactor.onHomeContentFocusedWhileSearchIsActive()
                            }
                        }
                    }
                    .verticalScroll(scrollState),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Clean minimal homepage: upstream promo banners hidden.

            HomepageHeader(
                browsingMode = state.browsingMode,
                showStoriesButton = state.headerState.showStoriesButton,
                showButtons = state.headerState.showButtons,
                browsingModeChanged = browsingModeChanged,
                onStoriesTapped = { interactor.onDiscoverMoreClicked() },
            )

            if (state.firstFrameDrawn) {
                with(state) {
                    when (this) {
                        is HomepageState.Private -> {
                            if (middleSearchState.searchBarEnabled) {
                                LaunchedEffect(middleSearchState.searchBarVisible) {
                                    onMiddleSearchBarVisibilityChanged(middleSearchState.searchBarVisible)
                                }
                            }

                            Image(
                                painter = painterResource(id = iconsR.drawable.mozac_ic_private_mode_circle_fill_72),
                                contentDescription = null,
                                modifier =
                                    Modifier.thenConditional(
                                            Modifier.padding(vertical = FirefoxTheme.layout.space.static50)
                                        ) {
                                            middleSearchState.isShown
                                        }
                                        .size(40.dp),
                            )

                            if (middleSearchState.isShown) {
                                Spacer(Modifier.height(FirefoxTheme.layout.space.static400))

                                SearchBar(
                                    modifier = Modifier.padding(horizontal = horizontalMargin),
                                    onClick = interactor::onNavigateSearch,
                                )

                                Spacer(Modifier.height(FirefoxTheme.layout.space.static400))
                            } else {
                                Spacer(Modifier.height(FirefoxTheme.layout.space.static500))
                            }

                            PrivateBrowsingDescription(onLearnMoreClick = interactor::onLearnMoreClicked)
                        }

                        is HomepageState.Normal -> {
                            val context = LocalContext.current
                            val hpScope = rememberCoroutineScope()
                            var showNormalWallpaperDialog by remember { mutableStateOf(false) }
                            val normalWallpaperVer by HiddenSpaceStorage.normalWallpaperVersionFlow.collectAsState()
                            val hasCustomNormalWp = remember(normalWallpaperVer) {
                                HiddenSpaceStorage.hasCustomWallpaper(context, isHidden = false)
                            }
                            val pickNormalWallpaper = rememberLauncherForActivityResult(
                                ActivityResultContracts.GetContent(),
                            ) { uri: Uri? ->
                                val safeUri = uri ?: return@rememberLauncherForActivityResult
                                hpScope.launch(Dispatchers.IO) {
                                    HiddenSpaceStorage.saveCustomWallpaper(context, safeUri, isHidden = false)
                                }
                            }

                            LaunchedEffect(showLongfoxAnimation) {
                                if (showLongfoxAnimation) {
                                    with(context.components) {
                                        settings.longfoxPeekAnimationShownCount++
                                        appStore.dispatch(AppAction.UpdateShowFoxPeekAnimation(false))
                                    }
                                }
                            }

                            val longfoxEntryPointShown = longfoxEnabled && showPrivacyReport
                            LaunchedEffect(longfoxEntryPointShown) {
                                if (longfoxEntryPointShown) {
                                    interactor.onLongfoxEntryPointShown()
                                }
                            }

                            if (middleSearchState.searchBarEnabled) {
                                LaunchedEffect(middleSearchState.searchBarVisible) {
                                    onMiddleSearchBarVisibilityChanged(middleSearchState.searchBarVisible)
                                }

                                if (middleSearchState.searchBarVisible) {
                                    SearchBar(
                                        modifier = Modifier.padding(horizontal = horizontalMargin),
                                        onClick = interactor::onNavigateSearch,
                                    )

                                    Spacer(Modifier.height(FirefoxTheme.layout.space.static500))
                                }
                            }

                            if (topSiteState != null) {
                                TopSitesSection(
                                    state = topSiteState,
                                    showHeader = showTopSitesHeader,
                                    interactor = interactor,
                                    onTopSitesItemBound = onTopSitesItemBound,
                                    onAddShortcutClicked = {
                                        context.components.appStore.dispatch(
                                            ShortcutAction.AddShortcutSheetShown(
                                                entryPoint = AddShortcutEntryPoint.HOMEPAGE
                                            )
                                        )
                                        shortcutsDialogState = DialogState.AddShortcutBottomSheet
                                    },
                                )
                            }

                            val useDarkGlassPills = hasCustomNormalWp ||
                                isSystemInDarkTheme() ||
                                WallpaperTheme.onWallpaper == Color.White
                            val pillBackground = if (useDarkGlassPills) {
                                Color(0xCC161524)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHigh
                            }
                            val pillTextColor = if (useDarkGlassPills) {
                                Color.White
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            }
                            val pillIconTint = if (useDarkGlassPills) {
                                Color(0xFFC4B5FD)
                            } else {
                                MaterialTheme.colorScheme.primary
                            }
                            val pillBorderColor = if (useDarkGlassPills) {
                                Color.White.copy(alpha = 0.22f)
                            } else {
                                MaterialTheme.colorScheme.outlineVariant
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = horizontalMargin, vertical = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Surface(
                                    onClick = { shortcutsDialogState = DialogState.AddShortcut },
                                    shape = RoundedCornerShape(24.dp),
                                    color = pillBackground,
                                    contentColor = pillTextColor,
                                    border = BorderStroke(1.dp, pillBorderColor),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            painter = painterResource(id = iconsR.drawable.mozac_ic_plus_24),
                                            contentDescription = null,
                                            modifier = Modifier.size(17.dp),
                                            tint = pillIconTint,
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "Add Shortcut",
                                            color = pillTextColor,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                }

                                Surface(
                                    onClick = { showNormalWallpaperDialog = true },
                                    shape = RoundedCornerShape(24.dp),
                                    color = pillBackground,
                                    contentColor = pillTextColor,
                                    border = BorderStroke(1.dp, pillBorderColor),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            painter = painterResource(id = iconsR.drawable.mozac_ic_image_24),
                                            contentDescription = null,
                                            modifier = Modifier.size(17.dp),
                                            tint = pillIconTint,
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "Wallpaper",
                                            color = pillTextColor,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                }

                                Surface(
                                    onClick = {
                                        context.startActivity(
                                            android.content.Intent(
                                                context,
                                                org.mozilla.fenix.vault.OmniVaultActivity::class.java,
                                            ),
                                        )
                                    },
                                    shape = RoundedCornerShape(24.dp),
                                    color = pillBackground,
                                    contentColor = pillTextColor,
                                    border = BorderStroke(1.dp, pillBorderColor),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            painter = painterResource(id = iconsR.drawable.mozac_ic_lock_24),
                                            contentDescription = null,
                                            modifier = Modifier.size(17.dp),
                                            tint = pillIconTint,
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "Vault",
                                            color = pillTextColor,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                }
                            }

                            if (showNormalWallpaperDialog) {
                                AlertDialog(
                                    onDismissRequest = { showNormalWallpaperDialog = false },
                                    title = { Text("Home Wallpaper") },
                                    text = {
                                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Text("Set any image from your phone gallery as your Normal Home background.")
                                        }
                                    },
                                    confirmButton = {
                                        Column(horizontalAlignment = Alignment.End) {
                                            TextButton(
                                                onClick = {
                                                    showNormalWallpaperDialog = false
                                                    pickNormalWallpaper.launch("image/*")
                                                },
                                            ) {
                                                Text("Pick from Gallery")
                                            }
                                            if (hasCustomNormalWp) {
                                                TextButton(
                                                    onClick = {
                                                        showNormalWallpaperDialog = false
                                                        HiddenSpaceStorage.clearCustomWallpaper(context, isHidden = false)
                                                    },
                                                ) {
                                                    Text("Reset Wallpaper", color = MaterialTheme.colorScheme.error)
                                                }
                                            }
                                        }
                                    },
                                    dismissButton = {
                                        TextButton(onClick = { showNormalWallpaperDialog = false }) {
                                            Text("Cancel")
                                        }
                                    },
                                )
                            }

                            // Clean Home: TrackersBlockedCard, SportsWidget, SetupChecklist hidden.

                            if (recentTabs != null) {
                                RecentTabsSection(
                                    interactor = interactor,
                                    recentTabs = recentTabs,
                                    reducedTopSpacing = showPrivacyReport && showLongfoxAnimation,
                                )

                                when (val syncedTabState = recentSyncedTabSectionState) {
                                    RecentSyncedTabSectionState.Gone -> Unit
                                    RecentSyncedTabSectionState.Loading,
                                    is RecentSyncedTabSectionState.Visible -> {
                                        val syncedTab = (syncedTabState as? RecentSyncedTabSectionState.Visible)?.tab
                                        Box(
                                            modifier =
                                                Modifier.padding(
                                                    start = horizontalMargin,
                                                    end = horizontalMargin,
                                                    top = verticalMargin,
                                                )
                                        ) {
                                            RecentSyncedTab(
                                                tab = syncedTab,
                                                buttonBackgroundColor =
                                                    if (syncedTab != null) {
                                                        WallpaperTheme.buttonBackgroundColor
                                                    } else {
                                                        MaterialTheme.colorScheme.surfaceContainerHighest
                                                    },
                                                buttonTextColor = WallpaperTheme.buttonTextColor,
                                                onRecentSyncedTabClick = interactor::onRecentSyncedTabClicked,
                                                onSeeAllSyncedTabsButtonClick = interactor::onSyncedTabShowAllClicked,
                                                onRemoveSyncedTab = interactor::onRemovedRecentSyncedTab,
                                            )
                                        }
                                    }
                                }
                            }

                            if (bookmarks != null) {
                                BookmarksSection(
                                    bookmarks = bookmarks,
                                    interactor = interactor,
                                )
                            }

                            if (recentlyVisited != null) {
                                RecentlyVisitedSection(
                                    recentVisits = recentlyVisited,
                                    interactor = interactor,
                                )
                            }

                            // Clean Home: Collections promos hidden.
                            AnimeNewsSection(
                                useDarkGlass = useDarkGlassPills,
                                horizontalMargin = horizontalMargin,
                                onOpenArticle = { url ->
                                    context.components.useCases.fenixBrowserUseCases.loadUrlOrSearch(
                                        searchTermOrURL = url,
                                        newTab = false,
                                    )
                                },
                            )

                            Spacer(Modifier.height(bottomPadding.dp))

                            val popularSites = observePopularSites(topSites = topSiteState?.topSites)

                            when (shortcutsDialogState) {
                                DialogState.AddShortcutBottomSheet -> {
                                    AddShortcutBottomSheet(
                                        popularSites = popularSites,
                                        onDismiss = { shortcutsDialogState = DialogState.Closed },
                                        onAddWebsiteClicked = {
                                            context.components.appStore.dispatch(ShortcutAction.AddWebsiteDialogShown)
                                            shortcutsDialogState = DialogState.AddShortcut
                                        },
                                        onAddPopularSiteClick = { site ->
                                            interactor.onSaveShortcut(
                                                title = site.title,
                                                url = site.url,
                                                source = AddShortcutSource.POPULAR,
                                                entryPoint = AddShortcutEntryPoint.HOMEPAGE,
                                            )
                                            shortcutsDialogState = DialogState.Closed
                                        },
                                    )
                                }

                                DialogState.AddShortcut -> {
                                    AddShortcutDialog(
                                        onDismiss = { shortcutsDialogState = DialogState.Closed },
                                        onConfirm = { title, url ->
                                            interactor.onSaveShortcut(
                                                title = title,
                                                url = url,
                                                source = AddShortcutSource.MANUAL,
                                                entryPoint = AddShortcutEntryPoint.HOMEPAGE,
                                            )
                                            shortcutsDialogState = DialogState.Closed
                                        },
                                    )
                                }

                                DialogState.Closed -> Unit
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MaybeAddSetupChecklist(
    setupChecklistState: SetupChecklistState?,
    interactor: HomepageInteractor,
) {
    val isTabletDevice = LocalContext.current.isLargeScreenSize()
    if (!isTabletDevice && setupChecklistState != null && setupChecklistState.isVisible) {
        SetupChecklist(
            setupChecklistState = setupChecklistState,
            interactor = interactor,
        )
    }
}

@Composable
private fun BannerCardSection(
    shouldShowPrivacyNoticeBanner: Boolean,
    nimbusMessage: NimbusMessageState?,
    privacyNoticeBannerInteractor: PrivacyNoticeBannerInteractor,
    messageCardInteractor: MessageCardInteractor,
) {
    if (shouldShowPrivacyNoticeBanner) {
        Spacer(modifier = Modifier.height(12.dp))

        PrivacyNoticeBanner(
            modifier = Modifier.padding(horizontal = 16.dp),
            interactor = privacyNoticeBannerInteractor,
        )
    }
    nimbusMessage?.apply {
        Spacer(modifier = Modifier.height(12.dp))

        MessageCard(
            messageCardState = cardState,
            modifier = Modifier.padding(horizontal = 16.dp),
            onClick = { messageCardInteractor.onMessageClicked(message) },
            onCloseButtonClick = { messageCardInteractor.onMessageClosedClicked(message) },
        )
    }
}

@Composable
internal fun TopSitesSection(
    state: TopSiteState,
    showHeader: Boolean = true,
    interactor: TopSiteInteractor,
    onTopSitesItemBound: () -> Unit,
    onAddShortcutClicked: () -> Unit,
) {
    if (showHeader) {
        HomeSectionHeader(
            headerText = stringResource(R.string.homepage_shortcuts_title),
            modifier = Modifier.padding(horizontal = horizontalMargin),
            description = stringResource(R.string.homepage_shortcuts_show_all_content_description),
            onButtonClick =
                if (state.showShortcutsLibraryButton) {
                    interactor::onShowAllTopSitesClicked
                } else {
                    null
                },
        )

        Spacer(Modifier.height(16.dp))
    }

    TopSites(
        state = state,
        interactor = interactor,
        onTopSitesItemBound = onTopSitesItemBound,
        onAddShortcutClicked = onAddShortcutClicked,
    )
}

@Composable
private fun RecentTabsSection(
    interactor: RecentTabInteractor,
    recentTabs: List<RecentTab>,
    reducedTopSpacing: Boolean = false,
) {
    val topSpacing = if (reducedTopSpacing) 16.dp else 40.dp
    Spacer(modifier = Modifier.height(topSpacing))

    Column(modifier = Modifier.padding(horizontal = horizontalMargin)) {
        HomeSectionHeader(headerText = stringResource(R.string.recent_tabs_header_2))

        Spacer(Modifier.height(16.dp))

        RecentTabs(
            recentTabs = recentTabs,
            onRecentTabClick = { interactor.onRecentTabClicked(it) },
            menuItems =
                listOf(
                    RecentTabMenuItem(
                        title = stringResource(id = R.string.recent_tab_menu_item_remove),
                        onClick = interactor::onRemoveRecentTab,
                    )
                ),
        )
    }
}

@Composable
private fun BookmarksSection(
    bookmarks: List<Bookmark>,
    interactor: BookmarksInteractor,
) {
    LaunchedEffect(Unit) {
        HomeBookmarks.shown.record(NoExtras())
    }

    Spacer(modifier = Modifier.height(40.dp))

    HomeSectionHeader(
        headerText = stringResource(R.string.home_bookmarks_title),
        modifier = Modifier.padding(horizontal = horizontalMargin),
        description = stringResource(R.string.home_bookmarks_show_all_content_description),
        onButtonClick = interactor::onShowAllBookmarksClicked,
    )

    Spacer(Modifier.height(16.dp))

    Bookmarks(
        bookmarks = bookmarks,
        menuItems =
            listOf(
                BookmarksMenuItem(
                    stringResource(id = R.string.home_bookmarks_menu_item_remove),
                    onClick = interactor::onBookmarkRemoved,
                )
            ),
        onBookmarkClick = interactor::onBookmarkClicked,
    )
}

@Composable
private fun RecentlyVisitedSection(
    recentVisits: List<RecentlyVisitedItem>,
    interactor: RecentVisitsInteractor,
) {
    Spacer(modifier = Modifier.height(40.dp))

    Box(modifier = Modifier.padding(horizontal = horizontalMargin)) {
        HomeSectionHeader(
            headerText = stringResource(R.string.history_metadata_header_2),
            description = stringResource(R.string.past_explorations_show_all_content_description_2),
            onButtonClick = interactor::onHistoryShowAllClicked,
        )
    }

    Spacer(Modifier.height(16.dp))

    RecentlyVisited(
        recentVisits = recentVisits,
        menuItems =
            listOfNotNull(
                RecentVisitMenuItem(
                    title = stringResource(R.string.recently_visited_menu_item_remove),
                    onClick = { visit ->
                        when (visit) {
                            is RecentHistoryGroup -> interactor.onRemoveRecentHistoryGroup(visit.title)
                            is RecentHistoryHighlight -> interactor.onRemoveRecentHistoryHighlight(visit.url)
                        }
                    },
                )
            ),
        onRecentVisitClick = { recentlyVisitedItem, pageNumber ->
            when (recentlyVisitedItem) {
                is RecentHistoryHighlight -> {
                    RecentlyVisitedHomepage.historyHighlightOpened.record(NoExtras())
                    interactor.onRecentHistoryHighlightClicked(recentlyVisitedItem)
                }

                is RecentHistoryGroup -> {
                    RecentlyVisitedHomepage.searchGroupOpened.record(NoExtras())
                    History.recentSearchesTapped.record(History.RecentSearchesTappedExtra(pageNumber.toString()))
                    interactor.onRecentHistoryGroupClicked(recentlyVisitedItem)
                }
            }
        },
    )
}

@Composable
private fun CollectionsSection(
    collectionsState: CollectionsState,
    interactor: CollectionInteractor,
    onCollectionsMigrationCardAction: (CollectionsMigrationCardAction) -> Unit,
) {
    when (collectionsState) {
        is CollectionsState.Content -> {
            CollectionsSectionContent {
                Collections(
                    collections = collectionsState.collections,
                    expandedCollections = collectionsState.expandedCollections,
                    showAddTabToCollection = collectionsState.showSaveTabsToCollection,
                    interactor = interactor,
                )
            }
        }

        CollectionsState.MigrationCard -> {
            CollectionsSectionContent {
                CollectionsMigrationPromoCard(
                    source = CollectionsMigrationPromoSource.HOMEPAGE,
                    onClick = { onCollectionsMigrationCardAction(ViewTabGroupsClicked) },
                )
            }
        }

        CollectionsState.Gone -> {} // no-op. Nothing is shown where there are no collections.
    }
}

@Composable
private fun observePopularSites(topSites: List<TopSite>?): List<PopularSite> {
    val merinoManifestProvider = components.core.merinoManifestProvider
    val popularSites by
        produceState(
            initialValue = emptyList(),
            key1 = merinoManifestProvider,
            key2 = topSites,
        ) {
            value =
                withContext(Dispatchers.IO) {
                    merinoManifestProvider
                        .getTopDomains(
                            limit = POPULAR_SITES_TO_SHOW,
                            excludedDomains =
                                topSites.orEmpty().mapNotNullTo(mutableSetOf()) {
                                    it.url.toUri().hostWithoutCommonPrefixes
                                },
                        )
                        .map { it.toPopularSite() }
                }
        }
    return popularSites
}

@Composable
private fun CollectionsSectionContent(content: @Composable ColumnScope.() -> Unit) {
    Column(modifier = Modifier.padding(horizontal = horizontalMargin)) {
        Spacer(Modifier.height(56.dp))

        HomeSectionHeader(headerText = stringResource(R.string.collections_header))

        Spacer(Modifier.height(10.dp))

        content()
    }
}

@Composable
@PreviewLightDark
private fun HomepagePreview() {
    FirefoxTheme {
        Surface {
            Homepage(
                state =
                    HomepageState.Normal(
                        shouldShowPrivacyNoticeBanner = false,
                        nimbusMessage = null,
                        topSiteState =
                            TopSiteState(
                                topSites = FakeHomepagePreview.topSites(),
                                colors = TopSiteColors.colors(),
                            ),
                        recentTabs = FakeHomepagePreview.recentTabs(),
                        recentSyncedTabSectionState =
                            RecentSyncedTabSectionState.Visible(FakeHomepagePreview.recentSyncedTab()),
                        bookmarks = FakeHomepagePreview.bookmarks(),
                        recentlyVisited = FakeHomepagePreview.recentHistory(),
                        collectionsState = CollectionsState.Gone,
                        showPrivacyReport = true,
                        longfoxEnabled = false,
                        showLongfoxAnimation = false,
                        trackersBlockedCount = 754,
                        headerState = HeaderState(showStoriesButton = true),
                        middleSearchState = MiddleSearchState(searchBarVisible = true, searchBarEnabled = false),
                        firstFrameDrawn = true,
                        setupChecklistState = null,
                        isSearchInProgress = false,
                        bottomPadding = 68,
                        showTopSitesHeader = true,
                    ),
                interactor = FakeHomepagePreview.homepageInteractor,
                onCollectionsMigrationCardAction = {},
                onTopSitesItemBound = {},
                onMiddleSearchBarVisibilityChanged = {},
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
@PreviewLightDark
private fun HomepageBannerPreview() {
    FirefoxTheme {
        Surface {
            Homepage(
                state =
                    HomepageState.Normal(
                        shouldShowPrivacyNoticeBanner = true,
                        nimbusMessage = null,
                        topSiteState =
                            TopSiteState(
                                topSites = FakeHomepagePreview.topSites(),
                                colors = TopSiteColors.colors(),
                            ),
                        recentTabs = FakeHomepagePreview.recentTabs(),
                        recentSyncedTabSectionState =
                            RecentSyncedTabSectionState.Visible(FakeHomepagePreview.recentSyncedTab()),
                        bookmarks = FakeHomepagePreview.bookmarks(),
                        recentlyVisited = FakeHomepagePreview.recentHistory(),
                        collectionsState = CollectionsState.Gone,
                        showPrivacyReport = true,
                        longfoxEnabled = false,
                        showLongfoxAnimation = false,
                        trackersBlockedCount = 754,
                        headerState = HeaderState(showStoriesButton = true),
                        middleSearchState = MiddleSearchState(searchBarVisible = true, searchBarEnabled = false),
                        firstFrameDrawn = true,
                        setupChecklistState = null,
                        isSearchInProgress = false,
                        bottomPadding = 68,
                        showTopSitesHeader = true,
                    ),
                interactor = FakeHomepagePreview.homepageInteractor,
                onCollectionsMigrationCardAction = {},
                onTopSitesItemBound = {},
                onMiddleSearchBarVisibilityChanged = {},
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
@PreviewLightDark
private fun HomepagePreviewCollections() {
    FirefoxTheme {
        Surface {
            Homepage(
                state =
                    HomepageState.Normal(
                        shouldShowPrivacyNoticeBanner = false,
                        nimbusMessage = null,
                        recentlyVisited = FakeHomepagePreview.recentHistory(),
                        collectionsState = FakeHomepagePreview.collectionState(),
                        showPrivacyReport = true,
                        longfoxEnabled = false,
                        showLongfoxAnimation = false,
                        trackersBlockedCount = 754,
                        headerState = HeaderState(showStoriesButton = true),
                        middleSearchState = MiddleSearchState(searchBarVisible = true, searchBarEnabled = false),
                        firstFrameDrawn = true,
                        setupChecklistState = null,
                        isSearchInProgress = false,
                        bottomPadding = 68,
                        showTopSitesHeader = true,
                    ),
                interactor = FakeHomepagePreview.homepageInteractor,
                onCollectionsMigrationCardAction = {},
                onTopSitesItemBound = {},
                onMiddleSearchBarVisibilityChanged = {},
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
@PreviewLightDark
private fun HomepageCollectionsMigrationCardPreview() {
    FirefoxTheme {
        Surface {
            Homepage(
                state =
                    HomepageState.Normal(
                        shouldShowPrivacyNoticeBanner = false,
                        nimbusMessage = null,
                        recentlyVisited = FakeHomepagePreview.recentHistory(),
                        collectionsState = CollectionsState.MigrationCard,
                        showPrivacyReport = true,
                        longfoxEnabled = false,
                        showLongfoxAnimation = false,
                        trackersBlockedCount = 754,
                        headerState = HeaderState(showStoriesButton = true),
                        middleSearchState = MiddleSearchState(searchBarVisible = true, searchBarEnabled = false),
                        firstFrameDrawn = true,
                        setupChecklistState = null,
                        isSearchInProgress = false,
                        bottomPadding = 68,
                        showTopSitesHeader = true,
                    ),
                interactor = FakeHomepagePreview.homepageInteractor,
                onCollectionsMigrationCardAction = {},
                onTopSitesItemBound = {},
                onMiddleSearchBarVisibilityChanged = {},
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
@PreviewLightDark
private fun MinimalHomepagePreview() {
    FirefoxTheme {
        Surface {
            Homepage(
                state =
                    HomepageState.Normal(
                        shouldShowPrivacyNoticeBanner = false,
                        nimbusMessage = null,
                        topSiteState =
                            TopSiteState(
                                topSites = FakeHomepagePreview.topSites(),
                                colors = TopSiteColors.colors(),
                            ),
                        collectionsState = CollectionsState.Gone,
                        showPrivacyReport = true,
                        longfoxEnabled = false,
                        showLongfoxAnimation = false,
                        trackersBlockedCount = 754,
                        headerState = HeaderState(showStoriesButton = true),
                        firstFrameDrawn = true,
                        setupChecklistState = null,
                        isSearchInProgress = false,
                        bottomPadding = 68,
                        showTopSitesHeader = true,
                    ),
                interactor = FakeHomepagePreview.homepageInteractor,
                onCollectionsMigrationCardAction = {},
                onTopSitesItemBound = {},
                onMiddleSearchBarVisibilityChanged = {},
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
@Preview
private fun PrivateHomepagePreview() {
    FirefoxTheme(theme = Theme.Private) {
        Homepage(
            state =
                HomepageState.Private(
                    headerState = HeaderState(showStoriesButton = true),
                    firstFrameDrawn = true,
                    isSearchInProgress = false,
                ),
            interactor = FakeHomepagePreview.homepageInteractor,
            onCollectionsMigrationCardAction = {},
            onTopSitesItemBound = {},
            onMiddleSearchBarVisibilityChanged = {},
            modifier = Modifier.fillMaxSize(),
        )
    }
}

internal val horizontalMargin: Dp
    @Composable @ReadOnlyComposable get() = dimensionResource(R.dimen.home_item_horizontal_margin)

private val verticalMargin: Dp
    @Composable @ReadOnlyComposable get() = dimensionResource(R.dimen.home_item_vertical_margin)


@Composable
private fun AnimeNewsSection(
    useDarkGlass: Boolean,
    horizontalMargin: Dp,
    onOpenArticle: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val enabled by AnimeNewsRepository.enabledFlow.collectAsState()
    if (!enabled) return

    var items by remember { mutableStateOf<List<AnimeNewsItem>>(emptyList()) }
    var isLoading by remember { mutableStateOf(false) }
    var torPaused by remember { mutableStateOf(TorProxyController.isEnabled(context)) }

    fun refresh(force: Boolean) {
        scope.launch {
            torPaused = TorProxyController.isEnabled(context)
            if (torPaused) {
                items = emptyList()
                return@launch
            }
            isLoading = true
            items = AnimeNewsRepository.loadNews(context, forceRefresh = force)
            isLoading = false
        }
    }

    LaunchedEffect(Unit) {
        refresh(force = false)
    }

    val titleColor = if (useDarkGlass) Color.White else MaterialTheme.colorScheme.onSurface
    val subtleColor = if (useDarkGlass) Color.White.copy(alpha = 0.72f) else MaterialTheme.colorScheme.onSurfaceVariant
    val cardBg = if (useDarkGlass) Color(0xBA141320) else MaterialTheme.colorScheme.surfaceContainerLow
    val borderCol = if (useDarkGlass) Color.White.copy(alpha = 0.16f) else MaterialTheme.colorScheme.outlineVariant

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 14.dp, bottom = 8.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = horizontalMargin),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Anime News",
                color = titleColor,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
            )
            TextButton(
                onClick = { refresh(force = true) },
                enabled = !isLoading,
            ) {
                Text(
                    text = if (isLoading) "Loading..." else "Refresh",
                    color = if (useDarkGlass) Color(0xFFC4B5FD) else MaterialTheme.colorScheme.primary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }

        when {
            torPaused -> {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = cardBg,
                    contentColor = titleColor,
                    border = BorderStroke(1.dp, borderCol),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = horizontalMargin, vertical = 4.dp),
                ) {
                    Text(
                        text = "Anime News paused while Tor Mode is ON.",
                        color = subtleColor,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(14.dp),
                    )
                }
            }
            isLoading && items.isEmpty() -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(92.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(24.dp),
                        color = if (useDarkGlass) Color(0xFFC4B5FD) else MaterialTheme.colorScheme.primary,
                        strokeWidth = 2.dp,
                    )
                }
            }
            items.isEmpty() -> {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = cardBg,
                    contentColor = titleColor,
                    border = BorderStroke(1.dp, borderCol),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = horizontalMargin, vertical = 4.dp),
                ) {
                    Text(
                        text = "Could not load anime news right now. Tap Refresh to try again.",
                        color = subtleColor,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(14.dp),
                    )
                }
            }
            else -> {
                LazyRow(
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = horizontalMargin),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(items, key = { it.link }) { article ->
                        AnimeNewsCard(
                            item = article,
                            cardBg = cardBg,
                            borderColor = borderCol,
                            titleColor = titleColor,
                            subtleColor = subtleColor,
                            onClick = { onOpenArticle(article.link) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AnimeNewsCard(
    item: AnimeNewsItem,
    cardBg: Color,
    borderColor: Color,
    titleColor: Color,
    subtleColor: Color,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    val thumb by produceState<Bitmap?>(initialValue = null, item.thumbnailUrl) {
        value = AnimeNewsRepository.loadThumbnail(context, item.thumbnailUrl)
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = cardBg,
        contentColor = titleColor,
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier.width(248.dp),
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center,
            ) {
                val bmp = thumb
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Surface(
                        color = Color(0xFF2B2840),
                        contentColor = Color(0xFFC4B5FD),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = "AN",
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                color = Color(0xFFC4B5FD),
                            )
                        }
                    }
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = item.title,
                    color = titleColor,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = item.relativeTime(),
                    color = subtleColor,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
