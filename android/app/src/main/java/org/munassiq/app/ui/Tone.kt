package org.munassiq.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** Semantic color families shared by pills and banners. */
enum class Tone { Neutral, Info, Success, Warning, Error }

@Composable fun toneContainer(tone: Tone): Color = when (tone) {
    Tone.Neutral -> MaterialTheme.colorScheme.surfaceContainerHigh
    Tone.Info -> MaterialTheme.colorScheme.secondaryContainer
    Tone.Success -> LocalCatalogTones.current.successContainer
    Tone.Warning -> LocalCatalogTones.current.warningContainer
    Tone.Error -> MaterialTheme.colorScheme.errorContainer
}

@Composable fun toneContent(tone: Tone): Color = when (tone) {
    Tone.Neutral -> MaterialTheme.colorScheme.onSurface
    Tone.Info -> MaterialTheme.colorScheme.onSecondaryContainer
    Tone.Success -> LocalCatalogTones.current.successContent
    Tone.Warning -> LocalCatalogTones.current.warningContent
    Tone.Error -> MaterialTheme.colorScheme.onErrorContainer
}
