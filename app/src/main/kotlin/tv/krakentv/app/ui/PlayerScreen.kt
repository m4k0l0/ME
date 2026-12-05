package tv.krakentv.app.ui

import android.view.ViewGroup
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import tv.krakentv.app.R
import tv.krakentv.app.theme.AppColor
import tv.krakentv.app.theme.AppLayout
import tv.krakentv.app.theme.AppSpace

private data class PlayerError(val httpCode: Int?)

/**
 * S12: full screen playback of one stream.
 *
 * First version: Media3's own controls are used as they are. The custom controls from
 * replica/design/components.md (PlayerControls) are a later step.
 */
@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(title: String, url: String, onBack: () -> Unit) {
    val context = LocalContext.current
    var error by remember(url) { mutableStateOf<PlayerError?>(null) }
    var attempt by remember(url) { mutableIntStateOf(0) }
    var controlsVisible by remember(url) { mutableStateOf(true) }

    // A new player per attempt: the old one is released below, in onDispose.
    val player = remember(url, attempt) {
        val httpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent("KrakenTV/0.1 (Android)")
            .setAllowCrossProtocolRedirects(true) // many providers redirect between http and https
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(15_000)
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(context).setDataSourceFactory(httpFactory))
            .build()
            .apply {
                setMediaItem(MediaItem.fromUri(url))
                playWhenReady = true
                prepare()
            }
    }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlayerError(playbackError: PlaybackException) {
                val http = playbackError.cause as? HttpDataSource.InvalidResponseCodeException
                error = PlayerError(http?.responseCode)
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }

    // Do not keep playing (and using data) when the app goes to the background.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { player.pause() }

    // Keep the screen on while watching.
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                PlayerView(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
                    useController = true
                    controllerShowTimeoutMs = 4_000
                    setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                    setControllerVisibilityListener(
                        PlayerView.ControllerVisibilityListener { visibility ->
                            controlsVisible = visibility == android.view.View.VISIBLE
                        },
                    )
                    isFocusable = true
                    post { requestFocus() } // so the remote control's keys reach the player
                }
            },
            update = { it.player = player },
        )

        // Title bar, shown together with the player's own controls.
        AnimatedVisibility(visible = controlsVisible || error != null, modifier = Modifier.align(Alignment.TopStart)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.7f), Color.Transparent)))
                    .padding(horizontal = AppSpace.s3, vertical = AppSpace.s2),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.size(AppLayout.touchTargetMin).focusRing(CircleShape),
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.player_back),
                        tint = AppColor.text,
                    )
                }
                Spacer(Modifier.size(AppSpace.s2))
                Text(
                    title,
                    style = MaterialTheme.typography.titleLarge,
                    color = AppColor.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        error?.let { err ->
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .background(Color.Black.copy(alpha = 0.75f))
                    .padding(AppSpace.s5),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(AppSpace.s4),
            ) {
                Text(
                    text = if (err.httpCode != null) {
                        stringResource(R.string.player_error_http, err.httpCode)
                    } else {
                        stringResource(R.string.player_error)
                    },
                    style = MaterialTheme.typography.bodyLarge,
                    color = AppColor.text,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(AppSpace.s3)) {
                    Button(
                        onClick = {
                            error = null
                            attempt++
                        },
                        modifier = Modifier.heightIn(min = AppLayout.touchTargetMin).focusRing(),
                    ) { Text(stringResource(R.string.player_retry)) }
                    OutlinedButton(
                        onClick = onBack,
                        modifier = Modifier.heightIn(min = AppLayout.touchTargetMin).focusRing(),
                    ) { Text(stringResource(R.string.player_back)) }
                }
            }
        }
    }
}
