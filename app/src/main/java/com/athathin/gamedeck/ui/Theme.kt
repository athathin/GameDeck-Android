package com.athathin.gamedeck.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** GameDeck's dark look (the colors of the PC app's dark theme and its purple accent). */
object Deck {
    val Background = Color(0xFF121218)
    val Panel = Color(0xFF1C1C26)
    val Raised = Color(0xFF262634)
    val Text = Color(0xFFF2F2F7)
    val Muted = Color(0xFFA0A0B4)
    val Dim = Color(0xFF6E6E82)
    val Accent = Color(0xFF8037FE)
    val AccentSoft = Color(0x2E8037FE)
    val Good = Color(0xFF3ECF8E)
    val Bad = Color(0xFFFF6B6B)
}

@Composable
fun GameDeckTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Deck.Accent,
            onPrimary = Color.White,
            background = Deck.Background,
            onBackground = Deck.Text,
            surface = Deck.Panel,
            onSurface = Deck.Text,
            surfaceVariant = Deck.Raised,
            onSurfaceVariant = Deck.Muted,
            surfaceContainer = Deck.Panel,
            surfaceContainerHigh = Deck.Raised,
            surfaceContainerLow = Deck.Panel,
            error = Deck.Bad,
        ),
        content = content,
    )
}
