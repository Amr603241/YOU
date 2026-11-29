package com.example.ui.screens

import android.app.PictureInPictureParams
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ActivityInfo
import android.os.Build
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.ClosedCaptionDisabled
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toAndroidRectF
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.toRect
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.example.data.model.SponsorSegment
import com.example.data.model.UiState
import com.example.data.model.UserPlaylist
import com.example.data.model.VideoPlaybackDetails
import com.example.data.model.VideoSummary
import com.example.data.network.SourceFailoverEngine
import com.example.ui.components.AddToPlaylistDialog
import com.example.ui.components.CompactVideoRow
import com.example.ui.components.ErrorRetryCard
import com.example.ui.components.formatDuration
import com.example.ui.theme.CrimsonPrimary
import com.example.ui.theme.MonoFontFamily
import com.example.viewmodel.SkipNotice

internal fun Context.findActivity(): ComponentActivity {
    var context = this
    while (context is ContextWrapper) {
        if (context is ComponentActivity) return context
        context = context.baseContext
    }
    throw IllegalStateException("Context must be inside an Activity")
}

private fun buildSafePipParams(
    videoSize: VideoSize,
    sourceRect: android.graphics.Rect?,
    autoEnter: Boolean,
): PictureInPictureParams {
    val builder = PictureInPictureParams.Builder()
    if (videoSize != VideoSize.UNKNOWN && videoSize.width > 0 && videoSize.height > 0) {
        val rawRatio = videoSize.width.toFloat() / videoSize.height.toFloat()
        val clampedRatio = rawRatio.coerceIn(1f / 2.39f, 2.39f)
        val w = (clampedRatio * 1000).toInt().coerceAtLeast(100)
        val h = 1000
        builder.setAspectRatio(Rational(w, h))
    } else {
        builder.setAspectRatio(Rational(16, 9))
    }
    if (sourceRect != null && !sourceRect.isEmpty) {
        builder.setSourceRectHint(sourceRect)
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        builder.setAutoEnterEnabled(autoEnter)
    }
    return builder.build()
}

@OptIn(UnstableApi::class)
@Composable
fun ExpandedPlayerSheet(
    video: VideoSummary,
    detailsState: UiState<VideoPlaybackDetails>,
    mediaController: MediaController?,
    isPlaying: Boolean,
    currentPositionMs: Long,
    durationMs: Long,
    videoSize: VideoSize,
    selectedQuality: String,
    playbackSpeed: Float,
    audioOnlyMode: Boolean,
    subtitlesEnabled: Boolean,
    sponsorSegments: List<SponsorSegment>,
    skipNotice: SkipNotice?,
    isFavorite: Boolean,
    isSubscribed: Boolean,
    playlists: List<UserPlaylist>,
    isInPipMode: Boolean,
    onCollapse: () -> Unit,
    onRetry: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSeekBy: (Long) -> Unit,
    onSelectQuality: (String) -> Unit,
    onSelectSpeed: (Float) -> Unit,
    onToggleAudioOnly: () -> Unit,
    onToggleSubtitles: () -> Unit,
    onToggleFavorite: (VideoSummary) -> Unit,
    onToggleSubscribe: (VideoPlaybackDetails) -> Unit,
    onAddVideoToPlaylist: (String, VideoSummary) -> Unit,
    onCreatePlaylist: (String, String) -> Unit,
    onRelatedVideoClick: (VideoSummary) -> Unit,
    onChannelClick: (String) -> Unit,
    onUndoSponsorSkip: () -> Unit,
    onDismissSkipNotice: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var controlsVisible by remember { mutableStateOf(true) }
    var isFullscreen by remember { mutableStateOf(false) }
    var showQualityDialog by remember { mutableStateOf(false) }
    var showSpeedDialog by remember { mutableStateOf(false) }
    var showPlaylistDialog by remember { mutableStateOf(false) }
    var descriptionExpanded by remember { mutableStateOf(false) }
    var lastSourceRect by remember { mutableStateOf<android.graphics.Rect?>(null) }

    val shouldEnterPip = isPlaying && !isInPipMode
    val currentShouldEnterPip by rememberUpdatedState(shouldEnterPip)
    val currentVideoSize by rememberUpdatedState(videoSize)

    // Pre-Android 12 User Leave Hint PiP
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
        DisposableEffect(context) {
            val activity = context.findActivity()
            val listener = Runnable {
                if (currentShouldEnterPip) {
                    activity.enterPictureInPictureMode(
                        buildSafePipParams(currentVideoSize, lastSourceRect, autoEnter = false)
                    )
                }
            }
            activity.addOnUserLeaveHintListener(listener)
            onDispose { activity.removeOnUserLeaveHintListener(listener) }
        }
    }

    BackHandler(enabled = !isInPipMode) {
        if (isFullscreen) {
            isFullscreen = false
            context.findActivity().requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        } else {
            onCollapse()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            if (isFullscreen) {
                runCatching {
                    context.findActivity().requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                }
            }
        }
    }

    val pipModifier = Modifier.onGloballyPositioned { coords ->
        val rect = coords.boundsInWindow().toAndroidRectF().toRect()
        lastSourceRect = rect
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching {
                context.findActivity().setPictureInPictureParams(
                    buildSafePipParams(videoSize, rect, autoEnter = shouldEnterPip)
                )
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .then(if (!isFullscreen && !isInPipMode) Modifier.statusBarsPadding() else Modifier),
    ) {
        // Video Viewport
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (isFullscreen || isInPipMode) Modifier.fillMaxSize()
                    else Modifier.aspectRatio(16f / 9f)
                )
                .background(Color.Black)
                .then(pipModifier)
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { controlsVisible = !controlsVisible },
                        onDoubleTap = { offset ->
                            val halfWidth = size.width / 2f
                            if (offset.x < halfWidth) onSeekBy(-10_000L) else onSeekBy(10_000L)
                        },
                    )
                },
        ) {
            if (audioOnlyMode && !isInPipMode) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    AsyncImage(
                        model = video.thumbnailUrl,
                        contentDescription = video.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.65f)),
                    )
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            Icons.Filled.Headphones,
                            contentDescription = "تشغيل صوتي في الخلفية",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(48.dp),
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "وضع الصوت فقط نشط (توفير البيانات)",
                            style = MaterialTheme.typography.titleSmall,
                            color = Color.White,
                        )
                    }
                }
            } else {
                AndroidView(
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            useController = false
                            keepScreenOn = true
                            player = mediaController
                        }
                    },
                    update = { view ->
                        if (view.player !== mediaController) {
                            view.player = mediaController
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }

            // Loading indicator inside video viewport
            if (detailsState is UiState.Loading && !isInPipMode) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.45f)),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
            }

            // Custom Controls Overlay (hidden in PiP)
            androidx.compose.animation.AnimatedVisibility(
                visible = controlsVisible && !isInPipMode,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.fillMaxSize(),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.48f))
                        .padding(8.dp),
                ) {
                    // Top overlay actions
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.TopCenter),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(
                            onClick = {
                                if (isFullscreen) {
                                    isFullscreen = false
                                    context.findActivity().requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                                } else {
                                    onCollapse()
                                }
                            },
                            modifier = Modifier.testTag("player_collapse_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.KeyboardArrowDown,
                                contentDescription = "تصغير المشغل",
                                tint = Color.White,
                            )
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = onToggleSubtitles,
                                modifier = Modifier.testTag("player_subtitles_button"),
                            ) {
                                Icon(
                                    imageVector = if (subtitlesEnabled) Icons.Filled.ClosedCaption else Icons.Filled.ClosedCaptionDisabled,
                                    contentDescription = "الترجمة",
                                    tint = if (subtitlesEnabled) MaterialTheme.colorScheme.primary else Color.White,
                                )
                            }
                            IconButton(
                                onClick = { showSpeedDialog = true },
                                modifier = Modifier.testTag("player_speed_button"),
                            ) {
                                Icon(Icons.Filled.Speed, contentDescription = "سرعة التشغيل", tint = Color.White)
                            }
                            IconButton(
                                onClick = { showQualityDialog = true },
                                modifier = Modifier.testTag("player_quality_button"),
                            ) {
                                Icon(Icons.Filled.HighQuality, contentDescription = "الجودة", tint = Color.White)
                            }
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                IconButton(
                                    onClick = {
                                        runCatching {
                                            context.findActivity().enterPictureInPictureMode(
                                                buildSafePipParams(videoSize, lastSourceRect, autoEnter = true)
                                            )
                                        }
                                    },
                                    modifier = Modifier.testTag("player_pip_button"),
                                ) {
                                    Icon(
                                        Icons.Filled.PictureInPictureAlt,
                                        contentDescription = "نافذة عائمة",
                                        tint = Color.White,
                                    )
                                }
                            }
                        }
                    }

                    // Center transport controls
                    Row(
                        modifier = Modifier.align(Alignment.Center),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(28.dp),
                    ) {
                        IconButton(
                            onClick = { onSeekBy(-10_000L) },
                            modifier = Modifier.size(48.dp).testTag("player_rewind_button"),
                        ) {
                            Icon(Icons.Filled.Replay10, contentDescription = "تأخير 10 ثوان", tint = Color.White, modifier = Modifier.size(32.dp))
                        }

                        Surface(
                            onClick = onTogglePlayPause,
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.9f),
                            modifier = Modifier.size(58.dp).testTag("player_play_pause_button"),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                    contentDescription = "تشغيل أو إيقاف",
                                    tint = Color.White,
                                    modifier = Modifier.size(34.dp),
                                )
                            }
                        }

                        IconButton(
                            onClick = { onSeekBy(10_000L) },
                            modifier = Modifier.size(48.dp).testTag("player_forward_button"),
                        ) {
                            Icon(Icons.Filled.Forward10, contentDescription = "تقديم 10 ثوان", tint = Color.White, modifier = Modifier.size(32.dp))
                        }
                    }

                    // Bottom seekbar + SponsorBlock markers
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = 6.dp),
                    ) {
                        val totalMs = durationMs.coerceAtLeast(1L)
                        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            if (sponsorSegments.isNotEmpty() && totalMs > 1000L) {
                                Canvas(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .padding(horizontal = 8.dp),
                                ) {
                                    val totalSec = totalMs / 1000f
                                    sponsorSegments.forEach { seg ->
                                        val startFrac = (seg.startSeconds.toFloat() / totalSec).coerceIn(0f, 1f)
                                        val endFrac = (seg.endSeconds.toFloat() / totalSec).coerceIn(0f, 1f)
                                        if (endFrac > startFrac) {
                                            drawRect(
                                                color = seg.category.badgeColor,
                                                topLeft = Offset(size.width * startFrac, 0f),
                                                size = Size(size.width * (endFrac - startFrac), size.height),
                                            )
                                        }
                                    }
                                }
                            }
                            Slider(
                                value = currentPositionMs.toFloat().coerceIn(0f, totalMs.toFloat()),
                                onValueChange = { onSeekTo(it.toLong()) },
                                valueRange = 0f..totalMs.toFloat(),
                                colors = SliderDefaults.colors(
                                    thumbColor = CrimsonPrimary,
                                    activeTrackColor = CrimsonPrimary,
                                    inactiveTrackColor = Color.White.copy(alpha = 0.28f),
                                ),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "${formatDuration(currentPositionMs / 1000)} / ${formatDuration(totalMs / 1000)}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                color = Color.White,
                            )
                            IconButton(
                                onClick = {
                                    val nextFs = !isFullscreen
                                    isFullscreen = nextFs
                                    context.findActivity().requestedOrientation = if (nextFs) {
                                        ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                                    } else {
                                        ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                                    }
                                },
                                modifier = Modifier.testTag("player_fullscreen_button"),
                            ) {
                                Icon(
                                    imageVector = if (isFullscreen) Icons.Filled.FullscreenExit else Icons.Filled.Fullscreen,
                                    contentDescription = "ملء الشاشة",
                                    tint = Color.White,
                                )
                            }
                        }
                    }
                }
            }

            // SponsorBlock Skip Notice Banner
            if (skipNotice != null && !isInPipMode) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                    tonalElevation = 6.dp,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(12.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(skipNotice.segment.category.badgeColor)
                        )
                        Text(
                            text = "تم تخطي ${skipNotice.segment.category.arabicLabel}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        TextButton(onClick = onUndoSponsorSkip) {
                            Text("تراجع", color = MaterialTheme.colorScheme.primary)
                        }
                        IconButton(onClick = onDismissSkipNotice, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Filled.Close, contentDescription = "إغلاق", modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }

        // Video Metadata & Related Videos (hidden in fullscreen and PiP)
        if (!isFullscreen && !isInPipMode) {
            when (detailsState) {
                is UiState.Error -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        ErrorRetryCard(message = detailsState.message, onRetry = onRetry)
                    }
                }
                else -> {
                    val details = (detailsState as? UiState.Success)?.data
                    val activeVideo = details?.video ?: video
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = activeVideo.title,
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    val views = SourceFailoverEngine.formatCount(activeVideo.views)
                                    if (views.isNotBlank()) {
                                        Text(
                                            text = "$views مشاهدة",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    if (details != null) {
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = MaterialTheme.colorScheme.surfaceVariant,
                                        ) {
                                            Text(
                                                text = "${details.activeSourceName} • ${selectedQuality}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.tertiary,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                            )
                                        }
                                    }
                                    if (sponsorSegments.isNotEmpty()) {
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = MaterialTheme.colorScheme.surfaceVariant,
                                        ) {
                                            Text(
                                                text = "SponsorBlock: ${sponsorSegments.size}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = sponsorSegments.first().category.badgeColor,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Action Chips Row
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                ActionPillButton(
                                    icon = if (isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                                    label = if (isFavorite) "في المفضلة" else "مفضلة",
                                    highlighted = isFavorite,
                                    onClick = { onToggleFavorite(activeVideo) },
                                    testTag = "player_favorite_button",
                                )
                                ActionPillButton(
                                    icon = Icons.Filled.PlaylistAdd,
                                    label = "إضافة لقائمة",
                                    highlighted = false,
                                    onClick = { showPlaylistDialog = true },
                                    testTag = "player_playlist_button",
                                )
                                ActionPillButton(
                                    icon = Icons.Filled.Headphones,
                                    label = if (audioOnlyMode) "فيديو" else "صوت فقط",
                                    highlighted = audioOnlyMode,
                                    onClick = onToggleAudioOnly,
                                    testTag = "player_audio_only_button",
                                )
                                ActionPillButton(
                                    icon = Icons.Filled.Share,
                                    label = "مشاركة",
                                    highlighted = false,
                                    onClick = {
                                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                            type = "text/plain"
                                            putExtra(Intent.EXTRA_TEXT, "https://youtu.be/${activeVideo.id}")
                                        }
                                        context.startActivity(Intent.createChooser(shareIntent, "مشاركة الفيديو"))
                                    },
                                    testTag = "player_share_button",
                                )
                            }
                        }

                        // Channel Bar
                        item {
                            Surface(
                                shape = MaterialTheme.shapes.medium,
                                color = MaterialTheme.colorScheme.surface,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = activeVideo.channelId.isNotBlank()) {
                                        onCollapse()
                                        onChannelClick(activeVideo.channelId)
                                    },
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    AsyncImage(
                                        model = activeVideo.channelAvatarUrl,
                                        contentDescription = activeVideo.channelName,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.surfaceVariant),
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = activeVideo.channelName,
                                            style = MaterialTheme.typography.titleMedium,
                                        )
                                        if (details != null && details.subscriberCountText.isNotBlank()) {
                                            Text(
                                                text = "${details.subscriberCountText} مشترك",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                    if (details != null && activeVideo.channelId.isNotBlank()) {
                                        if (isSubscribed) {
                                            OutlinedButton(
                                                onClick = { onToggleSubscribe(details) },
                                                modifier = Modifier.testTag("player_subscribe_button"),
                                            ) {
                                                Text("مشترك")
                                            }
                                        } else {
                                            Button(
                                                onClick = { onToggleSubscribe(details) },
                                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                                                modifier = Modifier.testTag("player_subscribe_button"),
                                            ) {
                                                Text("اشتراك")
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Expandable Description
                        if (details != null && details.description.isNotBlank()) {
                            item {
                                Surface(
                                    shape = MaterialTheme.shapes.medium,
                                    color = MaterialTheme.colorScheme.surface,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { descriptionExpanded = !descriptionExpanded },
                                ) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text("الوصف", style = MaterialTheme.typography.titleSmall)
                                            Icon(
                                                imageVector = if (descriptionExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                                contentDescription = null,
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Text(
                                            text = details.description,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = if (descriptionExpanded) Int.MAX_VALUE else 3,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }

                        // Related Videos
                        if (details != null && details.relatedVideos.isNotEmpty()) {
                            item {
                                Text(
                                    text = "فيديوهات ذات صلة",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                            items(details.relatedVideos, key = { it.id }) { related ->
                                CompactVideoRow(
                                    video = related,
                                    onClick = { onRelatedVideoClick(related) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showQualityDialog) {
        val availableQualities = buildList {
            add("auto" to "تلقائي (HLS / متكيف)")
            val details = (detailsState as? UiState.Success)?.data
            details?.videoStreams
                ?.distinctBy { it.height }
                ?.filter { it.height > 0 }
                ?.forEach { stream ->
                    add("${stream.height}p" to "${stream.height}p (${if (stream.videoOnly) "HD مدمج" else "مباشر"})")
                }
        }
        AlertDialog(
            onDismissRequest = { showQualityDialog = false },
            title = { Text("اختر دقة الفيديو") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    availableQualities.forEach { (key, label) ->
                        Surface(
                            onClick = {
                                onSelectQuality(key)
                                showQualityDialog = false
                            },
                            shape = MaterialTheme.shapes.small,
                            color = if (selectedQuality == key) {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.padding(12.dp),
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showQualityDialog = false }) { Text("إغلاق") }
            },
        )
    }

    if (showSpeedDialog) {
        val speeds = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f)
        AlertDialog(
            onDismissRequest = { showSpeedDialog = false },
            title = { Text("سرعة التشغيل") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    speeds.forEach { sp ->
                        Surface(
                            onClick = {
                                onSelectSpeed(sp)
                                showSpeedDialog = false
                            },
                            shape = MaterialTheme.shapes.small,
                            color = if (playbackSpeed == sp) {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = "${sp}x",
                                style = MaterialTheme.typography.bodyLarge.copy(fontFamily = MonoFontFamily),
                                modifier = Modifier.padding(12.dp),
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSpeedDialog = false }) { Text("إغلاق") }
            },
        )
    }

    if (showPlaylistDialog) {
        val activeVideo = (detailsState as? UiState.Success)?.data?.video ?: video
        AddToPlaylistDialog(
            playlists = playlists,
            onDismiss = { showPlaylistDialog = false },
            onSelectPlaylist = { playlistId -> onAddVideoToPlaylist(playlistId, activeVideo) },
            onCreatePlaylist = onCreatePlaylist,
        )
    }
}

@Composable
private fun ActionPillButton(
    icon: ImageVector,
    label: String,
    highlighted: Boolean,
    onClick: () -> Unit,
    testTag: String,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        color = if (highlighted) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.testTag(testTag),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
fun MiniPlayerBar(
    video: VideoSummary,
    isPlaying: Boolean,
    currentPositionMs: Long,
    durationMs: Long,
    onExpand: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onExpand,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 8.dp,
        shadowElevation = 8.dp,
        modifier = modifier
            .fillMaxWidth()
            .testTag("mini_player_bar"),
    ) {
        Column {
            val total = durationMs.coerceAtLeast(1L)
            LinearProgressIndicator(
                progress = { (currentPositionMs.toFloat() / total.toFloat()).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(2.5.dp),
                color = CrimsonPrimary,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                AsyncImage(
                    model = video.thumbnailUrl,
                    contentDescription = video.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .width(72.dp)
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(8.dp)),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = video.title,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = video.channelName,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(
                    onClick = onTogglePlayPause,
                    modifier = Modifier.testTag("mini_player_play_pause"),
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = "تشغيل أو إيقاف",
                    )
                }
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.testTag("mini_player_close"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "إغلاق المشغل",
                    )
                }
            }
        }
    }
}
