package tv.krakentv.app.theme

import android.app.UiModeManager
import android.content.Context
import android.content.res.Configuration
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight

/** True when the app runs on a television: bigger text, TV safe margins, remote control focus. */
val LocalIsTv = staticCompositionLocalOf { false }

// Every value comes from Tokens.kt, which is generated from replica/design/tokens.json.
private val scheme = darkColorScheme(
    primary = AppColor.accent,
    onPrimary = AppColor.onAccent,
    secondary = AppColor.accent2,
    onSecondary = AppColor.onAccent,
    background = AppColor.bg,
    onBackground = AppColor.text,
    surface = AppColor.surface,
    onSurface = AppColor.text,
    surfaceVariant = AppColor.surfaceRaised,
    onSurfaceVariant = AppColor.textMuted,
    surfaceContainerLowest = AppColor.bg,
    surfaceContainerLow = AppColor.surface,
    surfaceContainer = AppColor.surface,
    surfaceContainerHigh = AppColor.surfaceRaised,
    surfaceContainerHighest = AppColor.surfaceRaised,
    outline = AppColor.borderInput,
    outlineVariant = AppColor.border,
    error = AppColor.danger,
    onError = AppColor.onAccent,
)

private fun semibold(style: TextStyle) = style.copy(fontWeight = FontWeight.SemiBold)

private val phoneTypography = Typography(
    displaySmall = AppType.display,
    headlineMedium = AppType.xl,
    titleLarge = AppType.lg,
    titleMedium = semibold(AppType.base),
    bodyLarge = AppType.base,
    bodyMedium = AppType.sm,
    bodySmall = AppType.xs,
    labelLarge = semibold(AppType.base),
    labelMedium = semibold(AppType.sm),
    labelSmall = AppType.xs,
)

private val tvTypography = Typography(
    displaySmall = AppTypeTv.display,
    headlineMedium = AppTypeTv.xl,
    titleLarge = AppTypeTv.lg,
    titleMedium = semibold(AppTypeTv.base),
    bodyLarge = AppTypeTv.base,
    bodyMedium = AppTypeTv.sm,
    bodySmall = AppTypeTv.xs,
    labelLarge = semibold(AppTypeTv.base),
    labelMedium = semibold(AppTypeTv.sm),
    labelSmall = AppTypeTv.xs,
)

private val shapes = Shapes(
    small = RoundedCornerShape(AppRadius.sm),
    medium = RoundedCornerShape(AppRadius.md),
    large = RoundedCornerShape(AppRadius.lg),
)

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val isTv = remember {
        val ui = context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
        ui?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION
    }
    CompositionLocalProvider(LocalIsTv provides isTv) {
        MaterialTheme(
            colorScheme = scheme,
            typography = if (isTv) tvTypography else phoneTypography,
            shapes = shapes,
            content = content,
        )
    }
}
