package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.app.PictureInPictureModeChangedInfo
import androidx.core.content.ContextCompat
import androidx.core.util.Consumer
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.firebase.UserLibraryRepository
import com.example.data.firebase.authStateFlow
import com.example.data.firebase.signOutUser
import com.example.data.model.UiState
import com.example.data.model.UserPreferences
import com.example.data.model.VideoSummary
import com.example.data.network.SourceFailoverEngine
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.ChannelScreen
import com.example.ui.screens.ExpandedPlayerSheet
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.MiniPlayerBar
import com.example.ui.screens.SearchScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.SafiPlayTheme
import com.example.viewmodel.DiscoveryViewModel
import com.example.viewmodel.LibraryViewModel
import com.example.viewmodel.PlayerViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

private enum class MainTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String,
) {
    HOME("الرئيسية", Icons.Filled.Home, Icons.Outlined.Home, "nav_home"),
    SEARCH("البحث", Icons.Filled.Search, Icons.Outlined.Search, "nav_search"),
    LIBRARY("المكتبة", Icons.Filled.VideoLibrary, Icons.Outlined.VideoLibrary, "nav_library"),
    SETTINGS("الإعدادات", Icons.Filled.Settings, Icons.Outlined.Settings, "nav_settings"),
}

class MainActivity : ComponentActivity() {

    private var deepLinkVideoId by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        extractIncomingVideo(intent)
        setContent {
            SafiPlayTheme {
                SafiPlayRoot(
                    deepLinkVideoId = deepLinkVideoId,
                    onConsumeDeepLink = { deepLinkVideoId = null },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        extractIncomingVideo(intent)
    }

    private fun extractIncomingVideo(intent: Intent?) {
        val dataString = intent?.dataString ?: return
        val extracted = SourceFailoverEngine.extractYouTubeVideoId(dataString)
        if (!extracted.isNullOrBlank()) {
            deepLinkVideoId = extracted
        }
    }
}

@Composable
private fun SafiPlayRoot(
    deepLinkVideoId: String?,
    onConsumeDeepLink: () -> Unit,
) {
    val auth = Firebase.auth
    val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)
    val user = currentUser

    if (user == null) {
        AuthScreen(onAuthSuccess = {})
    } else {
        androidx.compose.runtime.key(user.uid) {
            AuthenticatedAppShell(
                currentUserId = user.uid,
                userEmail = user.email.orEmpty(),
                userName = user.displayName.orEmpty(),
                deepLinkVideoId = deepLinkVideoId,
                onConsumeDeepLink = onConsumeDeepLink,
            )
        }
    }
}

@Composable
private fun AuthenticatedAppShell(
    currentUserId: String,
    userEmail: String,
    userName: String,
    deepLinkVideoId: String?,
    onConsumeDeepLink: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val sourceEngine = remember { SourceFailoverEngine() }
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val libraryViewModel: LibraryViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                val dbId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(dbId)
                LibraryViewModel(
                    repository = UserLibraryRepository(db),
                    currentUserId = currentUserId,
                    displayName = userName,
                )
            }
        },
    )

    val discoveryViewModel: DiscoveryViewModel = viewModel(
        key = "discovery_$currentUserId",
        factory = viewModelFactory {
            initializer { DiscoveryViewModel(sourceEngine) }
        },
    )

    val playerViewModel: PlayerViewModel = viewModel(
        key = "player_$currentUserId",
        factory = viewModelFactory {
            initializer { PlayerViewModel(sourceEngine) }
        },
    )

    // Track PiP mode changes cleanly
    var isInPipMode by remember { mutableStateOf(false) }
    DisposableEffect(context) {
        val activity = context as? ComponentActivity
        val listener = Consumer<PictureInPictureModeChangedInfo> { info ->
            isInPipMode = info.isInPictureInPictureMode
        }
        activity?.addOnPictureInPictureModeChangedListener(listener)
        onDispose { activity?.removeOnPictureInPictureModeChangedListener(listener) }
    }

    // Request POST_NOTIFICATIONS runtime permission on Android 13+ when starting playback
    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ -> }

    fun ensureNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    LaunchedEffect(Unit) {
        playerViewModel.attachController(context) { video, posSeconds ->
            libraryViewModel.saveWatchProgress(video, posSeconds)
        }
    }

    LaunchedEffect(libraryViewModel) {
        libraryViewModel.messages.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    // State collections
    val prefsState by libraryViewModel.preferences.collectAsStateWithLifecycle()
    val preferences = (prefsState as? UiState.Success)?.data ?: UserPreferences(userId = currentUserId)
    val subscriptionsState by libraryViewModel.subscriptions.collectAsStateWithLifecycle()
    val historyState by libraryViewModel.history.collectAsStateWithLifecycle()
    val favoritesState by libraryViewModel.favorites.collectAsStateWithLifecycle()
    val playlistsState by libraryViewModel.playlists.collectAsStateWithLifecycle()
    val selectedPlaylistId by libraryViewModel.selectedPlaylistId.collectAsStateWithLifecycle()
    val selectedPlaylistItemsState by libraryViewModel.selectedPlaylistItems.collectAsStateWithLifecycle()

    LaunchedEffect(preferences) {
        discoveryViewModel.applySourcePreferences(preferences.preferredSourceType, preferences.customInstanceUrl)
        playerViewModel.syncPreferences(
            quality = preferences.preferredQuality,
            sponsorEnabled = preferences.sponsorSkipEnabled,
            categories = preferences.sponsorCategories,
        )
    }

    val trendingState by discoveryViewModel.trendingState.collectAsStateWithLifecycle()
    val selectedCategory by discoveryViewModel.selectedCategory.collectAsStateWithLifecycle()
    val sourceStatus by discoveryViewModel.sourceStatus.collectAsStateWithLifecycle()
    val instances by discoveryViewModel.instances.collectAsStateWithLifecycle()
    val isProbingInstances by discoveryViewModel.isProbingInstances.collectAsStateWithLifecycle()
    val searchQuery by discoveryViewModel.searchQuery.collectAsStateWithLifecycle()
    val searchFilter by discoveryViewModel.searchFilter.collectAsStateWithLifecycle()
    val searchState by discoveryViewModel.searchState.collectAsStateWithLifecycle()
    val recentSearches by discoveryViewModel.recentSearches.collectAsStateWithLifecycle()
    val channelState by discoveryViewModel.channelState.collectAsStateWithLifecycle()

    val mediaController by playerViewModel.mediaController.collectAsStateWithLifecycle()
    val activeVideo by playerViewModel.activeVideo.collectAsStateWithLifecycle()
    val detailsState by playerViewModel.detailsState.collectAsStateWithLifecycle()
    val isPlayerExpanded by playerViewModel.isExpanded.collectAsStateWithLifecycle()
    val isPlaying by playerViewModel.isPlaying.collectAsStateWithLifecycle()
    val currentPositionMs by playerViewModel.currentPositionMs.collectAsStateWithLifecycle()
    val durationMs by playerViewModel.durationMs.collectAsStateWithLifecycle()
    val videoSize by playerViewModel.videoSize.collectAsStateWithLifecycle()
    val selectedQuality by playerViewModel.selectedQuality.collectAsStateWithLifecycle()
    val playbackSpeed by playerViewModel.playbackSpeed.collectAsStateWithLifecycle()
    val audioOnlyMode by playerViewModel.audioOnlyMode.collectAsStateWithLifecycle()
    val subtitlesEnabled by playerViewModel.subtitlesEnabled.collectAsStateWithLifecycle()
    val sponsorSegments by playerViewModel.sponsorSegments.collectAsStateWithLifecycle()
    val skipNotice by playerViewModel.skipNotice.collectAsStateWithLifecycle()

    var currentTab by rememberSaveable { mutableStateOf(MainTab.HOME) }
    var activeChannelId by rememberSaveable { mutableStateOf<String?>(null) }

    fun openVideo(video: VideoSummary, resumeSeconds: Long = 0L) {
        ensureNotificationPermission()
        playerViewModel.openVideo(video, resumeSeconds)
    }

    fun openChannel(channelId: String) {
        if (channelId.isBlank()) return
        activeChannelId = channelId
        discoveryViewModel.loadChannel(channelId)
    }

    LaunchedEffect(deepLinkVideoId) {
        if (!deepLinkVideoId.isNullOrBlank()) {
            openVideo(
                VideoSummary(
                    id = deepLinkVideoId,
                    title = "جاري تحميل الفيديو...",
                    channelId = "",
                    channelName = "",
                    channelAvatarUrl = "",
                    thumbnailUrl = "https://i.ytimg.com/vi/$deepLinkVideoId/hqdefault.jpg",
                    durationSeconds = 0L,
                    views = 0L,
                    uploadedText = "",
                )
            )
            onConsumeDeepLink()
        }
    }

    val favoriteIds = remember(favoritesState) {
        (favoritesState as? UiState.Success)?.data?.map { it.id }?.toSet() ?: emptySet()
    }
    val subscribedIds = remember(subscriptionsState) {
        (subscriptionsState as? UiState.Success)?.data?.map { it.id }?.toSet() ?: emptySet()
    }
    val playlistsList = remember(playlistsState) {
        (playlistsState as? UiState.Success)?.data ?: emptyList()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        if (isInPipMode && activeVideo != null) {
            ExpandedPlayerSheet(
                video = activeVideo!!,
                detailsState = detailsState,
                mediaController = mediaController,
                isPlaying = isPlaying,
                currentPositionMs = currentPositionMs,
                durationMs = durationMs,
                videoSize = videoSize,
                selectedQuality = selectedQuality,
                playbackSpeed = playbackSpeed,
                audioOnlyMode = audioOnlyMode,
                subtitlesEnabled = subtitlesEnabled,
                sponsorSegments = sponsorSegments,
                skipNotice = skipNotice,
                isFavorite = activeVideo!!.id in favoriteIds,
                isSubscribed = activeVideo!!.channelId in subscribedIds,
                playlists = playlistsList,
                isInPipMode = true,
                onCollapse = {},
                onRetry = {},
                onTogglePlayPause = { playerViewModel.togglePlayPause() },
                onSeekTo = { playerViewModel.seekTo(it) },
                onSeekBy = { playerViewModel.seekBy(it) },
                onSelectQuality = {},
                onSelectSpeed = {},
                onToggleAudioOnly = {},
                onToggleSubtitles = {},
                onToggleFavorite = {},
                onToggleSubscribe = {},
                onAddVideoToPlaylist = { _, _ -> },
                onCreatePlaylist = { _, _ -> },
                onRelatedVideoClick = {},
                onChannelClick = {},
                onUndoSponsorSkip = {},
                onDismissSkipNotice = {},
            )
        } else {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val useNavigationRail = maxWidth >= 600.dp

                Scaffold(
                    containerColor = MaterialTheme.colorScheme.background,
                    contentWindowInsets = WindowInsets.safeDrawing,
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    bottomBar = {
                        if (!useNavigationRail && !isPlayerExpanded) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                if (activeVideo != null) {
                                    MiniPlayerBar(
                                        video = activeVideo!!,
                                        isPlaying = isPlaying,
                                        currentPositionMs = currentPositionMs,
                                        durationMs = durationMs,
                                        onExpand = { playerViewModel.expandPlayer() },
                                        onTogglePlayPause = { playerViewModel.togglePlayPause() },
                                        onClose = { playerViewModel.closePlayer() },
                                    )
                                }
                                NavigationBar(
                                    containerColor = MaterialTheme.colorScheme.surface,
                                    tonalElevation = 4.dp,
                                ) {
                                    MainTab.entries.forEach { tab ->
                                        val selected = currentTab == tab && activeChannelId == null
                                        NavigationBarItem(
                                            selected = selected,
                                            onClick = {
                                                activeChannelId = null
                                                currentTab = tab
                                            },
                                            icon = {
                                                Icon(
                                                    imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                    contentDescription = tab.label,
                                                )
                                            },
                                            label = { Text(tab.label) },
                                            modifier = Modifier.testTag(tab.testTag),
                                        )
                                    }
                                }
                            }
                        }
                    },
                ) { innerPadding ->
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding),
                    ) {
                        if (useNavigationRail && !isPlayerExpanded) {
                            NavigationRail(
                                containerColor = MaterialTheme.colorScheme.surface,
                                modifier = Modifier.fillMaxHeight(),
                            ) {
                                MainTab.entries.forEach { tab ->
                                    val selected = currentTab == tab && activeChannelId == null
                                    NavigationRailItem(
                                        selected = selected,
                                        onClick = {
                                            activeChannelId = null
                                            currentTab = tab
                                        },
                                        icon = {
                                            Icon(
                                                imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                contentDescription = tab.label,
                                            )
                                        },
                                        label = { Text(tab.label) },
                                        modifier = Modifier.testTag(tab.testTag),
                                    )
                                }
                            }
                        }

                        Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                            if (activeChannelId != null) {
                                ChannelScreen(
                                    channelId = activeChannelId!!,
                                    channelState = channelState,
                                    isSubscribed = activeChannelId!! in subscribedIds,
                                    onBack = { activeChannelId = null },
                                    onRetry = { discoveryViewModel.loadChannel(activeChannelId!!) },
                                    onToggleSubscribe = { ch ->
                                        libraryViewModel.toggleSubscription(
                                            channelId = ch.id,
                                            channelName = ch.name,
                                            channelAvatarUrl = ch.avatarUrl,
                                            subscriberCountText = ch.subscriberCountText,
                                            currentlySubscribed = ch.id in subscribedIds,
                                        )
                                    },
                                    onVideoClick = { openVideo(it) },
                                )
                            } else {
                                when (currentTab) {
                                    MainTab.HOME -> HomeScreen(
                                        trendingState = trendingState,
                                        selectedCategory = selectedCategory,
                                        subscriptionsState = subscriptionsState,
                                        sourceStatus = sourceStatus,
                                        onSelectCategory = { discoveryViewModel.selectCategory(it) },
                                        onRefresh = { discoveryViewModel.refreshFeed() },
                                        onVideoClick = { openVideo(it) },
                                        onChannelClick = { openChannel(it) },
                                        onSearchClick = { currentTab = MainTab.SEARCH },
                                        onSourcePillClick = { currentTab = MainTab.SETTINGS },
                                    )
                                    MainTab.SEARCH -> SearchScreen(
                                        query = searchQuery,
                                        selectedFilter = searchFilter,
                                        searchState = searchState,
                                        recentSearches = recentSearches,
                                        onQueryChange = { discoveryViewModel.updateSearchQuery(it) },
                                        onFilterChange = { discoveryViewModel.updateSearchFilter(it) },
                                        onExecuteSearch = { discoveryViewModel.executeSearch(it) },
                                        onVideoClick = { openVideo(it) },
                                        onChannelClick = { openChannel(it) },
                                    )
                                    MainTab.LIBRARY -> LibraryScreen(
                                        historyState = historyState,
                                        favoritesState = favoritesState,
                                        playlistsState = playlistsState,
                                        subscriptionsState = subscriptionsState,
                                        selectedPlaylistId = selectedPlaylistId,
                                        selectedPlaylistItemsState = selectedPlaylistItemsState,
                                        onVideoClick = { video, resumePos -> openVideo(video, resumePos) },
                                        onRemoveHistory = { libraryViewModel.removeHistoryItem(it) },
                                        onToggleFavorite = { fav ->
                                            libraryViewModel.toggleFavorite(fav.toVideoSummary(), currentlyFavorite = true)
                                        },
                                        onCreatePlaylist = { name, desc -> libraryViewModel.createPlaylist(name, desc) },
                                        onDeletePlaylist = { libraryViewModel.deletePlaylist(it) },
                                        onOpenPlaylist = { libraryViewModel.openPlaylist(it) },
                                        onRemovePlaylistItem = { plId, vId ->
                                            libraryViewModel.removeVideoFromPlaylist(plId, vId)
                                        },
                                        onChannelClick = { openChannel(it) },
                                        onUnsubscribe = { sub ->
                                            libraryViewModel.toggleSubscription(
                                                channelId = sub.id,
                                                channelName = sub.channelName,
                                                channelAvatarUrl = sub.channelAvatarUrl,
                                                subscriberCountText = sub.subscriberCountText,
                                                currentlySubscribed = true,
                                            )
                                        },
                                    )
                                    MainTab.SETTINGS -> SettingsScreen(
                                        userEmail = userEmail,
                                        userName = userName,
                                        preferences = preferences,
                                        instances = instances,
                                        sourceStatus = sourceStatus,
                                        isProbingInstances = isProbingInstances,
                                        onSelectInstance = { discoveryViewModel.selectInstance(it) },
                                        onProbeInstances = { discoveryViewModel.probeInstances() },
                                        onUpdateQuality = { libraryViewModel.updatePreferences(preferredQuality = it) },
                                        onUpdateSponsorSkip = { libraryViewModel.updatePreferences(sponsorSkipEnabled = it) },
                                        onUpdateSponsorCategories = {
                                            libraryViewModel.updatePreferences(sponsorCategories = it)
                                        },
                                        onUpdateSourceProtocol = {
                                            libraryViewModel.updatePreferences(preferredSourceType = it)
                                        },
                                        onSaveCustomInstance = {
                                            libraryViewModel.updatePreferences(customInstanceUrl = it)
                                        },
                                        onSignOut = {
                                            playerViewModel.closePlayer()
                                            signOutUser(credentialManager, scope)
                                        },
                                    )
                                }
                            }

                            if (useNavigationRail && activeVideo != null && !isPlayerExpanded) {
                                MiniPlayerBar(
                                    video = activeVideo!!,
                                    isPlaying = isPlaying,
                                    currentPositionMs = currentPositionMs,
                                    durationMs = durationMs,
                                    onExpand = { playerViewModel.expandPlayer() },
                                    onTogglePlayPause = { playerViewModel.togglePlayPause() },
                                    onClose = { playerViewModel.closePlayer() },
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .navigationBarsPadding(),
                                )
                            }
                        }
                    }
                }

                // Expanded Player Sheet Overlay
                if (activeVideo != null && isPlayerExpanded) {
                    ExpandedPlayerSheet(
                        video = activeVideo!!,
                        detailsState = detailsState,
                        mediaController = mediaController,
                        isPlaying = isPlaying,
                        currentPositionMs = currentPositionMs,
                        durationMs = durationMs,
                        videoSize = videoSize,
                        selectedQuality = selectedQuality,
                        playbackSpeed = playbackSpeed,
                        audioOnlyMode = audioOnlyMode,
                        subtitlesEnabled = subtitlesEnabled,
                        sponsorSegments = sponsorSegments,
                        skipNotice = skipNotice,
                        isFavorite = activeVideo!!.id in favoriteIds,
                        isSubscribed = activeVideo!!.channelId in subscribedIds,
                        playlists = playlistsList,
                        isInPipMode = false,
                        onCollapse = { playerViewModel.collapsePlayer() },
                        onRetry = { playerViewModel.retryActiveVideo() },
                        onTogglePlayPause = { playerViewModel.togglePlayPause() },
                        onSeekTo = { playerViewModel.seekTo(it) },
                        onSeekBy = { playerViewModel.seekBy(it) },
                        onSelectQuality = { playerViewModel.selectQuality(it) },
                        onSelectSpeed = { playerViewModel.setPlaybackSpeed(it) },
                        onToggleAudioOnly = { playerViewModel.toggleAudioOnlyMode() },
                        onToggleSubtitles = { playerViewModel.toggleSubtitles() },
                        onToggleFavorite = { vid ->
                            libraryViewModel.toggleFavorite(vid, currentlyFavorite = vid.id in favoriteIds)
                        },
                        onToggleSubscribe = { details ->
                            libraryViewModel.toggleSubscription(
                                channelId = details.video.channelId,
                                channelName = details.video.channelName,
                                channelAvatarUrl = details.video.channelAvatarUrl,
                                subscriberCountText = details.subscriberCountText,
                                currentlySubscribed = details.video.channelId in subscribedIds,
                            )
                        },
                        onAddVideoToPlaylist = { plId, vid ->
                            libraryViewModel.addVideoToPlaylist(plId, vid)
                        },
                        onCreatePlaylist = { name, desc ->
                            libraryViewModel.createPlaylist(name, desc)
                        },
                        onRelatedVideoClick = { openVideo(it) },
                        onChannelClick = { openChannel(it) },
                        onUndoSponsorSkip = { playerViewModel.undoSponsorSkip() },
                        onDismissSkipNotice = { playerViewModel.dismissSkipNotice() },
                    )
                }
            }
        }
    }
}
