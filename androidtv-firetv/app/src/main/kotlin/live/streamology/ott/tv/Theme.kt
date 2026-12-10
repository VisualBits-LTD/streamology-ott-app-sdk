package live.streamology.ott.tv

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.colorResource
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme

/** Colours come from the generated brand.xml, so branding stays in app.config.json. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun OttTheme(content: @Composable () -> Unit) {
    val scheme = darkColorScheme(
        primary = colorResource(R.color.brand_primary),
        secondary = colorResource(R.color.brand_accent),
        background = colorResource(R.color.brand_background),
        surface = colorResource(R.color.brand_background).lighter(),
        onPrimary = Color.White,
        onBackground = Color.White,
        onSurface = Color.White,
    )
    MaterialTheme(colorScheme = scheme, content = content)
}

// A slightly lighter surface than the background so focus/cards stay distinguishable.
private fun Color.lighter(): Color = Color(
    red = (red + 0.12f).coerceAtMost(1f), green = (green + 0.12f).coerceAtMost(1f), blue = (blue + 0.12f).coerceAtMost(1f), alpha = alpha,
)
