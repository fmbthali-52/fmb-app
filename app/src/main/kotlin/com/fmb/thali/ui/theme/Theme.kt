package com.fmb.thali.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

@Immutable
data class StatusPalette(
  val submittedContainer: Color,
  val submittedContent: Color,
  val submittedBorder: Color,
  val notSubmittedContainer: Color,
  val notSubmittedContent: Color,
  val notSubmittedBorder: Color,
)

private val AppStatusPalette = StatusPalette(
  submittedContainer = submittedContainerLight,
  submittedContent = submittedContentLight,
  submittedBorder = submittedBorderLight,
  notSubmittedContainer = notSubmittedContainerLight,
  notSubmittedContent = notSubmittedContentLight,
  notSubmittedBorder = notSubmittedBorderLight,
)

val LocalStatusPalette = staticCompositionLocalOf { AppStatusPalette }

private val AppColorScheme = lightColorScheme(
  primary = primaryLight,
  onPrimary = onPrimaryLight,
  primaryContainer = primaryContainerLight,
  onPrimaryContainer = onPrimaryContainerLight,
  secondary = secondaryLight,
  onSecondary = onSecondaryLight,
  secondaryContainer = secondaryContainerLight,
  onSecondaryContainer = onSecondaryContainerLight,
  tertiary = tertiaryLight,
  onTertiary = onTertiaryLight,
  tertiaryContainer = tertiaryContainerLight,
  onTertiaryContainer = onTertiaryContainerLight,
  error = errorLight,
  onError = onErrorLight,
  errorContainer = errorContainerLight,
  onErrorContainer = onErrorContainerLight,
  background = backgroundLight,
  onBackground = onBackgroundLight,
  surface = surfaceLight,
  onSurface = onSurfaceLight,
  surfaceVariant = surfaceVariantLight,
  onSurfaceVariant = onSurfaceVariantLight,
  surfaceContainerLowest = surfaceContainerLowestLight,
  surfaceContainerLow = surfaceContainerLowLight,
  surfaceContainer = surfaceContainerLight,
  surfaceContainerHigh = surfaceContainerHighLight,
  outline = outlineLight,
  outlineVariant = outlineVariantLight,
)

/**
 * Fixed light theme in Midnight Navy, Royal Gold, and Warm Alabaster Cream.
 * Intentionally ignores system dark mode so the app keeps a consistent look.
 */
@Composable
fun FMBThaliTheme(
  content: @Composable () -> Unit,
) {
  CompositionLocalProvider(LocalStatusPalette provides AppStatusPalette) {
    MaterialTheme(
      colorScheme = AppColorScheme,
      typography = Typography,
      content = content,
    )
  }
}
