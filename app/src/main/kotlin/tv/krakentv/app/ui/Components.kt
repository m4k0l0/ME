package tv.krakentv.app.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.SubcomposeAsyncImage
import tv.krakentv.app.R
import tv.krakentv.app.data.ChannelEntity
import tv.krakentv.app.theme.AppColor
import tv.krakentv.app.theme.AppLayout
import tv.krakentv.app.theme.AppRadius
import tv.krakentv.app.theme.AppSpace
import tv.krakentv.app.theme.LocalIsTv

/**
 * The focus ring from the design spec: a 3 dp white ring and a 5% scale-up, so the item under
 * the remote control is always obvious on a TV (and under a keyboard on a phone).
 *
 * ORDER MATTERS: put this BEFORE .clickable() or .focusable() in the modifier chain, because
 * onFocusChanged reports the focus target that comes after it.
 */
fun Modifier.focusRing(shape: Shape = RoundedCornerShape(AppRadius.md)): Modifier = composed {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (focused) AppLayout.FOCUS_SCALE else 1f,
        animationSpec = tween(durationMillis = 150),
        label = "focusScale",
    )
    this
        .onFocusChanged { focused = it.isFocused }
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .then(if (focused) Modifier.border(AppLayout.focusRingWidth, AppColor.focus, shape) else Modifier)
}

/** A screen's outer frame: system bars (edge to edge) and the TV safe area, then the content. */
@Composable
fun ScreenFrame(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val isTv = LocalIsTv.current
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(AppColor.bg)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(
                horizontal = if (isTv) AppLayout.tvSafeX else AppLayout.phoneMargin,
                vertical = if (isTv) AppLayout.tvSafeY else 0.dp,
            ),
        content = content,
    )
}

/** Icon-free empty or error state: one sentence and, optionally, one action. */
@Composable
fun MessageState(
    message: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Column(
        modifier = modifier.fillMaxSize().padding(AppSpace.s5),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(message, style = MaterialTheme.typography.bodyLarge, color = AppColor.textMuted)
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.size(AppSpace.s4))
            Button(
                onClick = onAction,
                modifier = Modifier.heightIn(min = AppLayout.touchTargetMin).focusRing(),
            ) { Text(actionLabel) }
        }
    }
}

/** S06 channel row: logo, number, name. The whole row is one tap target and one screen reader stop. */
@Composable
fun ChannelRow(
    channel: ChannelEntity,
    isFavorite: Boolean,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isTv = LocalIsTv.current
    val shape = RoundedCornerShape(AppRadius.md)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .focusRing(shape)
            .clip(shape)
            .background(AppColor.surface)
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = if (isTv) AppLayout.tvChannelRowHeight else AppLayout.phoneChannelRowHeight)
            .padding(horizontal = AppSpace.s3, vertical = AppSpace.s2),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ChannelLogo(channel)
        Spacer(Modifier.width(AppSpace.s3))
        if (channel.number != null) {
            Text(
                text = channel.number.toString(),
                style = MaterialTheme.typography.bodyMedium,
                color = AppColor.textMuted,
                modifier = Modifier.width(if (isTv) 56.dp else 40.dp),
            )
        }
        Text(
            text = channel.name,
            style = MaterialTheme.typography.titleMedium,
            color = AppColor.text,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        IconButton(
            onClick = onToggleFavorite,
            modifier = Modifier.size(AppLayout.touchTargetMin).focusRing(CircleShape),
        ) {
            Icon(
                Icons.Filled.Star,
                contentDescription = stringResource(if (isFavorite) R.string.fav_remove else R.string.fav_add, channel.name),
                tint = if (isFavorite) AppColor.accent else AppColor.textMuted,
            )
        }
    }
}

/** The channel logo, or its first letter on a plain tile while loading and when it fails. */
@Composable
private fun ChannelLogo(channel: ChannelEntity) {
    val size = 48.dp
    val letter = channel.name.trim().firstOrNull()?.uppercaseChar()?.toString().orEmpty()
    val tile: @Composable () -> Unit = {
        Box(
            modifier = Modifier.size(size).background(AppColor.surfaceRaised, RoundedCornerShape(AppRadius.sm)),
            contentAlignment = Alignment.Center,
        ) {
            Text(letter, style = MaterialTheme.typography.titleMedium, color = AppColor.textMuted)
        }
    }
    if (channel.logoUrl.isNullOrBlank()) {
        tile()
    } else {
        SubcomposeAsyncImage(
            model = channel.logoUrl,
            contentDescription = null, // decorative: the channel name is read next to it
            modifier = Modifier.size(size),
            loading = { tile() },
            error = { tile() },
        )
    }
}
