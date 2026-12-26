/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.home.pocket.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import mozilla.components.compose.base.annotation.FlexibleWindowLightDarkPreview
import mozilla.components.compose.base.button.IconButton
import mozilla.components.compose.base.theme.layout.AcornWindowSize
import mozilla.components.compose.base.utils.BackInvokedHandler
import mozilla.components.ui.icons.R as iconsR
import org.mozilla.fenix.R
import org.mozilla.fenix.components.appstate.recommendations.ContentRecommendationsState
import org.mozilla.fenix.home.AnimeNewsItem
import org.mozilla.fenix.home.AnimeNewsRepository
import org.mozilla.fenix.home.CustomNewsArticle
import org.mozilla.fenix.home.CustomNewsSource
import org.mozilla.fenix.home.MangaNewsItem
import org.mozilla.fenix.home.UpcomingAnimeItem
import org.mozilla.fenix.home.fake.FakeHomepagePreview
import org.mozilla.fenix.home.pocket.interactor.PocketStoriesInteractor
import org.mozilla.fenix.theme.FirefoxTheme
import org.mozilla.fenix.wallpapers.WallpaperTheme

private enum class NewsHubTab(val label: String) {
    ANIME("Anime"),
    MANGA("Manga"),
    UPCOMING("Upcoming"),
    CUSTOM("Custom"),
}

/** News Hub: Anime, Manga, Upcoming Anime dates by genre, and user-added RSS/Atom sources. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StoriesScreen(
    state: ContentRecommendationsState,
    interactor: PocketStoriesInteractor,
    onNavigationIconClick: () -> Unit,
    onOpenArticle: (String) -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val customSources by AnimeNewsRepository.customSourcesFlow.collectAsState()

    var selectedTab by remember { mutableStateOf(NewsHubTab.ANIME) }
    var selectedGenre by remember { mutableStateOf("All") }
    var selectedSourceId by remember { mutableStateOf<String?>(null) }

    var animeItems by remember { mutableStateOf<List<AnimeNewsItem>>(emptyList()) }
    var mangaItems by remember { mutableStateOf<List<MangaNewsItem>>(emptyList()) }
    var upcomingItems by remember { mutableStateOf<List<UpcomingAnimeItem>>(emptyList()) }
    var customItems by remember { mutableStateOf<List<CustomNewsArticle>>(emptyList()) }

    var isLoading by remember { mutableStateOf(false) }
    var loadJob by remember { mutableStateOf<Job?>(null) }
    var showAddSourceDialog by remember { mutableStateOf(false) }
    var showManageSourcesDialog by remember { mutableStateOf(false) }

    fun loadActive(
        force: Boolean,
        tab: NewsHubTab = selectedTab,
        genre: String = selectedGenre,
        sourceId: String? = selectedSourceId,
    ) {
        loadJob?.cancel()
        isLoading = true
        loadJob = scope.launch {
            try {
                when (tab) {
                    NewsHubTab.ANIME -> {
                        val res = AnimeNewsRepository.loadNews(context, forceRefresh = force)
                        if (selectedTab == tab) animeItems = res
                    }
                    NewsHubTab.MANGA -> {
                        val res = AnimeNewsRepository.loadMangaNews(context, forceRefresh = force)
                        if (selectedTab == tab) mangaItems = res
                    }
                    NewsHubTab.UPCOMING -> {
                        val res = AnimeNewsRepository.loadUpcomingAnime(context, genre, forceRefresh = force)
                        if (selectedTab == tab && selectedGenre == genre) upcomingItems = res
                    }
                    NewsHubTab.CUSTOM -> {
                        val res = AnimeNewsRepository.loadCustomNews(context, sourceId, forceRefresh = force)
                        if (selectedTab == tab && selectedSourceId == sourceId) customItems = res
                    }
                }
            } finally {
                if (selectedTab == tab && selectedGenre == genre && selectedSourceId == sourceId) {
                    isLoading = false
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        interactor.onDiscoverMoreScreenViewed()
        AnimeNewsRepository.getCustomSources(context)
        loadActive(force = false, tab = NewsHubTab.ANIME)
    }

    BackInvokedHandler {
        onNavigationIconClick()
    }

    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.stories_screen_text_news),
                        style = FirefoxTheme.typography.headline5,
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onNavigationIconClick,
                        contentDescription = stringResource(R.string.stories_back_button_content_description),
                    ) {
                        Icon(
                            painter = painterResource(iconsR.drawable.mozac_ic_back_24),
                            contentDescription = null,
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = { showAddSourceDialog = true },
                        contentDescription = "Add news source",
                    ) {
                        Icon(
                            painter = painterResource(iconsR.drawable.mozac_ic_plus_24),
                            contentDescription = null,
                        )
                    }
                    TextButton(
                        onClick = { loadActive(force = true) },
                        enabled = !isLoading,
                    ) {
                        Text(
                            text = if (isLoading) "..." else "Refresh",
                            style = FirefoxTheme.typography.button,
                        )
                    }
                },
                windowInsets = WindowInsets(top = 0.dp, bottom = 0.dp),
                scrollBehavior = scrollBehavior,
            )
        },
        modifier = Modifier.fillMaxSize().nestedScroll(scrollBehavior.nestedScrollConnection),
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = paddingValues.calculateTopPadding()),
        ) {
            PrimaryTabRow(selectedTabIndex = selectedTab.ordinal) {
                NewsHubTab.entries.forEach { tab ->
                    Tab(
                        selected = selectedTab == tab,
                        onClick = {
                            if (selectedTab != tab) {
                                selectedTab = tab
                                loadActive(force = false, tab = tab)
                            }
                        },
                        text = {
                            Text(
                                text = tab.label,
                                fontWeight = if (selectedTab == tab) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                            )
                        },
                    )
                }
            }

            if (selectedTab == NewsHubTab.UPCOMING) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(AnimeNewsRepository.UPCOMING_GENRES) { genre ->
                        FilterChip(
                            selected = selectedGenre == genre,
                            onClick = {
                                if (selectedGenre != genre) {
                                    selectedGenre = genre
                                    loadActive(force = false, tab = NewsHubTab.UPCOMING, genre = genre)
                                }
                            },
                            label = { Text(text = genre, maxLines = 1) },
                        )
                    }
                }
            }

            if (selectedTab == NewsHubTab.CUSTOM && customSources.isNotEmpty()) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    item {
                        FilterChip(
                            selected = selectedSourceId == null,
                            onClick = {
                                selectedSourceId = null
                                loadActive(force = false, tab = NewsHubTab.CUSTOM, sourceId = null)
                            },
                            label = { Text("All", maxLines = 1) },
                        )
                    }
                    items(customSources, key = { it.id }) { src ->
                        FilterChip(
                            selected = selectedSourceId == src.id,
                            onClick = {
                                selectedSourceId = src.id
                                loadActive(force = false, tab = NewsHubTab.CUSTOM, sourceId = src.id)
                            },
                            label = { Text(src.name, maxLines = 1) },
                        )
                    }
                    item {
                        TextButton(onClick = { showManageSourcesDialog = true }) {
                            Text("Manage")
                        }
                    }
                }
            }

            val contentModifier = Modifier
                .fillMaxSize()
                .padding(
                    start = FirefoxTheme.layout.space.dynamic200,
                    end = FirefoxTheme.layout.space.dynamic200,
                )

            when (selectedTab) {
                NewsHubTab.ANIME -> AnimeTabContent(
                    modifier = contentModifier,
                    items = animeItems,
                    isLoading = isLoading,
                    onRetry = { loadActive(force = true, tab = NewsHubTab.ANIME) },
                    onOpenArticle = onOpenArticle,
                )
                NewsHubTab.MANGA -> MangaTabContent(
                    modifier = contentModifier,
                    items = mangaItems,
                    isLoading = isLoading,
                    onRetry = { loadActive(force = true, tab = NewsHubTab.MANGA) },
                    onOpenArticle = onOpenArticle,
                )
                NewsHubTab.UPCOMING -> UpcomingTabContent(
                    modifier = contentModifier,
                    genre = selectedGenre,
                    items = upcomingItems,
                    isLoading = isLoading,
                    onRetry = { loadActive(force = true, tab = NewsHubTab.UPCOMING, genre = selectedGenre) },
                    onOpenArticle = onOpenArticle,
                )
                NewsHubTab.CUSTOM -> CustomTabContent(
                    modifier = contentModifier,
                    sources = customSources,
                    items = customItems,
                    isLoading = isLoading,
                    onAddSource = { showAddSourceDialog = true },
                    onRetry = { loadActive(force = true, tab = NewsHubTab.CUSTOM, sourceId = selectedSourceId) },
                    onOpenArticle = onOpenArticle,
                )
            }
        }
    }

    if (showAddSourceDialog) {
        AddNewsSourceDialog(
            onDismiss = { showAddSourceDialog = false },
            onAdded = { added ->
                showAddSourceDialog = false
                selectedTab = NewsHubTab.CUSTOM
                selectedSourceId = added.id
                loadActive(force = true, tab = NewsHubTab.CUSTOM, sourceId = added.id)
            },
        )
    }

    if (showManageSourcesDialog) {
        ManageNewsSourcesDialog(
            sources = customSources,
            onDismiss = { showManageSourcesDialog = false },
            onAddNew = {
                showManageSourcesDialog = false
                showAddSourceDialog = true
            },
            onRemove = { id ->
                scope.launch {
                    AnimeNewsRepository.removeCustomSource(context, id)
                    if (selectedSourceId == id) selectedSourceId = null
                    loadActive(force = false, tab = NewsHubTab.CUSTOM, sourceId = selectedSourceId)
                }
            },
        )
    }
}

@Composable
private fun AnimeTabContent(
    modifier: Modifier,
    items: List<AnimeNewsItem>,
    isLoading: Boolean,
    onRetry: () -> Unit,
    onOpenArticle: (String) -> Unit,
) {
    when {
        isLoading && items.isEmpty() -> LoadingState(modifier)
        items.isEmpty() -> EmptyRetryState(modifier, "Could not load anime news right now.", onRetry)
        else -> {
            val windowSizeClass = FirefoxTheme.windowSize
            val columnCount = when (windowSizeClass) {
                AcornWindowSize.Small -> 1
                AcornWindowSize.Medium -> 2
                AcornWindowSize.Large -> 3
            }
            val verticalPadding = if (windowSizeClass != AcornWindowSize.Small) 16.dp else 12.dp
            LazyVerticalGrid(
                columns = GridCells.Fixed(columnCount),
                modifier = modifier,
                contentPadding = PaddingValues(top = 12.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(verticalPadding),
                horizontalArrangement = Arrangement.spacedBy(16.dp, alignment = Alignment.CenterHorizontally),
            ) {
                items(items, key = { it.link }) { article ->
                    AnimeNewsStoryCard(item = article, onClick = { onOpenArticle(article.link) })
                }
            }
        }
    }
}

@Composable
private fun MangaTabContent(
    modifier: Modifier,
    items: List<MangaNewsItem>,
    isLoading: Boolean,
    onRetry: () -> Unit,
    onOpenArticle: (String) -> Unit,
) {
    when {
        isLoading && items.isEmpty() -> LoadingState(modifier)
        items.isEmpty() -> EmptyRetryState(modifier, "Could not load manga news right now.", onRetry)
        else -> {
            LazyColumn(
                modifier = modifier,
                contentPadding = PaddingValues(top = 12.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(items, key = { it.link }) { item ->
                    MangaNewsCard(item = item, onClick = { onOpenArticle(item.link) })
                }
            }
        }
    }
}

@Composable
private fun UpcomingTabContent(
    modifier: Modifier,
    genre: String,
    items: List<UpcomingAnimeItem>,
    isLoading: Boolean,
    onRetry: () -> Unit,
    onOpenArticle: (String) -> Unit,
) {
    when {
        isLoading && items.isEmpty() -> LoadingState(modifier)
        items.isEmpty() -> EmptyRetryState(modifier, "No upcoming $genre anime dates found right now.", onRetry)
        else -> {
            LazyColumn(
                modifier = modifier,
                contentPadding = PaddingValues(top = 2.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(items, key = { it.id }) { anime ->
                    UpcomingAnimeCard(item = anime, onClick = { onOpenArticle(anime.siteUrl) })
                }
            }
        }
    }
}

@Composable
private fun CustomTabContent(
    modifier: Modifier,
    sources: List<CustomNewsSource>,
    items: List<CustomNewsArticle>,
    isLoading: Boolean,
    onAddSource: () -> Unit,
    onRetry: () -> Unit,
    onOpenArticle: (String) -> Unit,
) {
    when {
        sources.isEmpty() -> {
            Column(
                modifier = modifier,
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = "Follow any RSS or Atom news source right inside Kitsune Vault.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = FirefoxTheme.typography.body2,
                    modifier = Modifier.padding(bottom = 12.dp),
                )
                Button(onClick = onAddSource) {
                    Text("+ Add News Source")
                }
            }
        }
        isLoading && items.isEmpty() -> LoadingState(modifier)
        items.isEmpty() -> EmptyRetryState(modifier, "No stories loaded from this feed yet.", onRetry)
        else -> {
            LazyColumn(
                modifier = modifier,
                contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(items, key = { "${it.sourceId}:${it.link}" }) { article ->
                    CustomNewsCard(item = article, onClick = { onOpenArticle(article.link) })
                }
            }
        }
    }
}

@Composable
private fun LoadingState(modifier: Modifier) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        CircularProgressIndicator(modifier = Modifier.size(32.dp))
    }
}

@Composable
private fun EmptyRetryState(modifier: Modifier, message: String, onRetry: () -> Unit) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = message,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = FirefoxTheme.typography.body2,
        )
        TextButton(onClick = onRetry) {
            Text(text = "Retry")
        }
    }
}

@Composable
private fun AnimeNewsStoryCard(
    item: AnimeNewsItem,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    val thumb by produceState<Bitmap?>(initialValue = null, item.thumbnailUrl) {
        value = AnimeNewsRepository.loadThumbnail(context, item.thumbnailUrl)
    }

    Card(
        onClick = onClick,
        shape = MaterialTheme.shapes.small,
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        colors = CardDefaults.cardColors(containerColor = WallpaperTheme.cardBackgroundColor),
    ) {
        Column(modifier = Modifier.padding(8.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(345f / 180f)
                    .clip(MaterialTheme.shapes.small),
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
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = if (item.source == "MyAnimeList") "MyAnimeList" else "Anime News",
                                color = Color(0xFFC4B5FD),
                                fontWeight = FontWeight.Bold,
                                style = FirefoxTheme.typography.headline7,
                            )
                        }
                    }
                }
            }

            Column(
                modifier = Modifier.padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = item.title,
                    overflow = TextOverflow.Ellipsis,
                    maxLines = 2,
                    style = FirefoxTheme.typography.headline7,
                )
                if (item.summary.isNotBlank()) {
                    Text(
                        text = item.summary,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        overflow = TextOverflow.Ellipsis,
                        maxLines = 2,
                        style = FirefoxTheme.typography.body2,
                    )
                }
                Text(
                    text = item.relativeTime(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    overflow = TextOverflow.Ellipsis,
                    maxLines = 1,
                    style = FirefoxTheme.typography.subtitle1,
                )
            }
        }
    }
}

@Composable
private fun MangaNewsCard(
    item: MangaNewsItem,
    onClick: () -> Unit,
) {
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        colors = CardDefaults.cardColors(containerColor = WallpaperTheme.cardBackgroundColor),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = RoundedCornerShape(6.dp),
                ) {
                    Text(
                        text = item.category,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        style = FirefoxTheme.typography.caption,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
                Text(
                    text = item.relativeTime(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    overflow = TextOverflow.Ellipsis,
                    maxLines = 1,
                    style = FirefoxTheme.typography.caption,
                )
            }
            Text(
                text = item.title,
                overflow = TextOverflow.Ellipsis,
                maxLines = 2,
                style = FirefoxTheme.typography.headline7,
            )
            if (item.summary.isNotBlank()) {
                Text(
                    text = item.summary,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    overflow = TextOverflow.Ellipsis,
                    maxLines = 2,
                    style = FirefoxTheme.typography.body2,
                )
            }
        }
    }
}

@Composable
private fun CustomNewsCard(
    item: CustomNewsArticle,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    val thumb by produceState<Bitmap?>(initialValue = null, item.thumbnailUrl) {
        value = AnimeNewsRepository.loadThumbnail(context, item.thumbnailUrl)
    }

    Card(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        colors = CardDefaults.cardColors(containerColor = WallpaperTheme.cardBackgroundColor),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val bmp = thumb
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(72.dp)
                        .clip(RoundedCornerShape(10.dp)),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    shape = RoundedCornerShape(6.dp),
                ) {
                    Text(
                        text = item.relativeTime(),
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                        style = FirefoxTheme.typography.caption,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                    )
                }
                Text(
                    text = item.title,
                    overflow = TextOverflow.Ellipsis,
                    maxLines = 2,
                    style = FirefoxTheme.typography.headline7,
                )
                if (item.summary.isNotBlank()) {
                    Text(
                        text = item.summary,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        overflow = TextOverflow.Ellipsis,
                        maxLines = 2,
                        style = FirefoxTheme.typography.body2,
                    )
                }
            }
        }
    }
}

@Composable
private fun UpcomingAnimeCard(
    item: UpcomingAnimeItem,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    val cover by produceState<Bitmap?>(initialValue = null, item.coverUrl) {
        value = AnimeNewsRepository.loadThumbnail(context, item.coverUrl)
    }

    Card(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        colors = CardDefaults.cardColors(containerColor = WallpaperTheme.cardBackgroundColor),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .width(64.dp)
                    .height(88.dp)
                    .clip(RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center,
            ) {
                val bmp = cover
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
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = item.format.take(5),
                                color = Color(0xFFC4B5FD),
                                fontWeight = FontWeight.Bold,
                                style = FirefoxTheme.typography.caption,
                            )
                        }
                    }
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = item.title,
                    overflow = TextOverflow.Ellipsis,
                    maxLines = 2,
                    style = FirefoxTheme.typography.headline7,
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(8.dp),
                    ) {
                        Text(
                            text = item.releaseDateLabel,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            style = FirefoxTheme.typography.caption,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        shape = RoundedCornerShape(6.dp),
                    ) {
                        Text(
                            text = item.format,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = FirefoxTheme.typography.caption,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }

                if (item.genres.isNotEmpty()) {
                    Text(
                        text = item.genres.take(3).joinToString(" • "),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        overflow = TextOverflow.Ellipsis,
                        maxLines = 1,
                        style = FirefoxTheme.typography.caption,
                    )
                }
            }
        }
    }
}

@Composable
internal fun AddNewsSourceDialog(
    onDismiss: () -> Unit,
    onAdded: (CustomNewsSource) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add News Source") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Paste any RSS or Atom feed URL:",
                    style = FirefoxTheme.typography.caption,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(AnimeNewsRepository.PRESET_SOURCES) { (presetName, presetUrl) ->
                        FilterChip(
                            selected = url == presetUrl,
                            onClick = {
                                name = presetName
                                url = presetUrl
                                error = null
                            },
                            label = { Text(presetName, maxLines = 1) },
                        )
                    }
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it
                        error = null
                    },
                    label = { Text("Source name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = {
                        url = it
                        error = null
                    },
                    label = { Text("RSS / Atom URL (https://...)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                error?.let {
                    Text(
                        text = it,
                        color = MaterialTheme.colorScheme.error,
                        style = FirefoxTheme.typography.caption,
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                scope.launch {
                    val result = AnimeNewsRepository.addCustomSource(context, name, url)
                    result.onSuccess(onAdded).onFailure {
                        error = it.message ?: "Could not add feed"
                    }
                }
            }) {
                Text("Add")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}

@Composable
internal fun ManageNewsSourcesDialog(
    sources: List<CustomNewsSource>,
    onDismiss: () -> Unit,
    onAddNew: () -> Unit,
    onRemove: (String) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Custom News Sources") },
        text = {
            if (sources.isEmpty()) {
                Text(
                    text = "No custom RSS/Atom sources added yet.",
                    style = FirefoxTheme.typography.body2,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    sources.forEach { src ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = src.name,
                                    style = FirefoxTheme.typography.body2,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = src.url,
                                    style = FirefoxTheme.typography.caption,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            TextButton(onClick = { onRemove(src.id) }) {
                                Text("Remove", color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            OutlinedButton(onClick = onAddNew) {
                Text("+ Add")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Done")
            }
        },
    )
}

@Composable
@FlexibleWindowLightDarkPreview
private fun StoriesScreenPreviews() {
    FirefoxTheme {
        StoriesScreen(
            state = ContentRecommendationsState(pocketStories = FakeHomepagePreview.stories()),
            interactor = FakeHomepagePreview.storiesInteractor,
            onNavigationIconClick = {},
        )
    }
}
