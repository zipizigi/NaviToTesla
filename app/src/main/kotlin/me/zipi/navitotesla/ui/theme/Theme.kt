package me.zipi.navitotesla.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import me.zipi.navitotesla.R

/** 색의 출처는 `res/values/colors.xml` 하나. XML 테마(액티비티 창, 접근성 안내 창)와 같은 값을 씀. */
@Composable
fun NaviToTeslaTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(colorScheme = if (darkTheme) darkScheme() else lightScheme(), typography = AppTypography, content = content)
}

@Composable
private fun lightScheme(): ColorScheme =
    lightColorScheme(
        primary = colorResource(R.color.md_primary_light),
        onPrimary = colorResource(R.color.md_on_primary_light),
        primaryContainer = colorResource(R.color.md_primary_container_light),
        onPrimaryContainer = colorResource(R.color.md_on_primary_container_light),
        secondary = colorResource(R.color.md_secondary_light),
        onSecondary = colorResource(R.color.md_on_secondary_light),
        secondaryContainer = colorResource(R.color.md_secondary_container_light),
        onSecondaryContainer = colorResource(R.color.md_on_secondary_container_light),
        background = colorResource(R.color.md_background_light),
        onBackground = colorResource(R.color.md_on_background_light),
        surface = colorResource(R.color.md_surface_light),
        onSurface = colorResource(R.color.md_on_surface_light),
        surfaceVariant = colorResource(R.color.md_surface_variant_light),
        onSurfaceVariant = colorResource(R.color.md_on_surface_variant_light),
        surfaceContainer = colorResource(R.color.md_surface_container_light),
        surfaceContainerHigh = colorResource(R.color.md_surface_container_high_light),
        outline = colorResource(R.color.md_outline_light),
        outlineVariant = colorResource(R.color.md_outline_variant_light),
        error = colorResource(R.color.md_error_light),
        onError = colorResource(R.color.md_on_error_light),
    )

@Composable
private fun darkScheme(): ColorScheme =
    darkColorScheme(
        primary = colorResource(R.color.md_primary_dark),
        onPrimary = colorResource(R.color.md_on_primary_dark),
        primaryContainer = colorResource(R.color.md_primary_container_dark),
        onPrimaryContainer = colorResource(R.color.md_on_primary_container_dark),
        secondary = colorResource(R.color.md_secondary_dark),
        onSecondary = colorResource(R.color.md_on_secondary_dark),
        secondaryContainer = colorResource(R.color.md_secondary_container_dark),
        onSecondaryContainer = colorResource(R.color.md_on_secondary_container_dark),
        background = colorResource(R.color.md_background_dark),
        onBackground = colorResource(R.color.md_on_background_dark),
        surface = colorResource(R.color.md_surface_dark),
        onSurface = colorResource(R.color.md_on_surface_dark),
        surfaceVariant = colorResource(R.color.md_surface_variant_dark),
        onSurfaceVariant = colorResource(R.color.md_on_surface_variant_dark),
        surfaceContainer = colorResource(R.color.md_surface_container_dark),
        surfaceContainerHigh = colorResource(R.color.md_surface_container_high_dark),
        outline = colorResource(R.color.md_outline_dark),
        outlineVariant = colorResource(R.color.md_outline_variant_dark),
        error = colorResource(R.color.md_error_dark),
        onError = colorResource(R.color.md_on_error_dark),
    )

// 한글처럼 기본 글꼴보다 키가 큰 글자가 있는 줄은 지정한 줄 높이보다 커져야 함.
// 줄 높이를 최솟값으로만 씀.
private val FallbackLineHeight = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None, LineHeightStyle.Mode.Minimum)

private fun TextStyle.withFallbackLineHeight() = copy(lineHeightStyle = FallbackLineHeight)

private val AppTypography =
    Typography().run {
        copy(
            displayLarge = displayLarge.withFallbackLineHeight(),
            displayMedium = displayMedium.withFallbackLineHeight(),
            displaySmall = displaySmall.withFallbackLineHeight(),
            headlineLarge = headlineLarge.withFallbackLineHeight(),
            headlineMedium = headlineMedium.withFallbackLineHeight(),
            headlineSmall = headlineSmall.withFallbackLineHeight(),
            titleLarge = titleLarge.withFallbackLineHeight(),
            titleMedium = titleMedium.withFallbackLineHeight(),
            titleSmall = titleSmall.withFallbackLineHeight(),
            bodyLarge = bodyLarge.withFallbackLineHeight(),
            bodyMedium = bodyMedium.withFallbackLineHeight(),
            bodySmall = bodySmall.withFallbackLineHeight(),
            labelLarge = labelLarge.withFallbackLineHeight(),
            labelMedium = labelMedium.withFallbackLineHeight(),
            labelSmall = labelSmall.withFallbackLineHeight(),
        )
    }

/** 점검 항목의 정상 표시에 쓰는 색. Material 색 체계에 없는 값. */
val ColorScheme.success: Color
    @Composable get() = colorResource(if (isSystemInDarkTheme()) R.color.md_success_dark else R.color.md_success_light)

object Space {
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 24.dp

    /** 스크롤 내용 맨 아래에 두는 여백. */
    val scrollBottom = 88.dp
}

object CardSpec {
    val radius = 16.dp
    val padding = 16.dp
}
