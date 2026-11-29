package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

@Keep
@IgnoreExtraProperties
data class UserPreferences(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val preferredQuality: String = "auto",
    val sponsorSkipEnabled: Boolean = true,
    val sponsorCategories: List<String> = listOf("sponsor", "selfpromo", "interaction", "intro", "outro"),
    val preferredSourceType: String = "auto",
    val customInstanceUrl: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class Subscription(
    @DocumentId val id: String = "",
    val channelName: String = "",
    val channelAvatarUrl: String = "",
    val subscriberCountText: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class WatchHistoryItem(
    @DocumentId val id: String = "",
    val title: String = "",
    val channelId: String = "",
    val channelName: String = "",
    val thumbnailUrl: String = "",
    val durationSeconds: Long = 0L,
    val positionSeconds: Long = 0L,
    @ServerTimestamp val watchedAt: Timestamp? = null,
) {
    fun toVideoSummary(): VideoSummary = VideoSummary(
        id = id,
        title = title,
        channelId = channelId,
        channelName = channelName,
        channelAvatarUrl = "",
        thumbnailUrl = thumbnailUrl,
        durationSeconds = durationSeconds,
        views = 0L,
        uploadedText = "",
    )
}

@Keep
@IgnoreExtraProperties
data class FavoriteVideo(
    @DocumentId val id: String = "",
    val title: String = "",
    val channelId: String = "",
    val channelName: String = "",
    val thumbnailUrl: String = "",
    val durationSeconds: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
) {
    fun toVideoSummary(): VideoSummary = VideoSummary(
        id = id,
        title = title,
        channelId = channelId,
        channelName = channelName,
        channelAvatarUrl = "",
        thumbnailUrl = thumbnailUrl,
        durationSeconds = durationSeconds,
        views = 0L,
        uploadedText = "",
    )
}

@Keep
@IgnoreExtraProperties
data class UserPlaylist(
    @DocumentId val id: String = "",
    val name: String = "",
    val description: String = "",
    val itemCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class PlaylistVideoItem(
    @DocumentId val id: String = "",
    val title: String = "",
    val channelId: String = "",
    val channelName: String = "",
    val thumbnailUrl: String = "",
    val durationSeconds: Long = 0L,
    @ServerTimestamp val addedAt: Timestamp? = null,
) {
    fun toVideoSummary(): VideoSummary = VideoSummary(
        id = id,
        title = title,
        channelId = channelId,
        channelName = channelName,
        channelAvatarUrl = "",
        thumbnailUrl = thumbnailUrl,
        durationSeconds = durationSeconds,
        views = 0L,
        uploadedText = "",
    )
}
