package com.jk.worldclimbingtv.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme
import androidx.tv.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.jk.worldclimbingtv.R

// Beam's palette: pure black, white type, one expressive accent used for focus and progress only.
val PureBlack = Color(0xFF000000)
val DeepDarkGrey = Color(0xFF121212)
val MediumDarkGrey = Color(0xFF1E1E1E)
val CrispWhite = Color(0xFFFFFFFF)
val Silver = Color(0xFFE0E0E0)
val Muted = Color(0xFFAAB0BE)
val Accent = Color(0xFF7EA6FF)
val AccentSoft = Color(0x297EA6FF)
val LiveRed = Color(0xFFFF5252)
val Indigo = Color(0xFF5B4BFF)

object Layout {
    val Side = 48.dp
    val BarInset = 16.dp
    val HeroTextWidth = 560.dp
}

@OptIn(ExperimentalTvMaterial3Api::class)
private val ColorScheme = darkColorScheme(
    background = PureBlack,
    surface = DeepDarkGrey,
    surfaceVariant = MediumDarkGrey,
    onBackground = CrispWhite,
    onSurface = CrispWhite,
    onSurfaceVariant = Silver,
    primary = CrispWhite,
    onPrimary = PureBlack,
)

/** Inter (as the launcher banner), Latin subset bundled in res/font (licence: assets/fonts). */
val Inter = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semi_bold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold),
    Font(R.font.inter_extra_bold, FontWeight.ExtraBold),
    // Heavier requests resolve to the nearest weight that is bundled.
    Font(R.font.inter_extra_bold, FontWeight.Black),
)

@OptIn(ExperimentalTvMaterial3Api::class)
private val AppTypography: Typography = Typography().run {
    fun TextStyle.inter() = copy(fontFamily = Inter)
    Typography(
        displayLarge = displayLarge.inter(), displayMedium = displayMedium.inter(), displaySmall = displaySmall.inter(),
        headlineLarge = headlineLarge.inter(), headlineMedium = headlineMedium.inter(), headlineSmall = headlineSmall.inter(),
        titleLarge = titleLarge.inter(), titleMedium = titleMedium.inter(), titleSmall = titleSmall.inter(),
        bodyLarge = bodyLarge.inter(), bodyMedium = bodyMedium.inter(), bodySmall = bodySmall.inter(),
        labelLarge = labelLarge.inter(), labelMedium = labelMedium.inter(), labelSmall = labelSmall.inter(),
    )
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun AppTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = ColorScheme, typography = AppTypography) {
        com.jk.worldclimbingtv.ui.components.ProvideSharedTicker(content)
    }
}
