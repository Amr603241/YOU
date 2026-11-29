package com.example.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.firebase.UserLibraryRepository
import com.example.data.model.FavoriteVideo
import com.example.data.model.PlaylistVideoItem
import com.example.data.model.Subscription
import com.example.data.model.UiState
import com.example.data.model.UserPlaylist
import com.example.data.model.UserPreferences
import com.example.data.model.VideoSummary
import com.example.data.model.WatchHistoryItem
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class LibraryViewModel(
    private val repository: UserLibraryRepository,
    private val currentUserId: String,
    private val displayName: String,
) : ViewModel() {

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    val preferences: StateFlow<UiState<UserPreferences>> =
        repository.observePreferences(currentUserId)
            .map { prefs -> UiState.Success(prefs ?: UserPreferences(userId = currentUserId, displayName = displayName)) }
            .unwrapFirestoreErrors("preferences")
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), UiState.Loading)

    val subscriptions: StateFlow<UiState<List<Subscription>>> =
        repository.observeSubscriptions(currentUserId)
            .map<List<Subscription>, UiState<List<Subscription>>> { UiState.Success(it) }
            .unwrapFirestoreErrors("subscriptions")
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), UiState.Loading)

    val history: StateFlow<UiState<List<WatchHistoryItem>>> =
        repository.observeHistory(currentUserId)
            .map<List<WatchHistoryItem>, UiState<List<WatchHistoryItem>>> { UiState.Success(it) }
            .unwrapFirestoreErrors("history")
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), UiState.Loading)

    val favorites: StateFlow<UiState<List<FavoriteVideo>>> =
        repository.observeFavorites(currentUserId)
            .map<List<FavoriteVideo>, UiState<List<FavoriteVideo>>> { UiState.Success(it) }
            .unwrapFirestoreErrors("favorites")
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), UiState.Loading)

    val playlists: StateFlow<UiState<List<UserPlaylist>>> =
        repository.observePlaylists(currentUserId)
            .map<List<UserPlaylist>, UiState<List<UserPlaylist>>> { UiState.Success(it) }
            .unwrapFirestoreErrors("playlists")
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), UiState.Loading)

    private val _selectedPlaylistId = MutableStateFlow<String?>(null)
    val selectedPlaylistId: StateFlow<String?> = _selectedPlaylistId.asStateFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    val selectedPlaylistItems: StateFlow<UiState<List<PlaylistVideoItem>>> =
        _selectedPlaylistId
            .flatMapLatest { playlistId ->
                if (playlistId.isNullOrBlank()) {
                    flowOf<UiState<List<PlaylistVideoItem>>>(UiState.Success(emptyList()))
                } else {
                    repository.observePlaylistItems(currentUserId, playlistId)
                        .map<List<PlaylistVideoItem>, UiState<List<PlaylistVideoItem>>> { UiState.Success(it) }
                        .unwrapFirestoreErrors("playlist_items")
                }
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), UiState.Success(emptyList()))

    init {
        viewModelScope.launch {
            repository.ensureUserPreferences(currentUserId, displayName)
        }
    }

    fun openPlaylist(playlistId: String?) {
        _selectedPlaylistId.value = playlistId
    }

    fun toggleSubscription(
        channelId: String,
        channelName: String,
        channelAvatarUrl: String,
        subscriberCountText: String,
        currentlySubscribed: Boolean,
    ) {
        if (channelId.isBlank()) return
        viewModelScope.launch {
            val res = repository.toggleSubscription(
                userId = currentUserId,
                channelId = channelId,
                channelName = channelName,
                channelAvatarUrl = channelAvatarUrl,
                subscriberCountText = subscriberCountText,
                currentlySubscribed = currentlySubscribed,
            )
            res.onSuccess {
                _messages.tryEmit(if (currentlySubscribed) "تم إلغاء الاشتراك" else "تم الاشتراك في $channelName")
            }.onFailure {
                _messages.tryEmit("تعذر تحديث الاشتراك")
            }
        }
    }

    fun toggleFavorite(video: VideoSummary, currentlyFavorite: Boolean) {
        viewModelScope.launch {
            val res = repository.toggleFavorite(currentUserId, video, currentlyFavorite)
            res.onSuccess {
                _messages.tryEmit(if (currentlyFavorite) "تمت الإزالة من المفضلة" else "تمت الإضافة إلى المفضلة")
            }.onFailure {
                _messages.tryEmit("تعذر تحديث المفضلة")
            }
        }
    }

    fun saveWatchProgress(video: VideoSummary, positionSeconds: Long) {
        viewModelScope.launch {
            repository.upsertWatchHistory(currentUserId, video, positionSeconds)
        }
    }

    fun removeHistoryItem(videoId: String) {
        viewModelScope.launch {
            repository.removeHistoryItem(currentUserId, videoId)
                .onFailure { _messages.tryEmit("تعذر حذف العنصر") }
        }
    }

    fun createPlaylist(name: String, description: String) {
        viewModelScope.launch {
            repository.createPlaylist(currentUserId, name, description)
                .onSuccess { _messages.tryEmit("تم إنشاء قائمة التشغيل") }
                .onFailure { _messages.tryEmit("تعذر إنشاء القائمة") }
        }
    }

    fun deletePlaylist(playlistId: String) {
        viewModelScope.launch {
            if (_selectedPlaylistId.value == playlistId) _selectedPlaylistId.value = null
            repository.deletePlaylist(currentUserId, playlistId)
                .onSuccess { _messages.tryEmit("تم حذف قائمة التشغيل") }
                .onFailure { _messages.tryEmit("تعذر حذف القائمة") }
        }
    }

    fun addVideoToPlaylist(playlistId: String, video: VideoSummary) {
        viewModelScope.launch {
            repository.addVideoToPlaylist(currentUserId, playlistId, video)
                .onSuccess { _messages.tryEmit("تمت إضافة الفيديو إلى القائمة") }
                .onFailure { _messages.tryEmit("تعذر الإضافة إلى القائمة") }
        }
    }

    fun removeVideoFromPlaylist(playlistId: String, videoId: String) {
        viewModelScope.launch {
            repository.removeVideoFromPlaylist(currentUserId, playlistId, videoId)
                .onSuccess { _messages.tryEmit("تمت إزالة الفيديو من القائمة") }
                .onFailure { _messages.tryEmit("تعذر إزالة الفيديو") }
        }
    }

    fun updatePreferences(
        preferredQuality: String? = null,
        sponsorSkipEnabled: Boolean? = null,
        sponsorCategories: List<String>? = null,
        preferredSourceType: String? = null,
        customInstanceUrl: String? = null,
    ) {
        viewModelScope.launch {
            repository.updatePreferences(
                userId = currentUserId,
                preferredQuality = preferredQuality,
                sponsorSkipEnabled = sponsorSkipEnabled,
                sponsorCategories = sponsorCategories,
                preferredSourceType = preferredSourceType,
                customInstanceUrl = customInstanceUrl,
            ).onFailure {
                _messages.tryEmit("تعذر حفظ الإعدادات")
            }
        }
    }

    private fun <T> Flow<UiState<T>>.unwrapFirestoreErrors(label: String): Flow<UiState<T>> =
        catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val root = firestoreError ?: error
            Log.w(TAG, "Error observing $label", root)
            emit(UiState.Error(root.localizedMessage ?: "خطأ في المزامنة السحابية"))
        }

    private companion object {
        const val TAG = "LibraryVM"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
