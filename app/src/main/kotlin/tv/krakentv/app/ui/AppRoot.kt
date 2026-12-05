package tv.krakentv.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import tv.krakentv.app.data.ChannelEntity
import tv.krakentv.app.data.SourceRepository
import tv.krakentv.app.theme.AppColor

sealed interface Route {
    /** [token] makes every visit a new screen with a fresh ViewModel, so an old "added" result never replays. */
    data class AddSource(val firstRun: Boolean, val token: Long = System.nanoTime()) : Route
    data class Channels(val sourceId: Long, val skippedOtherKinds: Int = 0) : Route
    data class Player(val title: String, val url: String) : Route
}

/** A tiny back stack. Navigation between three screens does not need a navigation library yet. */
class AppViewModel(private val repository: SourceRepository) : ViewModel() {
    private val stack = ArrayDeque<Route>()
    private val _route = MutableStateFlow<Route?>(null)
    val route: StateFlow<Route?> = _route.asStateFlow()

    init {
        viewModelScope.launch {
            val first = repository.firstSourceId()
            reset(if (first == null) Route.AddSource(firstRun = true) else Route.Channels(first))
        }
    }

    fun push(route: Route) {
        stack.addLast(route)
        _route.value = route
    }

    /** Xtream stream addresses are built from the encrypted login, so opening the player is a lookup first. */
    fun play(channel: ChannelEntity) {
        viewModelScope.launch {
            val url = repository.resolveStreamUrl(channel) ?: return@launch
            push(Route.Player(channel.name, url))
        }
    }

    fun pop() {
        if (stack.size > 1) {
            stack.removeLast()
            _route.value = stack.last()
        }
    }

    fun reset(route: Route) {
        stack.clear()
        stack.addLast(route)
        _route.value = route
    }
}

@Composable
fun AppRoot(repository: SourceRepository) {
    val nav: AppViewModel = viewModel(factory = viewModelFactory { initializer { AppViewModel(repository) } })
    val route by nav.route.collectAsStateWithLifecycle()

    // Back leaves the app from the first screen, and goes up one level from the others.
    BackHandler(enabled = route is Route.Player || (route as? Route.AddSource)?.firstRun == false) { nav.pop() }

    when (val r = route) {
        null -> Box(Modifier.fillMaxSize().background(AppColor.bg), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }

        is Route.AddSource -> {
            val vm: AddSourceViewModel = viewModel(
                key = "add-${r.token}",
                factory = viewModelFactory { initializer { AddSourceViewModel(repository) } },
            )
            AddSourceScreen(viewModel = vm, onAdded = { result ->
                nav.reset(Route.Channels(result.sourceId, result.skippedOtherKinds))
            })
        }

        is Route.Channels -> {
            val vm: ChannelListViewModel = viewModel(
                key = "channels-${r.sourceId}",
                factory = viewModelFactory {
                    initializer { ChannelListViewModel(repository, r.sourceId, r.skippedOtherKinds) }
                },
            )
            ChannelListScreen(
                viewModel = vm,
                onPlay = nav::play,
                onAddSource = { nav.push(Route.AddSource(firstRun = false)) },
            )
        }

        is Route.Player -> PlayerScreen(title = r.title, url = r.url, onBack = nav::pop)
    }
}
