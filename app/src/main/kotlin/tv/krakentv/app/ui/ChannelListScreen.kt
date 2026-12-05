package tv.krakentv.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.paging.LoadState
import androidx.paging.PagingData
import androidx.paging.cachedIn
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import tv.krakentv.app.R
import tv.krakentv.app.data.CategoryEntity
import tv.krakentv.app.data.ChannelEntity
import tv.krakentv.app.data.ChannelWithFavorite
import tv.krakentv.app.data.SourceRepository
import tv.krakentv.app.theme.AppColor
import tv.krakentv.app.theme.AppLayout
import tv.krakentv.app.theme.AppSpace

class ChannelListViewModel(
    private val repository: SourceRepository,
    sourceId: Long,
    skippedOtherKinds: Int,
) : ViewModel() {

    val categories: StateFlow<List<CategoryEntity>> = repository.liveCategories(sourceId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _selected = MutableStateFlow<Long?>(null)
    val selected: StateFlow<Long?> = _selected.asStateFlow()

    private val _favoritesOnly = MutableStateFlow(false)
    val favoritesOnly: StateFlow<Boolean> = _favoritesOnly.asStateFlow()

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    @OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
    val channels: Flow<PagingData<ChannelWithFavorite>> =
        combine(_selected, _favoritesOnly, _query.debounce(250)) { category, fav, text -> Triple(category, fav, text) }
            .distinctUntilChanged()
            .flatMapLatest { (category, fav, text) -> repository.channels(sourceId, category, fav, text) }
            .cachedIn(viewModelScope)

    /** Kept here, not in the composable, so the scroll position survives opening the player and coming back. */
    val listState = LazyListState()

    /** How many movie and series entries the import skipped. Shown once, until dismissed. */
    private val _skippedNote = MutableStateFlow(skippedOtherKinds)
    val skippedNote: StateFlow<Int> = _skippedNote.asStateFlow()

    fun select(categoryId: Long?) {
        if (_selected.value == categoryId && !_favoritesOnly.value) return
        _selected.value = categoryId
        _favoritesOnly.value = false
        listState.requestScrollToItem(0)
    }

    fun selectFavorites() {
        _favoritesOnly.value = true
        _selected.value = null
        listState.requestScrollToItem(0)
    }

    fun onQuery(text: String) {
        _query.value = text.take(80)
        listState.requestScrollToItem(0)
    }

    fun toggleFavorite(row: ChannelWithFavorite) {
        viewModelScope.launch { repository.setFavorite(row.channel, !row.isFavorite) }
    }

    fun dismissNote() {
        _skippedNote.value = 0
    }
}

/** S06: the live channel list, with category chips. */
@Composable
fun ChannelListScreen(
    viewModel: ChannelListViewModel,
    onPlay: (ChannelEntity) -> Unit,
    onAddSource: () -> Unit,
) {
    val categories by viewModel.categories.collectAsStateWithLifecycle()
    val selected by viewModel.selected.collectAsStateWithLifecycle()
    val favoritesOnly by viewModel.favoritesOnly.collectAsStateWithLifecycle()
    val query by viewModel.query.collectAsStateWithLifecycle()
    val skipped by viewModel.skippedNote.collectAsStateWithLifecycle()
    val items = viewModel.channels.collectAsLazyPagingItems()

    ScreenFrame {
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = AppSpace.s3),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.channels_title),
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.weight(1f),
            )
            IconButton(
                onClick = onAddSource,
                modifier = Modifier.size(AppLayout.touchTargetMin).focusRing(CircleShape),
            ) {
                Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.channels_add))
            }
        }

        if (skipped > 0) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = AppSpace.s2),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    pluralStringResource(R.plurals.channels_skipped_note, skipped, skipped),
                    style = MaterialTheme.typography.bodyMedium,
                    color = AppColor.textMuted,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = viewModel::dismissNote,
                    modifier = Modifier.heightIn(min = AppLayout.touchTargetMin).focusRing(),
                ) { Text(stringResource(R.string.channels_note_dismiss)) }
            }
        }

        OutlinedTextField(
            value = query,
            onValueChange = viewModel::onQuery,
            placeholder = { Text(stringResource(R.string.channels_search)) },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { viewModel.onQuery("") }) {
                        Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.channels_search_clear))
                    }
                }
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            modifier = Modifier.fillMaxWidth().padding(vertical = AppSpace.s2).focusRing(),
        )

        run {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(AppSpace.s2),
                modifier = Modifier.fillMaxWidth().padding(vertical = AppSpace.s2),
            ) {
                item(key = "all") {
                    CategoryChip(stringResource(R.string.channels_all), selected == null && !favoritesOnly) {
                        viewModel.select(null)
                    }
                }
                item(key = "favorites") {
                    CategoryChip(stringResource(R.string.channels_favorites), favoritesOnly) { viewModel.selectFavorites() }
                }
                items(categories, key = { it.id }) { category ->
                    CategoryChip(category.name, selected == category.id) { viewModel.select(category.id) }
                }
            }
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            val refresh = items.loadState.refresh
            when {
                refresh is LoadState.Loading && items.itemCount == 0 ->
                    CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))

                refresh is LoadState.Error ->
                    MessageState(
                        message = stringResource(R.string.channels_error),
                        actionLabel = stringResource(R.string.channels_retry),
                        onAction = { items.retry() },
                    )

                items.itemCount == 0 ->
                    when {
                        favoritesOnly -> MessageState(message = stringResource(R.string.channels_no_favorites))
                        query.isNotBlank() -> MessageState(message = stringResource(R.string.channels_no_results))
                        else -> MessageState(
                            message = stringResource(R.string.channels_empty),
                            actionLabel = stringResource(R.string.channels_add),
                            onAction = onAddSource,
                        )
                    }

                else -> LazyColumn(
                    state = viewModel.listState,
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(AppSpace.s1),
                ) {
                    items(count = items.itemCount, key = items.itemKey { it.channel.id }) { index ->
                        val row = items[index]
                        if (row != null) {
                            ChannelRow(
                                channel = row.channel,
                                isFavorite = row.isFavorite,
                                onClick = { onPlay(row.channel) },
                                onToggleFavorite = { viewModel.toggleFavorite(row) },
                            )
                        } else {
                            Spacer(Modifier.heightIn(min = AppLayout.phoneChannelRowHeight))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CategoryChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, style = MaterialTheme.typography.labelMedium) },
        shape = CircleShape,
        border = null,
        colors = FilterChipDefaults.filterChipColors(
            containerColor = AppColor.surfaceRaised,
            labelColor = AppColor.text,
            selectedContainerColor = AppColor.accent,
            selectedLabelColor = AppColor.onAccent,
        ),
        modifier = Modifier.focusRing(CircleShape),
    )
}
