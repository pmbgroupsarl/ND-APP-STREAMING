package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LiveTv
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.PlaylistPlay
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.R
import com.example.data.firebase.NdCloudRepository
import com.example.data.local.NdLocalDatabase
import com.example.data.model.MediaType
import com.example.data.model.PlaybackRequest
import com.example.data.remote.SourceFetcher
import com.example.ui.auth.signOutUser
import com.example.ui.screens.AiAssistantScreen
import com.example.ui.screens.EpgScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.LiveCatalogScreen
import com.example.ui.screens.MultiViewScreen
import com.example.ui.screens.PlayerScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SourcesScreen
import com.example.ui.screens.VodCatalogScreen

private enum class NdDestination(
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val tag: String
) {
    HOME(R.string.nav_home, Icons.Rounded.Home, Icons.Outlined.Home, "nav_home"),
    LIVE(R.string.nav_live, Icons.Rounded.LiveTv, Icons.Outlined.LiveTv, "nav_live"),
    VOD(R.string.nav_vod, Icons.Rounded.Movie, Icons.Outlined.Movie, "nav_vod"),
    SOURCES(R.string.nav_sources, Icons.Rounded.PlaylistPlay, Icons.Outlined.PlaylistPlay, "nav_sources")
}

private sealed interface NdOverlayScreen {
    data object None : NdOverlayScreen
    data object Epg : NdOverlayScreen
    data object MultiView : NdOverlayScreen
    data object Ai : NdOverlayScreen
    data object Settings : NdOverlayScreen
    data class Player(val request: PlaybackRequest) : NdOverlayScreen
}

@Composable
fun NdAppShell(
    userId: String,
    userEmail: String?
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember { CredentialManager.create(context) }

    val mainViewModel: NdStreamViewModel = viewModel(
        key = userId,
        factory = viewModelFactory {
            initializer {
                val appCtx = context.applicationContext
                NdStreamViewModel(
                    appContext = appCtx,
                    cloudRepo = NdCloudRepository(appCtx),
                    localDb = NdLocalDatabase.getInstance(appCtx),
                    sourceFetcher = SourceFetcher(appCtx)
                )
            }
        }
    )

    val aiViewModel: NdAiViewModel = viewModel(
        key = "ai_$userId",
        factory = viewModelFactory {
            initializer { NdAiViewModel() }
        }
    )

    val playlists by mainViewModel.playlists.collectAsStateWithLifecycle()
    val favorites by mainViewModel.favorites.collectAsStateWithLifecycle()
    val favoriteUrls by mainViewModel.favoriteUrls.collectAsStateWithLifecycle()
    val history by mainViewModel.history.collectAsStateWithLifecycle()
    val preferences by mainViewModel.preferences.collectAsStateWithLifecycle()
    val totalCachedItems by mainViewModel.totalCachedItems.collectAsStateWithLifecycle()
    val status by mainViewModel.status.collectAsStateWithLifecycle()
    val cloudError by mainViewModel.cloudError.collectAsStateWithLifecycle()
    val upcomingEpg by mainViewModel.upcomingEpg.collectAsStateWithLifecycle()

    val liveChannels by mainViewModel.liveChannels.collectAsStateWithLifecycle()
    val liveCategories by mainViewModel.liveCategories.collectAsStateWithLifecycle()
    val liveCategory by mainViewModel.liveCategory.collectAsStateWithLifecycle()
    val liveSearch by mainViewModel.liveSearch.collectAsStateWithLifecycle()

    val vodMode by mainViewModel.vodMode.collectAsStateWithLifecycle()
    val vodItems by mainViewModel.vodItems.collectAsStateWithLifecycle()
    val vodCategories by mainViewModel.vodCategories.collectAsStateWithLifecycle()
    val vodCategory by mainViewModel.vodCategory.collectAsStateWithLifecycle()
    val vodSearch by mainViewModel.vodSearch.collectAsStateWithLifecycle()

    val multiViewStreams by mainViewModel.multiViewStreams.collectAsStateWithLifecycle()
    val assistantState by aiViewModel.assistantState.collectAsStateWithLifecycle()
    val subtitleState by aiViewModel.subtitleState.collectAsStateWithLifecycle()

    var currentTab by remember { mutableStateOf(NdDestination.HOME) }
    var overlay by remember { mutableStateOf<NdOverlayScreen>(NdOverlayScreen.None) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(status) {
        when (val s = status) {
            is NdUiStatus.Info -> {
                snackbarHostState.showSnackbar(s.message)
                mainViewModel.clearStatus()
            }
            is NdUiStatus.Error -> {
                snackbarHostState.showSnackbar(s.message)
                mainViewModel.clearStatus()
            }
            else -> {}
        }
    }

    LaunchedEffect(cloudError) {
        if (!cloudError.isNullOrBlank()) {
            snackbarHostState.showSnackbar(cloudError.orEmpty())
            mainViewModel.clearStatus()
        }
    }

    // Full-screen player bypasses scaffold chrome
    val activeOverlay = overlay
    if (activeOverlay is NdOverlayScreen.Player) {
        val req = activeOverlay.request
        PlayerScreen(
            request = req,
            userAgent = preferences.customUserAgent,
            dataSaverMode = preferences.dataSaverMode,
            isFavorite = favoriteUrls.contains(req.streamUrl),
            subtitleAiState = subtitleState,
            preferredSubtitleLang = preferences.preferredSubtitleLang,
            onToggleFavorite = {
                mainViewModel.toggleFavorite(
                    title = req.title,
                    streamUrl = req.streamUrl,
                    category = req.category,
                    mediaType = req.mediaType,
                    logoUrl = req.logoUrl,
                    tvgId = req.tvgId,
                    sourceId = req.sourceId
                )
            },
            onTranslateCue = { cue, lang -> aiViewModel.translateSubtitles(cue, lang) },
            onSaveProgress = { pos, dur -> mainViewModel.recordPlaybackProgress(req, pos, dur) },
            onBack = { overlay = NdOverlayScreen.None }
        )
        return
    }

    if (activeOverlay != NdOverlayScreen.None) {
        BackHandler { overlay = NdOverlayScreen.None }
    } else if (currentTab != NdDestination.HOME) {
        BackHandler { currentTab = NdDestination.HOME }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (!useRail && activeOverlay == NdOverlayScreen.None) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        windowInsets = WindowInsets.navigationBars
                    ) {
                        NdDestination.entries.forEach { dest ->
                            val selected = currentTab == dest
                            NavigationBarItem(
                                selected = selected,
                                onClick = { currentTab = dest },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = stringResource(dest.labelRes)
                                    )
                                },
                                label = { Text(stringResource(dest.labelRes)) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                ),
                                modifier = Modifier.testTag(dest.tag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        NdDestination.entries.forEach { dest ->
                            val selected = activeOverlay == NdOverlayScreen.None && currentTab == dest
                            NavigationRailItem(
                                selected = selected,
                                onClick = {
                                    overlay = NdOverlayScreen.None
                                    currentTab = dest
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = stringResource(dest.labelRes)
                                    )
                                },
                                label = { Text(stringResource(dest.labelRes)) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer
                                )
                            )
                        }
                        NavigationRailItem(
                            selected = activeOverlay == NdOverlayScreen.Epg,
                            onClick = { overlay = NdOverlayScreen.Epg },
                            icon = { Icon(Icons.Rounded.CalendarMonth, contentDescription = "EPG") },
                            label = { Text("EPG") }
                        )
                        NavigationRailItem(
                            selected = activeOverlay == NdOverlayScreen.MultiView,
                            onClick = { overlay = NdOverlayScreen.MultiView },
                            icon = { Icon(Icons.Rounded.GridView, contentDescription = "Multi") },
                            label = { Text("Multi") }
                        )
                        NavigationRailItem(
                            selected = activeOverlay == NdOverlayScreen.Ai,
                            onClick = { overlay = NdOverlayScreen.Ai },
                            icon = { Icon(Icons.Rounded.AutoAwesome, contentDescription = "IA") },
                            label = { Text("IA") }
                        )
                        NavigationRailItem(
                            selected = activeOverlay == NdOverlayScreen.Settings,
                            onClick = { overlay = NdOverlayScreen.Settings },
                            icon = { Icon(Icons.Rounded.Settings, contentDescription = "Réglages") },
                            label = { Text("Réglages") }
                        )
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    when (activeOverlay) {
                        NdOverlayScreen.Epg -> EpgScreen(
                            programs = upcomingEpg,
                            onBack = { overlay = NdOverlayScreen.None },
                            onLoadXmltv = { url -> mainViewModel.refreshEpgFromUrl("manual_epg", url) }
                        )
                        NdOverlayScreen.MultiView -> MultiViewScreen(
                            streams = multiViewStreams,
                            userAgent = preferences.customUserAgent,
                            onBack = { overlay = NdOverlayScreen.None },
                            onOpenFullscreen = { req -> overlay = NdOverlayScreen.Player(req) },
                            onRemoveStream = { mainViewModel.removeFromMultiView(it) }
                        )
                        NdOverlayScreen.Ai -> AiAssistantScreen(
                            assistantState = assistantState,
                            subtitleState = subtitleState,
                            preferredLang = preferences.preferredSubtitleLang,
                            getCatalogSample = { mainViewModel.getCatalogSampleForAi() },
                            onAskAssistant = { p, sample -> aiViewModel.askAssistant(p, sample) },
                            onTranslateSubtitles = { txt, lang -> aiViewModel.translateSubtitles(txt, lang) },
                            onBack = { overlay = NdOverlayScreen.None }
                        )
                        NdOverlayScreen.Settings -> SettingsScreen(
                            userEmail = userEmail,
                            preferences = preferences,
                            onBack = { overlay = NdOverlayScreen.None },
                            onUpdateParental = { enabled, newPin ->
                                mainViewModel.updatePreferences(parentalEnabled = enabled, newPinPlain = newPin)
                            },
                            onToggleDataSaver = { saver ->
                                mainViewModel.updatePreferences(dataSaverMode = saver)
                            },
                            onUpdateUserAgent = { ua ->
                                mainViewModel.updatePreferences(customUserAgent = ua)
                            },
                            onUpdateSubtitleLang = { lang ->
                                mainViewModel.updatePreferences(preferredSubtitleLang = lang)
                            },
                            onSignOut = {
                                signOutUser(credentialManager, scope)
                            }
                        )
                        NdOverlayScreen.None, is NdOverlayScreen.Player -> {
                            when (currentTab) {
                                NdDestination.HOME -> HomeScreen(
                                    sourceCount = playlists.size,
                                    cachedItemCount = totalCachedItems,
                                    favorites = favorites,
                                    history = history,
                                    onPlayStream = { req -> overlay = NdOverlayScreen.Player(req) },
                                    onOpenSources = { currentTab = NdDestination.SOURCES },
                                    onOpenEpg = { overlay = NdOverlayScreen.Epg },
                                    onOpenMultiView = { overlay = NdOverlayScreen.MultiView },
                                    onOpenAi = { overlay = NdOverlayScreen.Ai },
                                    onOpenSettings = { overlay = NdOverlayScreen.Settings }
                                )
                                NdDestination.LIVE -> LiveCatalogScreen(
                                    items = liveChannels,
                                    categories = liveCategories,
                                    selectedCategory = liveCategory,
                                    searchQuery = liveSearch,
                                    favoriteUrls = favoriteUrls,
                                    isCategoryLocked = { mainViewModel.isCategorySensitive(it) },
                                    onVerifyPin = { mainViewModel.verifyParentalPin(it) },
                                    onCategoryChange = { mainViewModel.setLiveFilter(category = it) },
                                    onSearchChange = { mainViewModel.setLiveFilter(search = it) },
                                    onPlay = { req -> overlay = NdOverlayScreen.Player(req) },
                                    onToggleFavorite = { ch ->
                                        mainViewModel.toggleFavorite(
                                            title = ch.title,
                                            streamUrl = ch.streamUrl,
                                            category = ch.category,
                                            mediaType = MediaType.LIVE,
                                            logoUrl = ch.logoUrl,
                                            tvgId = ch.tvgId,
                                            sourceId = ch.sourceId
                                        )
                                    },
                                    onAddMultiView = { req -> mainViewModel.addToMultiView(req) },
                                    onOpenSources = { currentTab = NdDestination.SOURCES }
                                )
                                NdDestination.VOD -> VodCatalogScreen(
                                    mode = vodMode,
                                    onModeChange = { mainViewModel.setVodMode(it) },
                                    items = vodItems,
                                    categories = vodCategories,
                                    selectedCategory = vodCategory,
                                    searchQuery = vodSearch,
                                    favoriteUrls = favoriteUrls,
                                    isCategoryLocked = { mainViewModel.isCategorySensitive(it) },
                                    onVerifyPin = { mainViewModel.verifyParentalPin(it) },
                                    onCategoryChange = { mainViewModel.setVodFilter(category = it) },
                                    onSearchChange = { mainViewModel.setVodFilter(search = it) },
                                    onPlay = { req -> overlay = NdOverlayScreen.Player(req) },
                                    onToggleFavorite = { media ->
                                        mainViewModel.toggleFavorite(
                                            title = media.title,
                                            streamUrl = media.streamUrl,
                                            category = media.category,
                                            mediaType = vodMode,
                                            logoUrl = media.logoUrl,
                                            sourceId = media.sourceId
                                        )
                                    },
                                    onOpenSources = { currentTab = NdDestination.SOURCES }
                                )
                                NdDestination.SOURCES -> SourcesScreen(
                                    sources = playlists,
                                    status = status,
                                    onImportLocalFile = { uri, name -> mainViewModel.importLocalFile(uri, name) },
                                    onImportRemoteUrl = { name, url, epg, hrs ->
                                        mainViewModel.importRemoteUrl(name, url, epg, hrs)
                                    },
                                    onImportXtream = { name, server, user, pass ->
                                        mainViewModel.importXtreamSource(name, server, user, pass)
                                    },
                                    onSaveStalker = { name, url, mac ->
                                        mainViewModel.saveStalkerSource(name, url, mac)
                                    },
                                    onRefreshSource = { mainViewModel.refreshSource(it) },
                                    onDeleteSource = { mainViewModel.deleteSource(it) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
