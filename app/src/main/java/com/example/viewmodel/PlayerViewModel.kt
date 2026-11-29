package com.example.viewmodel

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.example.data.model.SponsorSegment
import com.example.data.model.UiState
import com.example.data.model.VideoPlaybackDetails
import com.example.data.model.VideoStreamOption
import com.example.data.model.VideoSummary
import com.example.data.network.SourceFailoverEngine
import com.example.player.PlaybackService
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class SkipNotice(
    val segment: SponsorSegment,
    val returnPositionMs: Long,
)

class PlayerViewModel(
    private val sourceEngine: SourceFailoverEngine,
) : ViewModel() {

    private var controllerFuture: ListenableFuture<MediaController>? = null

    private val _mediaController = MutableStateFlow<MediaController?>(null)
    val mediaController: StateFlow<MediaController?> = _mediaController.asStateFlow()

    private val _activeVideo = MutableStateFlow<VideoSummary?>(null)
    val activeVideo: StateFlow<VideoSummary?> = _activeVideo.asStateFlow()

    private val _detailsState = MutableStateFlow<UiState<VideoPlaybackDetails>>(UiState.Loading)
    val detailsState: StateFlow<UiState<VideoPlaybackDetails>> = _detailsState.asStateFlow()

    private val _isExpanded = MutableStateFlow(false)
    val isExpanded: StateFlow<Boolean> = _isExpanded.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _currentPositionMs = MutableStateFlow(0L)
    val currentPositionMs: StateFlow<Long> = _currentPositionMs.asStateFlow()

    private val _durationMs = MutableStateFlow(0L)
    val durationMs: StateFlow<Long> = _durationMs.asStateFlow()

    private val _videoSize = MutableStateFlow(VideoSize.UNKNOWN)
    val videoSize: StateFlow<VideoSize> = _videoSize.asStateFlow()

    private val _selectedQuality = MutableStateFlow("auto")
    val selectedQuality: StateFlow<String> = _selectedQuality.asStateFlow()

    private val _playbackSpeed = MutableStateFlow(1.0f)
    val playbackSpeed: StateFlow<Float> = _playbackSpeed.asStateFlow()

    private val _audioOnlyMode = MutableStateFlow(false)
    val audioOnlyMode: StateFlow<Boolean> = _audioOnlyMode.asStateFlow()

    private val _subtitlesEnabled = MutableStateFlow(false)
    val subtitlesEnabled: StateFlow<Boolean> = _subtitlesEnabled.asStateFlow()

    private val _sponsorSegments = MutableStateFlow<List<SponsorSegment>>(emptyList())
    val sponsorSegments: StateFlow<List<SponsorSegment>> = _sponsorSegments.asStateFlow()

    private val _skipNotice = MutableStateFlow<SkipNotice?>(null)
    val skipNotice: StateFlow<SkipNotice?> = _skipNotice.asStateFlow()

    private val skippedSegmentIds = mutableSetOf<String>()
    private var sponsorSkipEnabled = true
    private var enabledSponsorCategories: List<String> = listOf("sponsor", "selfpromo", "interaction", "intro", "outro")
    private var preferredQuality = "auto"

    private var pollingJob: Job? = null
    private var onProgressSaveCallback: ((VideoSummary, Long) -> Unit)? = null
    private var lastSavedSecond = -1L

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _isPlaying.value = isPlaying
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            _videoSize.value = videoSize
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            val ctrl = _mediaController.value ?: return
            if (ctrl.duration > 0) _durationMs.value = ctrl.duration
        }
    }

    fun attachController(context: Context, onSaveProgress: (VideoSummary, Long) -> Unit) {
        onProgressSaveCallback = onSaveProgress
        if (controllerFuture != null) return
        val appContext = context.applicationContext
        val token = SessionToken(appContext, ComponentName(appContext, PlaybackService::class.java))
        val future = MediaController.Builder(appContext, token).buildAsync()
        controllerFuture = future
        future.addListener(
            {
                runCatching { future.get() }.onSuccess { controller ->
                    _mediaController.value = controller
                    controller.addListener(playerListener)
                    _isPlaying.value = controller.isPlaying
                    if (controller.duration > 0) _durationMs.value = controller.duration
                    startPositionPolling()
                }
            },
            ContextCompat.getMainExecutor(appContext),
        )
    }

    fun syncPreferences(quality: String, sponsorEnabled: Boolean, categories: List<String>) {
        preferredQuality = quality
        sponsorSkipEnabled = sponsorEnabled
        enabledSponsorCategories = categories
    }

    fun openVideo(
        video: VideoSummary,
        resumePositionSeconds: Long = 0L,
    ) {
        _activeVideo.value = video
        _isExpanded.value = true
        _selectedQuality.value = preferredQuality
        _audioOnlyMode.value = false
        _skipNotice.value = null
        skippedSegmentIds.clear()
        lastSavedSecond = -1L
        _detailsState.value = UiState.Loading

        viewModelScope.launch {
            val detailsResult = sourceEngine.getVideoDetails(video.id)
            detailsResult.fold(
                onSuccess = { details ->
                    _activeVideo.value = details.video
                    _detailsState.value = UiState.Success(details)
                    startPlayback(details, preferredQuality, resumePositionSeconds * 1000L, audioOnly = false)
                },
                onFailure = { err ->
                    _detailsState.value = UiState.Error(err.localizedMessage ?: "تعذر تشغيل الفيديو من المصادر الحالية")
                },
            )
            val segments = sourceEngine.getSkipSegments(video.id, enabledSponsorCategories)
            _sponsorSegments.value = segments
        }
    }

    fun retryActiveVideo() {
        val current = _activeVideo.value ?: return
        openVideo(current, resumePositionSeconds = (_currentPositionMs.value / 1000L))
    }

    fun selectQuality(qualityLabel: String) {
        val details = (_detailsState.value as? UiState.Success)?.data ?: return
        val currentPos = _mediaController.value?.currentPosition ?: _currentPositionMs.value
        _selectedQuality.value = qualityLabel
        _audioOnlyMode.value = false
        startPlayback(details, qualityLabel, currentPos, audioOnly = false)
    }

    fun toggleAudioOnlyMode() {
        val details = (_detailsState.value as? UiState.Success)?.data ?: return
        val next = !_audioOnlyMode.value
        _audioOnlyMode.value = next
        val currentPos = _mediaController.value?.currentPosition ?: _currentPositionMs.value
        startPlayback(details, _selectedQuality.value, currentPos, audioOnly = next)
    }

    fun toggleSubtitles() {
        val details = (_detailsState.value as? UiState.Success)?.data ?: return
        _subtitlesEnabled.value = !_subtitlesEnabled.value
        val currentPos = _mediaController.value?.currentPosition ?: _currentPositionMs.value
        startPlayback(details, _selectedQuality.value, currentPos, audioOnly = _audioOnlyMode.value)
    }

    fun setPlaybackSpeed(speed: Float) {
        _playbackSpeed.value = speed
        _mediaController.value?.setPlaybackSpeed(speed)
    }

    fun togglePlayPause() {
        val ctrl = _mediaController.value ?: return
        if (ctrl.isPlaying) ctrl.pause() else ctrl.play()
    }

    fun seekTo(positionMs: Long) {
        val ctrl = _mediaController.value ?: return
        val bounded = positionMs.coerceAtLeast(0L)
        ctrl.seekTo(bounded)
        _currentPositionMs.value = bounded
    }

    fun seekBy(deltaMs: Long) {
        val ctrl = _mediaController.value ?: return
        val target = (ctrl.currentPosition + deltaMs).coerceIn(0L, (_durationMs.value).coerceAtLeast(ctrl.currentPosition + deltaMs))
        ctrl.seekTo(target)
        _currentPositionMs.value = target
    }

    fun expandPlayer() {
        _isExpanded.value = true
    }

    fun collapsePlayer() {
        _isExpanded.value = false
    }

    fun closePlayer() {
        saveProgressNow()
        _mediaController.value?.stop()
        _mediaController.value?.clearMediaItems()
        _activeVideo.value = null
        _isExpanded.value = false
        _isPlaying.value = false
        _sponsorSegments.value = emptyList()
        _skipNotice.value = null
    }

    fun undoSponsorSkip() {
        val notice = _skipNotice.value ?: return
        skippedSegmentIds.add(notice.segment.uuid)
        seekTo(notice.returnPositionMs)
        _skipNotice.value = null
    }

    fun dismissSkipNotice() {
        _skipNotice.value = null
    }

    private fun startPlayback(
        details: VideoPlaybackDetails,
        qualityPref: String,
        startPositionMs: Long,
        audioOnly: Boolean,
    ) {
        val ctrl = _mediaController.value ?: return
        val bestAudio = details.audioStreams.firstOrNull()

        var streamUrl: String? = null
        var extraAudioUrl: String? = null

        if (audioOnly && bestAudio != null) {
            streamUrl = bestAudio.url
        } else if (qualityPref == "auto" && !details.hlsUrl.isNullOrBlank()) {
            streamUrl = details.hlsUrl
        } else {
            val targetHeight = qualityPref.removeSuffix("p").toIntOrNull()
            val chosenVideo: VideoStreamOption? = if (targetHeight != null) {
                details.videoStreams.minByOrNull { kotlin.math.abs(it.height - targetHeight) }
            } else {
                details.videoStreams.firstOrNull { !it.videoOnly && it.height in 480..720 }
                    ?: details.videoStreams.firstOrNull { it.height <= 1080 }
                    ?: details.videoStreams.firstOrNull()
            }
            if (chosenVideo != null) {
                streamUrl = chosenVideo.url
                if (chosenVideo.videoOnly && bestAudio != null) {
                    extraAudioUrl = bestAudio.url
                }
            } else if (!details.hlsUrl.isNullOrBlank()) {
                streamUrl = details.hlsUrl
            }
        }

        val finalUrl = streamUrl ?: return
        val extras = Bundle().apply {
            if (!extraAudioUrl.isNullOrBlank()) {
                putString(PlaybackService.EXTRA_AUDIO_URL, extraAudioUrl)
            }
        }

        val metadata = MediaMetadata.Builder()
            .setTitle(details.video.title)
            .setArtist(details.video.channelName)
            .setArtworkUri(Uri.parse(details.video.thumbnailUrl))
            .setExtras(extras)
            .build()

        val subtitleConfigs = if (_subtitlesEnabled.value && details.subtitles.isNotEmpty()) {
            val preferredSub = details.subtitles.firstOrNull { it.languageCode.startsWith("ar") }
                ?: details.subtitles.firstOrNull { it.languageCode.startsWith("en") }
                ?: details.subtitles.first()
            listOf(
                MediaItem.SubtitleConfiguration.Builder(Uri.parse(preferredSub.url))
                    .setMimeType(MimeTypes.TEXT_VTT)
                    .setLanguage(preferredSub.languageCode)
                    .setSelectionFlags(androidx.media3.common.C.SELECTION_FLAG_DEFAULT)
                    .build()
            )
        } else {
            emptyList()
        }

        val mediaItem = MediaItem.Builder()
            .setMediaId(details.video.id)
            .setUri(finalUrl)
            .setMediaMetadata(metadata)
            .setSubtitleConfigurations(subtitleConfigs)
            .build()

        ctrl.setMediaItem(mediaItem, startPositionMs.coerceAtLeast(0L))
        ctrl.setPlaybackSpeed(_playbackSpeed.value)
        ctrl.prepare()
        ctrl.play()
    }

    private fun startPositionPolling() {
        pollingJob?.cancel()
        pollingJob = viewModelScope.launch {
            while (true) {
                val ctrl = _mediaController.value
                if (ctrl != null && _activeVideo.value != null) {
                    val posMs = ctrl.currentPosition
                    _currentPositionMs.value = posMs
                    if (ctrl.duration > 0) _durationMs.value = ctrl.duration

                    val posSec = posMs / 1000.0
                    if (sponsorSkipEnabled && ctrl.isPlaying) {
                        val hit = _sponsorSegments.value.firstOrNull { seg ->
                            seg.uuid !in skippedSegmentIds &&
                                posSec >= seg.startSeconds &&
                                posSec < (seg.endSeconds - 0.5)
                        }
                        if (hit != null) {
                            skippedSegmentIds.add(hit.uuid)
                            val targetMs = (hit.endSeconds * 1000.0).toLong()
                            ctrl.seekTo(targetMs)
                            _currentPositionMs.value = targetMs
                            _skipNotice.value = SkipNotice(segment = hit, returnPositionMs = posMs)
                        }
                    }

                    val currentSecond = posMs / 1000L
                    if (ctrl.isPlaying && currentSecond > 0 && kotlin.math.abs(currentSecond - lastSavedSecond) >= 10L) {
                        saveProgressNow()
                    }
                }
                delay(500L)
            }
        }
    }

    private fun saveProgressNow() {
        val video = _activeVideo.value ?: return
        val posSec = (_currentPositionMs.value / 1000L).coerceAtLeast(0L)
        if (posSec == lastSavedSecond) return
        lastSavedSecond = posSec
        onProgressSaveCallback?.invoke(video, posSec)
    }

    override fun onCleared() {
        saveProgressNow()
        pollingJob?.cancel()
        _mediaController.value?.removeListener(playerListener)
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        super.onCleared()
    }
}
