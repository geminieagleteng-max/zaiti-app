package com.zaiti.review.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object ZaitiColors {
    val PaperBg = Color(0xFFF8F7F4)
    val CardBg = Color(0xFFFFFFFF)
    val MujiRed = Color(0xFF7F0019)
    val MujiRedSoft = Color(0xFFF5EAEB)
    val InkPrimary = Color(0xFF2B2B2B)
    val InkSecondary = Color(0xFF6B6B6B)
    val InkMuted = Color(0xFF9A9A9A)
    val Hairline = Color(0xFFE3DFD7)
    val SoftSurface = Color(0xFFF1EFE9)
}

private val ZaitiColorScheme = lightColorScheme(
    primary = ZaitiColors.MujiRed,
    onPrimary = Color.White,
    background = ZaitiColors.PaperBg,
    onBackground = ZaitiColors.InkPrimary,
    surface = ZaitiColors.CardBg,
    onSurface = ZaitiColors.InkPrimary,
    surfaceVariant = ZaitiColors.SoftSurface,
    onSurfaceVariant = ZaitiColors.InkSecondary,
    outline = ZaitiColors.Hairline
)

@Composable
fun ZaitiTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = ZaitiColorScheme,
        content = content
    )
}
