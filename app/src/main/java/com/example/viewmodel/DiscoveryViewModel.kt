package com.example.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.model.ChannelDetails
import com.example.data.model.InstanceNode
import com.example.data.model.SearchFilter
import com.example.data.model.SearchResultItem
import com.example.data.model.SourceProtocol
import com.example.data.model.UiState
import com.example.data.model.VideoSummary
import com.example.data.network.SourceFailoverEngine
import com.example.data.network.SourceStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class HomeCategory(val label: String, val searchTerm: String?) {
    ALL("الرائج الآن", null),
    TECH("تقنية", "شروحات تقنية برمجة"),
    GAMING("ألعاب", "العاب فيديو قيمبلاي"),
    MUSIC("موسيقى", "موسيقى هادئة"),
    SCIENCE("علوم ومعرفة", "وثائقي علوم"),
    PODCAST("بودكاست", "بودكاست عربي"),
}

class DiscoveryViewModel(
    val sourceEngine: SourceFailoverEngine,
) : ViewModel() {

    val sourceStatus: StateFlow<SourceStatus> = sourceEngine.status
    val instances: StateFlow<List<InstanceNode>> = sourceEngine.nodes

    private val _selectedCategory = MutableStateFlow(HomeCategory.ALL)
    val selectedCategory: StateFlow<HomeCategory> = _selectedCategory.asStateFlow()

    private val _trendingState = MutableStateFlow<UiState<List<VideoSummary>>>(UiState.Loading)
    val trendingState: StateFlow<UiState<List<VideoSummary>>> = _trendingState.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _searchFilter = MutableStateFlow(SearchFilter.ALL)
    val searchFilter: StateFlow<SearchFilter> = _searchFilter.asStateFlow()

    private val _searchState = MutableStateFlow<UiState<List<SearchResultItem>>>(UiState.Success(emptyList()))
    val searchState: StateFlow<UiState<List<SearchResultItem>>> = _searchState.asStateFlow()

    private val _recentSearches = MutableStateFlow<List<String>>(emptyList())
    val recentSearches: StateFlow<List<String>> = _recentSearches.asStateFlow()

    private val _channelState = MutableStateFlow<UiState<ChannelDetails>>(UiState.Loading)
    val channelState: StateFlow<UiState<ChannelDetails>> = _channelState.asStateFlow()

    private val _isProbingInstances = MutableStateFlow(false)
    val isProbingInstances: StateFlow<Boolean> = _isProbingInstances.asStateFlow()

    init {
        loadFeed(HomeCategory.ALL)
    }

    fun selectCategory(category: HomeCategory) {
        if (_selectedCategory.value == category && _trendingState.value is UiState.Success) return
        _selectedCategory.value = category
        loadFeed(category)
    }

    fun refreshFeed() {
        loadFeed(_selectedCategory.value)
    }

    private fun loadFeed(category: HomeCategory) {
        viewModelScope.launch {
            _trendingState.value = UiState.Loading
            val term = category.searchTerm
            val result = if (term == null) {
                sourceEngine.getTrending(region = "US")
            } else {
                sourceEngine.search(term, SearchFilter.VIDEOS).map { items ->
                    items.filterIsInstance<SearchResultItem.Video>().map { it.video }
                }
            }
            _trendingState.value = result.fold(
                onSuccess = { UiState.Success(it) },
                onFailure = { UiState.Error(it.localizedMessage ?: "تعذر تحميل المحتوى من المصادر المتاحة") },
            )
        }
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun updateSearchFilter(filter: SearchFilter) {
        _searchFilter.value = filter
        if (_searchQuery.value.isNotBlank()) {
            executeSearch(_searchQuery.value)
        }
    }

    fun executeSearch(rawQuery: String = _searchQuery.value) {
        val trimmed = rawQuery.trim()
        if (trimmed.isBlank()) return
        _searchQuery.value = trimmed
        _recentSearches.value = (listOf(trimmed) + _recentSearches.value.filterNot { it == trimmed }).take(8)
        viewModelScope.launch {
            _searchState.value = UiState.Loading
            val result = sourceEngine.search(trimmed, _searchFilter.value)
            _searchState.value = result.fold(
                onSuccess = { UiState.Success(it) },
                onFailure = { UiState.Error(it.localizedMessage ?: "فشل البحث، جرب تبديل المصدر") },
            )
        }
    }

    fun loadChannel(channelId: String) {
        if (channelId.isBlank()) return
        viewModelScope.launch {
            _channelState.value = UiState.Loading
            val result = sourceEngine.getChannelDetails(channelId)
            _channelState.value = result.fold(
                onSuccess = { UiState.Success(it) },
                onFailure = { UiState.Error(it.localizedMessage ?: "تعذر تحميل بيانات القناة") },
            )
        }
    }

    fun selectInstance(node: InstanceNode) {
        sourceEngine.selectActiveNode(node)
        refreshFeed()
    }

    fun probeInstances() {
        if (_isProbingInstances.value) return
        viewModelScope.launch {
            _isProbingInstances.value = true
            sourceEngine.probeAllInstances()
            _isProbingInstances.value = false
        }
    }

    fun applySourcePreferences(protocolId: String, customUrl: String) {
        val protocol = SourceProtocol.entries.firstOrNull { it.id == protocolId } ?: SourceProtocol.AUTO
        sourceEngine.updatePreferences(protocol, customUrl)
    }
}
