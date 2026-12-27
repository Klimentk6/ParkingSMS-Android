package bg.parking.sms

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

val GreenZone = Color(0xFF2E9E5B)
val BlueZone = Color(0xFF1E6FD9)
val Danger = Color(0xFFD64545)

/** A license plate looks the same in light and dark mode. */
val PlateInk = Color(0xFF1B2230)

fun Zone.color() = if (this == Zone.GREEN) GreenZone else BlueZone

data class Palette(
    val background: Color,
    val card: Color,
    val ink: Color,
    val muted: Color,
    val border: Color,
    val chip: Color,
)

private val LightPalette = Palette(
    background = Color(0xFFF3F5F9),
    card = Color.White,
    ink = Color(0xFF1B2230),
    muted = Color(0xFF6B7385),
    border = Color(0xFFE1E5EC),
    chip = Color(0xFFE9ECF2),
)

private val DarkPalette = Palette(
    background = Color(0xFF0F131A),
    card = Color(0xFF1A202B),
    ink = Color(0xFFE8ECF3),
    muted = Color(0xFF9AA3B5),
    border = Color(0xFF2A3240),
    chip = Color(0xFF273041),
)

val LocalPalette = staticCompositionLocalOf { LightPalette }

@Composable
fun ParkingTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val palette = if (dark) DarkPalette else LightPalette
    val scheme = if (dark) {
        darkColorScheme(primary = BlueZone, background = palette.background, surface = palette.card, onSurface = palette.ink)
    } else {
        lightColorScheme(primary = BlueZone, background = palette.background, surface = palette.card, onSurface = palette.ink)
    }
    CompositionLocalProvider(LocalPalette provides palette) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}
