package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Subscriptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.model.FavoriteVideo
import com.example.data.model.PlaylistVideoItem
import com.example.data.model.Subscription
import com.example.data.model.UiState
import com.example.data.model.UserPlaylist
import com.example.data.model.VideoSummary
import com.example.data.model.WatchHistoryItem
import com.example.ui.components.CompactVideoRow
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ErrorRetryCard

@Composable
fun LibraryScreen(
    historyState: UiState<List<WatchHistoryItem>>,
    favoritesState: UiState<List<FavoriteVideo>>,
    playlistsState: UiState<List<UserPlaylist>>,
    subscriptionsState: UiState<List<Subscription>>,
    selectedPlaylistId: String?,
    selectedPlaylistItemsState: UiState<List<PlaylistVideoItem>>,
    onVideoClick: (VideoSummary, Long) -> Unit,
    onRemoveHistory: (String) -> Unit,
    onToggleFavorite: (FavoriteVideo) -> Unit,
    onCreatePlaylist: (String, String) -> Unit,
    onDeletePlaylist: (String) -> Unit,
    onOpenPlaylist: (String?) -> Unit,
    onRemovePlaylistItem: (String, String) -> Unit,
    onChannelClick: (String) -> Unit,
    onUnsubscribe: (Subscription) -> Unit,
    modifier: Modifier = Modifier,
) {
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var showCreatePlaylistDialog by remember { mutableStateOf(false) }

    if (selectedPlaylistId != null) {
        BackHandler { onOpenPlaylist(null) }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        if (selectedPlaylistId != null) {
            val playlistTitle = (playlistsState as? UiState.Success)?.data
                ?.firstOrNull { it.id == selectedPlaylistId }?.name ?: "قائمة التشغيل"

            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = { onOpenPlaylist(null) }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "رجوع")
                    }
                    Text(
                        text = playlistTitle,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                }

                when (selectedPlaylistItemsState) {
                    is UiState.Loading -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }
                    is UiState.Error -> {
                        ErrorRetryCard(message = selectedPlaylistItemsState.message, onRetry = {})
                    }
                    is UiState.Success -> {
                        val items = selectedPlaylistItemsState.data
                        if (items.isEmpty()) {
                            EmptyStateCard(
                                icon = Icons.Filled.PlaylistPlay,
                                title = "القائمة فارغة",
                                subtitle = "أضف فيديوهات من صفحة المشغل لتظهر هنا.",
                            )
                        } else {
                            LazyColumn(
                                contentPadding = PaddingValues(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                items(items, key = { it.id }) { item ->
                                    CompactVideoRow(
                                        video = item.toVideoSummary(),
                                        onClick = { onVideoClick(item.toVideoSummary(), 0L) },
                                        trailingAction = {
                                            IconButton(
                                                onClick = { onRemovePlaylistItem(selectedPlaylistId, item.id) },
                                            ) {
                                                Icon(
                                                    Icons.Filled.DeleteOutline,
                                                    contentDescription = "حذف من القائمة",
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        } else {
            Column(modifier = Modifier.fillMaxSize()) {
                Text(
                    text = "مكتبتي السحابية",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                )

                val tabs = listOf("سجل المشاهدة", "المفضلة", "قوائم التشغيل", "الاشتراكات")
                ScrollableTabRow(
                    selectedTabIndex = selectedTab,
                    containerColor = MaterialTheme.colorScheme.background,
                    contentColor = MaterialTheme.colorScheme.primary,
                    edgePadding = 16.dp,
                ) {
                    tabs.forEachIndexed { index, title ->
                        Tab(
                            selected = selectedTab == index,
                            onClick = { selectedTab = index },
                            text = { Text(title) },
                            modifier = Modifier.testTag("library_tab_$index"),
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                when (selectedTab) {
                    0 -> HistoryTab(
                        state = historyState,
                        onVideoClick = onVideoClick,
                        onRemove = onRemoveHistory,
                    )
                    1 -> FavoritesTab(
                        state = favoritesState,
                        onVideoClick = { onVideoClick(it.toVideoSummary(), 0L) },
                        onRemove = onToggleFavorite,
                    )
                    2 -> PlaylistsTab(
                        state = playlistsState,
                        onOpenPlaylist = onOpenPlaylist,
                        onDeletePlaylist = onDeletePlaylist,
                    )
                    3 -> SubscriptionsTab(
                        state = subscriptionsState,
                        onChannelClick = onChannelClick,
                        onUnsubscribe = onUnsubscribe,
                    )
                }
            }

            if (selectedTab == 2) {
                FloatingActionButton(
                    onClick = { showCreatePlaylistDialog = true },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 20.dp, bottom = 92.dp)
                        .testTag("fab_create_playlist"),
                ) {
                    Icon(Icons.Filled.Add, contentDescription = "إنشاء قائمة تشغيل")
                }
            }
        }
    }

    if (showCreatePlaylistDialog) {
        CreatePlaylistDialog(
            onDismiss = { showCreatePlaylistDialog = false },
            onCreate = { name, desc ->
                onCreatePlaylist(name, desc)
                showCreatePlaylistDialog = false
            },
        )
    }
}

@Composable
private fun HistoryTab(
    state: UiState<List<WatchHistoryItem>>,
    onVideoClick: (VideoSummary, Long) -> Unit,
    onRemove: (String) -> Unit,
) {
    when (state) {
        is UiState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        is UiState.Error -> ErrorRetryCard(message = state.message, onRetry = {})
        is UiState.Success -> {
            val items = state.data
            if (items.isEmpty()) {
                EmptyStateCard(
                    icon = Icons.Filled.History,
                    title = "سجل المشاهدة فارغ",
                    subtitle = "ستظهر الفيديوهات التي تشاهدها هنا مع حفظ موضع التوقف.",
                )
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(items, key = { it.id }) { item ->
                        val fraction = if (item.durationSeconds > 0) {
                            (item.positionSeconds.toFloat() / item.durationSeconds.toFloat()).coerceIn(0f, 1f)
                        } else null
                        CompactVideoRow(
                            video = item.toVideoSummary(),
                            onClick = { onVideoClick(item.toVideoSummary(), item.positionSeconds) },
                            resumeProgressFraction = fraction,
                            trailingAction = {
                                IconButton(onClick = { onRemove(item.id) }) {
                                    Icon(
                                        Icons.Filled.DeleteOutline,
                                        contentDescription = "حذف من السجل",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FavoritesTab(
    state: UiState<List<FavoriteVideo>>,
    onVideoClick: (FavoriteVideo) -> Unit,
    onRemove: (FavoriteVideo) -> Unit,
) {
    when (state) {
        is UiState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        is UiState.Error -> ErrorRetryCard(message = state.message, onRetry = {})
        is UiState.Success -> {
            val items = state.data
            if (items.isEmpty()) {
                EmptyStateCard(
                    icon = Icons.Filled.Favorite,
                    title = "لا توجد فيديوهات في المفضلة",
                    subtitle = "اضغط على أيقونة القلب أثناء المشاهدة لحفظ الفيديو هنا.",
                )
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(items, key = { it.id }) { item ->
                        CompactVideoRow(
                            video = item.toVideoSummary(),
                            onClick = { onVideoClick(item) },
                            trailingAction = {
                                IconButton(onClick = { onRemove(item) }) {
                                    Icon(
                                        Icons.Filled.DeleteOutline,
                                        contentDescription = "إزالة من المفضلة",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaylistsTab(
    state: UiState<List<UserPlaylist>>,
    onOpenPlaylist: (String) -> Unit,
    onDeletePlaylist: (String) -> Unit,
) {
    when (state) {
        is UiState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        is UiState.Error -> ErrorRetryCard(message = state.message, onRetry = {})
        is UiState.Success -> {
            val items = state.data
            if (items.isEmpty()) {
                EmptyStateCard(
                    icon = Icons.Filled.PlaylistPlay,
                    title = "لا توجد قوائم تشغيل",
                    subtitle = "أنشئ قوائم تشغيل منظمة لفيديوهاتك المفضلة.",
                )
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(items, key = { it.id }) { playlist ->
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenPlaylist(playlist.id) }
                                .testTag("playlist_card_${playlist.id}"),
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(MaterialTheme.colorScheme.primaryContainer),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        Icons.Filled.PlaylistPlay,
                                        contentDescription = playlist.name,
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = playlist.name,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    val subText = buildString {
                                        append("${playlist.itemCount} فيديو")
                                        if (playlist.description.isNotBlank()) append(" • ${playlist.description}")
                                    }
                                    Text(
                                        text = subText,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                IconButton(onClick = { onDeletePlaylist(playlist.id) }) {
                                    Icon(
                                        Icons.Filled.DeleteOutline,
                                        contentDescription = "حذف القائمة",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SubscriptionsTab(
    state: UiState<List<Subscription>>,
    onChannelClick: (String) -> Unit,
    onUnsubscribe: (Subscription) -> Unit,
) {
    when (state) {
        is UiState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        is UiState.Error -> ErrorRetryCard(message = state.message, onRetry = {})
        is UiState.Success -> {
            val items = state.data
            if (items.isEmpty()) {
                EmptyStateCard(
                    icon = Icons.Filled.Subscriptions,
                    title = "لا توجد اشتراكات",
                    subtitle = "اشترك في القنوات للوصول السريع إليها من هنا.",
                )
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(items, key = { it.id }) { sub ->
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onChannelClick(sub.id) },
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                AsyncImage(
                                    model = sub.channelAvatarUrl,
                                    contentDescription = sub.channelName,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(46.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.surfaceVariant),
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = sub.channelName,
                                        style = MaterialTheme.typography.titleMedium,
                                    )
                                    if (sub.subscriberCountText.isNotBlank()) {
                                        Text(
                                            text = "${sub.subscriberCountText} مشترك",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                TextButton(onClick = { onUnsubscribe(sub) }) {
                                    Text("إلغاء")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CreatePlaylistDialog(
    onDismiss: () -> Unit,
    onCreate: (String, String) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("إنشاء قائمة تشغيل جديدة") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("اسم القائمة") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("playlist_dialog_name_input"),
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("وصف مختصر (اختياري)") },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.isNotBlank()) onCreate(name, description)
                },
                modifier = Modifier.testTag("playlist_dialog_create_button"),
            ) {
                Text("إنشاء")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("إلغاء")
            }
        },
    )
}
