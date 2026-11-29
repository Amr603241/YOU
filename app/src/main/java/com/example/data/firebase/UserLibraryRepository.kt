package com.example.data.firebase

import android.content.Context
import com.example.R
import com.example.data.model.FavoriteVideo
import com.example.data.model.PlaylistVideoItem
import com.example.data.model.Subscription
import com.example.data.model.UserPlaylist
import com.example.data.model.UserPreferences
import com.example.data.model.VideoSummary
import com.example.data.model.WatchHistoryItem
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class UserLibraryRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireMatchingUser(userId: String): String {
        val uid = auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
        check(uid == userId) { "Signed-in user changed; refusing cross-user operation." }
        return uid
    }

    private fun userDoc(uid: String) = db.collection("users").document(uid)

    private fun sanitizeId(raw: String): String =
        raw.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(128).ifBlank { "item" }

    fun observePreferences(userId: String): Flow<UserPreferences?> = flow {
        val uid = requireMatchingUser(userId)
        val docRef = userDoc(uid)
        emitAll(
            docRef.snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(
                            UserPreferences::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    } else null
                }
                .catch { error ->
                    handleFlowError(error, OperationType.GET, docRef.path, uid)
                    throw error
                }
        )
    }

    fun observeSubscriptions(userId: String): Flow<List<Subscription>> = flow {
        val uid = requireMatchingUser(userId)
        val col = userDoc(uid).collection("subscriptions")
        emitAll(
            col.orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        Subscription::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    handleFlowError(error, OperationType.LIST, col.path, uid)
                    throw error
                }
        )
    }

    fun observeHistory(userId: String): Flow<List<WatchHistoryItem>> = flow {
        val uid = requireMatchingUser(userId)
        val col = userDoc(uid).collection("history")
        emitAll(
            col.orderBy("watchedAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        WatchHistoryItem::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    handleFlowError(error, OperationType.LIST, col.path, uid)
                    throw error
                }
        )
    }

    fun observeFavorites(userId: String): Flow<List<FavoriteVideo>> = flow {
        val uid = requireMatchingUser(userId)
        val col = userDoc(uid).collection("favorites")
        emitAll(
            col.orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        FavoriteVideo::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    handleFlowError(error, OperationType.LIST, col.path, uid)
                    throw error
                }
        )
    }

    fun observePlaylists(userId: String): Flow<List<UserPlaylist>> = flow {
        val uid = requireMatchingUser(userId)
        val col = userDoc(uid).collection("playlists")
        emitAll(
            col.orderBy("updatedAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        UserPlaylist::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    handleFlowError(error, OperationType.LIST, col.path, uid)
                    throw error
                }
        )
    }

    fun observePlaylistItems(userId: String, playlistId: String): Flow<List<PlaylistVideoItem>> = flow {
        val uid = requireMatchingUser(userId)
        val col = userDoc(uid).collection("playlists").document(playlistId).collection("items")
        emitAll(
            col.orderBy("addedAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        PlaylistVideoItem::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    handleFlowError(error, OperationType.LIST, col.path, uid)
                    throw error
                }
        )
    }

    suspend fun ensureUserPreferences(userId: String, displayName: String): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireMatchingUser(userId)
            val docRef = userDoc(uid)
            val existing = docRef.get().await()
            if (!existing.exists()) {
                val safeName = displayName.trim().take(120)
                docRef.set(
                    mapOf(
                        "userId" to uid,
                        "displayName" to safeName,
                        "preferredQuality" to "auto",
                        "sponsorSkipEnabled" to true,
                        "sponsorCategories" to listOf("sponsor", "selfpromo", "interaction", "intro", "outro"),
                        "preferredSourceType" to "auto",
                        "customInstanceUrl" to "",
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun updatePreferences(
        userId: String,
        preferredQuality: String? = null,
        sponsorSkipEnabled: Boolean? = null,
        sponsorCategories: List<String>? = null,
        preferredSourceType: String? = null,
        customInstanceUrl: String? = null,
    ): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireMatchingUser(userId)
            val updates = mutableMapOf<String, Any>(
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (preferredQuality != null && preferredQuality in listOf("auto", "1080p", "720p", "480p", "360p")) {
                updates["preferredQuality"] = preferredQuality
            }
            if (sponsorSkipEnabled != null) {
                updates["sponsorSkipEnabled"] = sponsorSkipEnabled
            }
            if (sponsorCategories != null) {
                updates["sponsorCategories"] = sponsorCategories.take(8)
            }
            if (preferredSourceType != null && preferredSourceType in listOf("auto", "piped", "invidious")) {
                updates["preferredSourceType"] = preferredSourceType
            }
            if (customInstanceUrl != null) {
                updates["customInstanceUrl"] = customInstanceUrl.trim().take(250)
            }
            userDoc(uid).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun toggleSubscription(
        userId: String,
        channelId: String,
        channelName: String,
        channelAvatarUrl: String,
        subscriberCountText: String,
        currentlySubscribed: Boolean,
    ): Result<Unit> {
        val safeChannelId = sanitizeId(channelId)
        val path = "users/$userId/subscriptions/$safeChannelId"
        return try {
            val uid = requireMatchingUser(userId)
            val docRef = userDoc(uid).collection("subscriptions").document(safeChannelId)
            if (currentlySubscribed) {
                docRef.delete().await()
            } else {
                docRef.set(
                    mapOf(
                        "channelName" to channelName.ifBlank { "قناة" }.take(150),
                        "channelAvatarUrl" to channelAvatarUrl.take(500),
                        "subscriberCountText" to subscriberCountText.take(60),
                        "createdAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun upsertWatchHistory(
        userId: String,
        video: VideoSummary,
        positionSeconds: Long,
    ): Result<Unit> {
        val safeVideoId = sanitizeId(video.id)
        val path = "users/$userId/history/$safeVideoId"
        return try {
            val uid = requireMatchingUser(userId)
            val clampedDuration = video.durationSeconds.coerceIn(0L, 864000L)
            val clampedPos = positionSeconds.coerceIn(0L, 864000L)
            userDoc(uid).collection("history").document(safeVideoId).set(
                mapOf(
                    "title" to video.title.ifBlank { "فيديو" }.take(250),
                    "channelId" to video.channelId.take(100),
                    "channelName" to video.channelName.ifBlank { "قناة" }.take(150),
                    "thumbnailUrl" to video.thumbnailUrl.take(500),
                    "durationSeconds" to clampedDuration,
                    "positionSeconds" to clampedPos,
                    "watchedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun removeHistoryItem(userId: String, videoId: String): Result<Unit> {
        val safeVideoId = sanitizeId(videoId)
        val path = "users/$userId/history/$safeVideoId"
        return try {
            val uid = requireMatchingUser(userId)
            userDoc(uid).collection("history").document(safeVideoId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun toggleFavorite(
        userId: String,
        video: VideoSummary,
        currentlyFavorite: Boolean,
    ): Result<Unit> {
        val safeVideoId = sanitizeId(video.id)
        val path = "users/$userId/favorites/$safeVideoId"
        return try {
            val uid = requireMatchingUser(userId)
            val docRef = userDoc(uid).collection("favorites").document(safeVideoId)
            if (currentlyFavorite) {
                docRef.delete().await()
            } else {
                docRef.set(
                    mapOf(
                        "title" to video.title.ifBlank { "فيديو" }.take(250),
                        "channelId" to video.channelId.take(100),
                        "channelName" to video.channelName.ifBlank { "قناة" }.take(150),
                        "thumbnailUrl" to video.thumbnailUrl.take(500),
                        "durationSeconds" to video.durationSeconds.coerceIn(0L, 864000L),
                        "createdAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun createPlaylist(userId: String, name: String, description: String): Result<Unit> {
        val cleanName = name.trim().take(100)
        if (cleanName.isBlank()) return Result.failure(IllegalArgumentException("اسم القائمة مطلوب"))
        val path = "users/$userId/playlists"
        return try {
            val uid = requireMatchingUser(userId)
            val docRef = userDoc(uid).collection("playlists").document()
            docRef.set(
                mapOf(
                    "name" to cleanName,
                    "description" to description.trim().take(300),
                    "itemCount" to 0L,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun deletePlaylist(userId: String, playlistId: String): Result<Unit> {
        val safeId = sanitizeId(playlistId)
        val path = "users/$userId/playlists/$safeId"
        return try {
            val uid = requireMatchingUser(userId)
            userDoc(uid).collection("playlists").document(safeId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun addVideoToPlaylist(
        userId: String,
        playlistId: String,
        video: VideoSummary,
    ): Result<Unit> {
        val safePlaylistId = sanitizeId(playlistId)
        val safeVideoId = sanitizeId(video.id)
        val path = "users/$userId/playlists/$safePlaylistId/items/$safeVideoId"
        return try {
            val uid = requireMatchingUser(userId)
            val playlistRef = userDoc(uid).collection("playlists").document(safePlaylistId)
            val itemRef = playlistRef.collection("items").document(safeVideoId)
            val exists = itemRef.get().await().exists()
            itemRef.set(
                mapOf(
                    "title" to video.title.ifBlank { "فيديو" }.take(250),
                    "channelId" to video.channelId.take(100),
                    "channelName" to video.channelName.ifBlank { "قناة" }.take(150),
                    "thumbnailUrl" to video.thumbnailUrl.take(500),
                    "durationSeconds" to video.durationSeconds.coerceIn(0L, 864000L),
                    "addedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            if (!exists) {
                playlistRef.update(
                    mapOf(
                        "itemCount" to FieldValue.increment(1L),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun removeVideoFromPlaylist(
        userId: String,
        playlistId: String,
        videoId: String,
    ): Result<Unit> {
        val safePlaylistId = sanitizeId(playlistId)
        val safeVideoId = sanitizeId(videoId)
        val path = "users/$userId/playlists/$safePlaylistId/items/$safeVideoId"
        return try {
            val uid = requireMatchingUser(userId)
            val playlistRef = userDoc(uid).collection("playlists").document(safePlaylistId)
            playlistRef.collection("items").document(safeVideoId).delete().await()
            val currentCount = playlistRef.get().await().getLong("itemCount") ?: 0L
            playlistRef.update(
                mapOf(
                    "itemCount" to (currentCount - 1L).coerceAtLeast(0L),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    private fun handleFlowError(error: Throwable, op: OperationType, path: String, uid: String) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(exceptionToLog, op, path)
        }
    }
}
