package com.example.data.network

import android.util.Log
import com.example.data.model.AudioStreamOption
import com.example.data.model.ChannelDetails
import com.example.data.model.ChannelSearchResult
import com.example.data.model.InstanceNode
import com.example.data.model.PlaylistSearchResult
import com.example.data.model.SearchFilter
import com.example.data.model.SearchResultItem
import com.example.data.model.SourceProtocol
import com.example.data.model.SponsorCategory
import com.example.data.model.SponsorSegment
import com.example.data.model.SubtitleTrack
import com.example.data.model.VideoPlaybackDetails
import com.example.data.model.VideoStreamOption
import com.example.data.model.VideoSummary
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class SourceStatus(
    val activeNode: InstanceNode? = null,
    val isFailoverActive: Boolean = false,
    val lastError: String? = null,
)

class SourceFailoverEngine {

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(7, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .writeTimeout(7, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val pipedTrendingAdapter = moshi.adapter<List<PipedStreamItemDto>>(
        Types.newParameterizedType(List::class.java, PipedStreamItemDto::class.java)
    )
    private val pipedSearchAdapter = moshi.adapter(PipedSearchResponseDto::class.java)
    private val pipedStreamsAdapter = moshi.adapter(PipedStreamsResponseDto::class.java)
    private val pipedChannelAdapter = moshi.adapter(PipedChannelResponseDto::class.java)

    private val invidiousTrendingAdapter = moshi.adapter<List<InvidiousVideoDto>>(
        Types.newParameterizedType(List::class.java, InvidiousVideoDto::class.java)
    )
    private val invidiousSearchAdapter = moshi.adapter<List<InvidiousSearchItemDto>>(
        Types.newParameterizedType(List::class.java, InvidiousSearchItemDto::class.java)
    )
    private val invidiousVideoAdapter = moshi.adapter(InvidiousVideoDetailDto::class.java)
    private val invidiousChannelAdapter = moshi.adapter(InvidiousChannelDto::class.java)

    private val sponsorAdapter = moshi.adapter<List<SponsorSegmentDto>>(
        Types.newParameterizedType(List::class.java, SponsorSegmentDto::class.java)
    )

    private val defaultNodes: List<InstanceNode> = listOf(
        InstanceNode("https://pipedapi.kavin.rocks", "Piped Official", SourceProtocol.PIPED, "Global"),
        InstanceNode("https://pipedapi.adminforge.de", "AdminForge Piped", SourceProtocol.PIPED, "DE"),
        InstanceNode("https://api.piped.private.coffee", "PrivateCoffee Piped", SourceProtocol.PIPED, "AT"),
        InstanceNode("https://pipedapi.leptons.xyz", "Leptons Piped", SourceProtocol.PIPED, "AT"),
        InstanceNode("https://inv.nadeko.net", "Nadeko Invidious", SourceProtocol.INVIDIOUS, "CL"),
        InstanceNode("https://invidious.nerdvpn.de", "NerdVPN Invidious", SourceProtocol.INVIDIOUS, "UA"),
        InstanceNode("https://yewtu.be", "Yewtu.be Invidious", SourceProtocol.INVIDIOUS, "DE"),
        InstanceNode("https://invidious.f5.si", "F5 Invidious", SourceProtocol.INVIDIOUS, "JP"),
    )

    private val _nodes = MutableStateFlow(defaultNodes)
    val nodes: StateFlow<List<InstanceNode>> = _nodes.asStateFlow()

    private val _status = MutableStateFlow(SourceStatus(activeNode = defaultNodes.first()))
    val status: StateFlow<SourceStatus> = _status.asStateFlow()

    private var preferredProtocol: SourceProtocol = SourceProtocol.AUTO
    private var customInstanceUrl: String = ""

    fun updatePreferences(protocol: SourceProtocol, customUrl: String) {
        preferredProtocol = protocol
        customInstanceUrl = customUrl.trim().trimEnd('/')
        rebuildNodeList()
    }

    private fun rebuildNodeList() {
        val customNodes = if (customInstanceUrl.isNotBlank() && customInstanceUrl.toHttpUrlOrNull() != null) {
            val inferredProto = if (customInstanceUrl.contains("inv", ignoreCase = true) ||
                preferredProtocol == SourceProtocol.INVIDIOUS
            ) SourceProtocol.INVIDIOUS else SourceProtocol.PIPED
            listOf(
                InstanceNode(
                    url = customInstanceUrl,
                    name = "خادم مخصص",
                    protocol = inferredProto,
                    region = "Custom",
                    customNode = true,
                )
            )
        } else {
            emptyList()
        }
        val combined = (customNodes + defaultNodes).distinctBy { it.url }
        _nodes.value = combined
    }

    private fun orderedCandidates(): List<InstanceNode> {
        val current = _nodes.value
        val active = _status.value.activeNode
        val filtered = when (preferredProtocol) {
            SourceProtocol.AUTO -> current
            SourceProtocol.PIPED -> current.filter { it.protocol == SourceProtocol.PIPED } +
                current.filter { it.protocol != SourceProtocol.PIPED }
            SourceProtocol.INVIDIOUS -> current.filter { it.protocol == SourceProtocol.INVIDIOUS } +
                current.filter { it.protocol != SourceProtocol.INVIDIOUS }
        }
        val customFirst = filtered.sortedByDescending { it.customNode }
        return if (active != null && customFirst.any { it.url == active.url }) {
            listOf(active) + customFirst.filterNot { it.url == active.url }
        } else {
            customFirst
        }
    }

    fun selectActiveNode(node: InstanceNode) {
        _status.value = SourceStatus(activeNode = node, isFailoverActive = false, lastError = null)
    }

    suspend fun getTrending(region: String = "US"): Result<List<VideoSummary>> = withContext(Dispatchers.IO) {
        executeWithFailover { node ->
            when (node.protocol) {
                SourceProtocol.PIPED, SourceProtocol.AUTO -> fetchPipedTrending(node, region)
                SourceProtocol.INVIDIOUS -> fetchInvidiousTrending(node, region)
            }
        }
    }

    suspend fun search(query: String, filter: SearchFilter = SearchFilter.ALL): Result<List<SearchResultItem>> =
        withContext(Dispatchers.IO) {
            val extractedVideoId = extractYouTubeVideoId(query.trim())
            if (extractedVideoId != null) {
                val details = getVideoDetails(extractedVideoId)
                return@withContext details.map { listOf(SearchResultItem.Video(it.video)) }
            }
            executeWithFailover { node ->
                when (node.protocol) {
                    SourceProtocol.PIPED, SourceProtocol.AUTO -> fetchPipedSearch(node, query, filter)
                    SourceProtocol.INVIDIOUS -> fetchInvidiousSearch(node, query, filter)
                }
            }
        }

    suspend fun getVideoDetails(videoId: String): Result<VideoPlaybackDetails> = withContext(Dispatchers.IO) {
        executeWithFailover { node ->
            when (node.protocol) {
                SourceProtocol.PIPED, SourceProtocol.AUTO -> fetchPipedVideoDetails(node, videoId)
                SourceProtocol.INVIDIOUS -> fetchInvidiousVideoDetails(node, videoId)
            }
        }
    }

    suspend fun getChannelDetails(channelId: String): Result<ChannelDetails> = withContext(Dispatchers.IO) {
        executeWithFailover { node ->
            when (node.protocol) {
                SourceProtocol.PIPED, SourceProtocol.AUTO -> fetchPipedChannel(node, channelId)
                SourceProtocol.INVIDIOUS -> fetchInvidiousChannel(node, channelId)
            }
        }
    }

    suspend fun getSkipSegments(
        videoId: String,
        categories: List<String>,
    ): List<SponsorSegment> = withContext(Dispatchers.IO) {
        if (categories.isEmpty()) return@withContext emptyList()
        val categoriesJson = JSONArray(categories).toString()
        val encodedCategories = URLEncoder.encode(categoriesJson, "UTF-8")
        val url = "https://sponsor.ajay.app/api/skipSegments?videoID=$videoId&categories=$encodedCategories"
        try {
            val request = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .build()
            client.newCall(request).execute().use { response ->
                if (response.code == 404 || !response.isSuccessful) {
                    return@withContext emptyList()
                }
                val body = response.body?.string() ?: return@withContext emptyList()
                val dtos = sponsorAdapter.fromJson(body).orEmpty()
                dtos.mapNotNull { dto ->
                    if (dto.segment.size >= 2 && dto.segment[1] > dto.segment[0]) {
                        SponsorSegment(
                            uuid = dto.uuid,
                            category = SponsorCategory.fromKey(dto.category),
                            actionType = dto.actionType,
                            startSeconds = dto.segment[0],
                            endSeconds = dto.segment[1],
                        )
                    } else null
                }.sortedBy { it.startSeconds }
            }
        } catch (e: Exception) {
            Log.w(TAG, "SponsorBlock fetch failed for $videoId: ${e.message}")
            emptyList()
        }
    }

    suspend fun probeAllInstances(): List<InstanceNode> = withContext(Dispatchers.IO) {
        val probed = coroutineScope {
            _nodes.value.map { node ->
                async {
                    val start = System.currentTimeMillis()
                    val testEndpoint = when (node.protocol) {
                        SourceProtocol.INVIDIOUS -> "${node.url}/api/v1/stats"
                        else -> "${node.url}/trending?region=US"
                    }
                    val ok = try {
                        val req = Request.Builder()
                            .url(testEndpoint)
                            .header("Accept", "application/json")
                            .build()
                        client.newCall(req).execute().use { it.isSuccessful }
                    } catch (_: Exception) {
                        false
                    }
                    val elapsed = System.currentTimeMillis() - start
                    node.copy(latencyMs = if (ok) elapsed else null, healthy = ok)
                }
            }.awaitAll()
        }
        _nodes.value = probed
        val best = probed.filter { it.healthy == true }.minByOrNull { it.latencyMs ?: Long.MAX_VALUE }
        if (best != null) {
            _status.value = SourceStatus(activeNode = best, isFailoverActive = false, lastError = null)
        }
        probed
    }

    private suspend fun <T> executeWithFailover(block: (InstanceNode) -> T): Result<T> {
        val candidates = orderedCandidates()
        var lastException: Exception? = null
        candidates.forEachIndexed { index, node ->
            try {
                val result = block(node)
                _status.value = SourceStatus(
                    activeNode = node,
                    isFailoverActive = index > 0,
                    lastError = null,
                )
                return Result.success(result)
            } catch (e: Exception) {
                Log.w(TAG, "Source failed [${node.name}]: ${e.message}")
                lastException = e
            }
        }
        val errorMessage = lastException?.localizedMessage ?: "تعذر الاتصال بمصادر البث حالياً"
        _status.value = _status.value.copy(lastError = errorMessage)
        return Result.failure(lastException ?: IOException(errorMessage))
    }

    private fun executeGet(url: String): String {
        val req = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("User-Agent", "SafiPlay/1.0 Android")
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IOException("HTTP ${resp.code} for $url")
            }
            return resp.body?.string() ?: throw IOException("Empty response body")
        }
    }

    private fun fetchPipedTrending(node: InstanceNode, region: String): List<VideoSummary> {
        val body = executeGet("${node.url}/trending?region=$region")
        val dtos = pipedTrendingAdapter.fromJson(body).orEmpty()
        return dtos.mapNotNull { it.toVideoSummary(node) }.ifEmpty {
            throw IOException("Empty trending list from ${node.name}")
        }
    }

    private fun fetchPipedSearch(
        node: InstanceNode,
        query: String,
        filter: SearchFilter,
    ): List<SearchResultItem> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val body = executeGet("${node.url}/search?q=$encoded&filter=${filter.pipedParam}")
        val dto = pipedSearchAdapter.fromJson(body) ?: throw IOException("Invalid search JSON")
        return dto.items.mapNotNull { item ->
            when (item.type) {
                "channel" -> {
                    val chId = extractChannelId(item.url)
                    if (chId.isNotBlank()) {
                        SearchResultItem.Channel(
                            ChannelSearchResult(
                                id = chId,
                                name = item.name.orEmpty(),
                                avatarUrl = normalizeUrl(node.url, item.thumbnail),
                                subscriberCountText = formatCount(item.subscribers ?: 0L),
                                description = item.description.orEmpty(),
                            )
                        )
                    } else null
                }
                "playlist" -> {
                    val plId = extractPlaylistId(item.url)
                    if (plId.isNotBlank()) {
                        SearchResultItem.Playlist(
                            PlaylistSearchResult(
                                id = plId,
                                name = item.name.orEmpty(),
                                uploaderName = item.uploaderName.orEmpty(),
                                thumbnailUrl = normalizeUrl(node.url, item.thumbnail),
                                videoCount = item.videos ?: 0,
                            )
                        )
                    } else null
                }
                else -> {
                    val vid = extractVideoIdFromPath(item.url)
                    if (vid.isNotBlank()) {
                        SearchResultItem.Video(
                            VideoSummary(
                                id = vid,
                                title = item.title.orEmpty(),
                                channelId = extractChannelId(item.uploaderUrl),
                                channelName = item.uploaderName.orEmpty(),
                                channelAvatarUrl = normalizeUrl(node.url, item.uploaderAvatar),
                                thumbnailUrl = normalizeUrl(node.url, item.thumbnail).ifBlank {
                                    "https://i.ytimg.com/vi/$vid/hqdefault.jpg"
                                },
                                durationSeconds = item.duration ?: 0L,
                                views = item.views ?: 0L,
                                uploadedText = item.uploadedDate.orEmpty(),
                                shortVideo = item.isShort == true,
                                sourceLabel = node.name,
                            )
                        )
                    } else null
                }
            }
        }
    }

    private fun fetchPipedVideoDetails(node: InstanceNode, videoId: String): VideoPlaybackDetails {
        val body = executeGet("${node.url}/streams/$videoId")
        val dto = pipedStreamsAdapter.fromJson(body) ?: throw IOException("Invalid streams JSON")
        val videoStreams = dto.videoStreams.mapNotNull { vs ->
            val streamUrl = vs.url ?: return@mapNotNull null
            VideoStreamOption(
                url = streamUrl,
                qualityLabel = vs.quality ?: "${vs.height ?: 0}p",
                height = vs.height ?: parseHeight(vs.quality),
                mimeType = vs.mimeType.orEmpty(),
                videoOnly = vs.videoOnly ?: false,
                codec = vs.codec.orEmpty(),
                bitrate = vs.bitrate ?: 0L,
            )
        }.sortedByDescending { it.height }

        val audioStreams = dto.audioStreams.mapNotNull { audio ->
            val streamUrl = audio.url ?: return@mapNotNull null
            AudioStreamOption(
                url = streamUrl,
                bitrate = audio.bitrate ?: 0L,
                mimeType = audio.mimeType.orEmpty(),
                codec = audio.codec.orEmpty(),
            )
        }.sortedByDescending { it.bitrate }

        val subtitles = dto.subtitles.mapNotNull { sub ->
            val subUrl = sub.url ?: return@mapNotNull null
            SubtitleTrack(
                url = subUrl,
                languageCode = sub.code.orEmpty(),
                languageName = sub.name ?: sub.code.orEmpty(),
                autoGenerated = sub.autoGenerated ?: false,
            )
        }

        if (dto.hls.isNullOrBlank() && videoStreams.isEmpty()) {
            throw IOException("No playable streams from ${node.name}")
        }

        val summary = VideoSummary(
            id = videoId,
            title = dto.title.orEmpty(),
            channelId = extractChannelId(dto.uploaderUrl),
            channelName = dto.uploader.orEmpty(),
            channelAvatarUrl = normalizeUrl(node.url, dto.uploaderAvatar),
            thumbnailUrl = normalizeUrl(node.url, dto.thumbnailUrl).ifBlank {
                "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"
            },
            durationSeconds = dto.duration ?: 0L,
            views = dto.views ?: 0L,
            uploadedText = "",
            sourceLabel = node.name,
        )

        return VideoPlaybackDetails(
            video = summary,
            description = dto.description.orEmpty(),
            likes = dto.likes ?: 0L,
            subscriberCountText = formatCount(dto.uploaderSubscriberCount ?: 0L),
            hlsUrl = dto.hls,
            dashUrl = dto.dash,
            videoStreams = videoStreams,
            audioStreams = audioStreams,
            subtitles = subtitles,
            relatedVideos = dto.relatedStreams.mapNotNull { it.toVideoSummary(node) },
            activeSourceName = node.name,
            activeProtocol = SourceProtocol.PIPED,
        )
    }

    private fun fetchPipedChannel(node: InstanceNode, channelId: String): ChannelDetails {
        val body = executeGet("${node.url}/channel/$channelId")
        val dto = pipedChannelAdapter.fromJson(body) ?: throw IOException("Invalid channel JSON")
        return ChannelDetails(
            id = dto.id ?: channelId,
            name = dto.name.orEmpty(),
            avatarUrl = normalizeUrl(node.url, dto.avatarUrl),
            bannerUrl = normalizeUrl(node.url, dto.bannerUrl),
            description = dto.description.orEmpty(),
            subscriberCountText = formatCount(dto.subscriberCount ?: 0L),
            videos = dto.relatedStreams.mapNotNull { it.toVideoSummary(node) },
        )
    }

    private fun fetchInvidiousTrending(node: InstanceNode, region: String): List<VideoSummary> {
        val body = executeGet("${node.url}/api/v1/trending?region=$region")
        val dtos = invidiousTrendingAdapter.fromJson(body).orEmpty()
        return dtos.mapNotNull { it.toVideoSummary(node) }.ifEmpty {
            throw IOException("Empty trending list from ${node.name}")
        }
    }

    private fun fetchInvidiousSearch(
        node: InstanceNode,
        query: String,
        filter: SearchFilter,
    ): List<SearchResultItem> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val body = executeGet("${node.url}/api/v1/search?q=$encoded&type=${filter.invidiousParam}")
        val dtos = invidiousSearchAdapter.fromJson(body).orEmpty()
        return dtos.mapNotNull { item ->
            when (item.type) {
                "channel" -> {
                    val chId = item.authorId.orEmpty()
                    if (chId.isNotBlank()) {
                        SearchResultItem.Channel(
                            ChannelSearchResult(
                                id = chId,
                                name = item.author.orEmpty(),
                                avatarUrl = normalizeUrl(node.url, item.authorThumbnails.lastOrNull()?.url),
                                subscriberCountText = formatCount(item.subCount ?: 0L),
                                description = item.description.orEmpty(),
                            )
                        )
                    } else null
                }
                "playlist" -> {
                    val plId = item.playlistId.orEmpty()
                    if (plId.isNotBlank()) {
                        SearchResultItem.Playlist(
                            PlaylistSearchResult(
                                id = plId,
                                name = item.title.orEmpty(),
                                uploaderName = item.author.orEmpty(),
                                thumbnailUrl = normalizeUrl(node.url, item.playlistThumbnail),
                                videoCount = item.videoCount ?: 0,
                            )
                        )
                    } else null
                }
                else -> {
                    val vid = item.videoId.orEmpty()
                    if (vid.isNotBlank()) {
                        val thumb = item.videoThumbnails.firstOrNull { it.quality == "high" || it.quality == "medium" }?.url
                            ?: item.videoThumbnails.firstOrNull()?.url
                        SearchResultItem.Video(
                            VideoSummary(
                                id = vid,
                                title = item.title.orEmpty(),
                                channelId = item.authorId.orEmpty(),
                                channelName = item.author.orEmpty(),
                                channelAvatarUrl = normalizeUrl(node.url, item.authorThumbnails.lastOrNull()?.url),
                                thumbnailUrl = normalizeUrl(node.url, thumb).ifBlank {
                                    "https://i.ytimg.com/vi/$vid/hqdefault.jpg"
                                },
                                durationSeconds = item.lengthSeconds ?: 0L,
                                views = item.viewCount ?: 0L,
                                uploadedText = item.publishedText.orEmpty(),
                                sourceLabel = node.name,
                            )
                        )
                    } else null
                }
            }
        }
    }

    private fun fetchInvidiousVideoDetails(node: InstanceNode, videoId: String): VideoPlaybackDetails {
        val body = executeGet("${node.url}/api/v1/videos/$videoId")
        val dto = invidiousVideoAdapter.fromJson(body) ?: throw IOException("Invalid Invidious video JSON")

        val muxed = dto.formatStreams.mapNotNull { fs ->
            val streamUrl = fs.url ?: return@mapNotNull null
            val height = parseHeight(fs.resolution ?: fs.qualityLabel)
            VideoStreamOption(
                url = streamUrl,
                qualityLabel = fs.qualityLabel ?: fs.resolution ?: "${height}p",
                height = height,
                mimeType = fs.type.orEmpty(),
                videoOnly = false,
                codec = "",
                bitrate = 0L,
            )
        }

        val adaptiveVideos = dto.adaptiveFormats
            .filter { it.type?.startsWith("video/") == true && !it.url.isNullOrBlank() }
            .map { af ->
                val height = parseHeight(af.resolution ?: af.qualityLabel)
                VideoStreamOption(
                    url = af.url!!,
                    qualityLabel = af.qualityLabel ?: af.resolution ?: "${height}p",
                    height = height,
                    mimeType = af.type.orEmpty(),
                    videoOnly = true,
                    codec = af.encoding.orEmpty(),
                    bitrate = af.bitrate?.toLongOrNull() ?: 0L,
                )
            }

        val audioStreams = dto.adaptiveFormats
            .filter { it.type?.startsWith("audio/") == true && !it.url.isNullOrBlank() }
            .map { af ->
                AudioStreamOption(
                    url = af.url!!,
                    bitrate = af.bitrate?.toLongOrNull() ?: 0L,
                    mimeType = af.type.orEmpty(),
                    codec = af.encoding.orEmpty(),
                )
            }
            .sortedByDescending { it.bitrate }

        val allVideos = (adaptiveVideos + muxed)
            .distinctBy { "${it.height}_${it.videoOnly}" }
            .sortedByDescending { it.height }

        val subtitles = dto.captions.mapNotNull { cap ->
            val subUrl = cap.url ?: return@mapNotNull null
            SubtitleTrack(
                url = normalizeUrl(node.url, subUrl),
                languageCode = cap.languageCode.orEmpty(),
                languageName = cap.label ?: cap.languageCode.orEmpty(),
                autoGenerated = false,
            )
        }

        if (dto.hlsUrl.isNullOrBlank() && allVideos.isEmpty()) {
            throw IOException("No playable streams from ${node.name}")
        }

        val thumb = dto.videoThumbnails.firstOrNull { it.quality == "high" || it.quality == "maxres" }?.url
            ?: dto.videoThumbnails.firstOrNull()?.url

        val summary = VideoSummary(
            id = videoId,
            title = dto.title.orEmpty(),
            channelId = dto.authorId.orEmpty(),
            channelName = dto.author.orEmpty(),
            channelAvatarUrl = normalizeUrl(node.url, dto.authorThumbnails.lastOrNull()?.url),
            thumbnailUrl = normalizeUrl(node.url, thumb).ifBlank {
                "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"
            },
            durationSeconds = dto.lengthSeconds ?: 0L,
            views = dto.viewCount ?: 0L,
            uploadedText = "",
            sourceLabel = node.name,
        )

        return VideoPlaybackDetails(
            video = summary,
            description = dto.description.orEmpty(),
            likes = dto.likeCount ?: 0L,
            subscriberCountText = dto.subCountText.orEmpty(),
            hlsUrl = dto.hlsUrl,
            dashUrl = dto.dashUrl,
            videoStreams = allVideos,
            audioStreams = audioStreams,
            subtitles = subtitles,
            relatedVideos = dto.recommendedVideos.mapNotNull { it.toVideoSummary(node) },
            activeSourceName = node.name,
            activeProtocol = SourceProtocol.INVIDIOUS,
        )
    }

    private fun fetchInvidiousChannel(node: InstanceNode, channelId: String): ChannelDetails {
        val body = executeGet("${node.url}/api/v1/channels/$channelId")
        val dto = invidiousChannelAdapter.fromJson(body) ?: throw IOException("Invalid Invidious channel JSON")
        return ChannelDetails(
            id = dto.authorId ?: channelId,
            name = dto.author.orEmpty(),
            avatarUrl = normalizeUrl(node.url, dto.authorThumbnails.lastOrNull()?.url),
            bannerUrl = normalizeUrl(node.url, dto.authorBanners.lastOrNull()?.url),
            description = dto.description.orEmpty(),
            subscriberCountText = formatCount(dto.subCount ?: 0L),
            videos = dto.latestVideos.mapNotNull { it.toVideoSummary(node) },
        )
    }

    private fun PipedStreamItemDto.toVideoSummary(node: InstanceNode): VideoSummary? {
        val vid = extractVideoIdFromPath(url)
        if (vid.isBlank()) return null
        return VideoSummary(
            id = vid,
            title = title.orEmpty(),
            channelId = extractChannelId(uploaderUrl),
            channelName = uploaderName.orEmpty(),
            channelAvatarUrl = normalizeUrl(node.url, uploaderAvatar),
            thumbnailUrl = normalizeUrl(node.url, thumbnail).ifBlank {
                "https://i.ytimg.com/vi/$vid/hqdefault.jpg"
            },
            durationSeconds = duration ?: 0L,
            views = views ?: 0L,
            uploadedText = uploadedDate.orEmpty(),
            shortVideo = isShort == true,
            sourceLabel = node.name,
        )
    }

    private fun InvidiousVideoDto.toVideoSummary(node: InstanceNode): VideoSummary? {
        val vid = videoId ?: return null
        val thumb = videoThumbnails.firstOrNull { it.quality == "high" || it.quality == "medium" }?.url
            ?: videoThumbnails.firstOrNull()?.url
        return VideoSummary(
            id = vid,
            title = title.orEmpty(),
            channelId = authorId.orEmpty(),
            channelName = author.orEmpty(),
            channelAvatarUrl = normalizeUrl(node.url, authorThumbnails.lastOrNull()?.url),
            thumbnailUrl = normalizeUrl(node.url, thumb).ifBlank {
                "https://i.ytimg.com/vi/$vid/hqdefault.jpg"
            },
            durationSeconds = lengthSeconds ?: 0L,
            views = viewCount ?: 0L,
            uploadedText = publishedText.orEmpty(),
            sourceLabel = node.name,
        )
    }

    companion object {
        private const val TAG = "SourceFailoverEngine"

        private val YOUTUBE_URL_REGEX = Regex(
            "(?:youtube\\.com/(?:watch\\?v=|shorts/|embed/|live/)|youtu\\.be/)([a-zA-Z0-9_-]{11})"
        )
        private val RAW_ID_REGEX = Regex("^[a-zA-Z0-9_-]{11}$")

        fun extractYouTubeVideoId(input: String): String? {
            if (RAW_ID_REGEX.matches(input)) return input
            return YOUTUBE_URL_REGEX.find(input)?.groupValues?.getOrNull(1)
        }

        private fun extractVideoIdFromPath(path: String?): String {
            if (path.isNullOrBlank()) return ""
            val vIndex = path.indexOf("v=")
            if (vIndex >= 0) {
                return path.substring(vIndex + 2).substringBefore("&").take(128)
            }
            return path.substringAfterLast("/").substringBefore("?").take(128)
        }

        private fun extractChannelId(path: String?): String {
            if (path.isNullOrBlank()) return ""
            return path.substringAfterLast("/").substringBefore("?").take(100)
        }

        private fun extractPlaylistId(path: String?): String {
            if (path.isNullOrBlank()) return ""
            val listIdx = path.indexOf("list=")
            if (listIdx >= 0) {
                return path.substring(listIdx + 5).substringBefore("&")
            }
            return path.substringAfterLast("/").substringBefore("?")
        }

        private fun normalizeUrl(baseUrl: String, maybeRelative: String?): String {
            if (maybeRelative.isNullOrBlank()) return ""
            return when {
                maybeRelative.startsWith("http://") || maybeRelative.startsWith("https://") -> maybeRelative
                maybeRelative.startsWith("//") -> "https:$maybeRelative"
                maybeRelative.startsWith("/") -> "${baseUrl.trimEnd('/')}$maybeRelative"
                else -> "${baseUrl.trimEnd('/')}/$maybeRelative"
            }
        }

        private fun parseHeight(label: String?): Int {
            if (label.isNullOrBlank()) return 0
            val match = Regex("(\\d{3,4})p").find(label)
            return match?.groupValues?.getOrNull(1)?.toIntOrNull()
                ?: label.substringAfter("x", "").toIntOrNull()
                ?: 0
        }

        fun formatCount(count: Long): String {
            if (count <= 0L) return ""
            return when {
                count >= 1_000_000 -> String.format("%.1fM", count / 1_000_000.0)
                count >= 1_000 -> String.format("%.1fK", count / 1_000.0)
                else -> count.toString()
            }
        }
    }
}
