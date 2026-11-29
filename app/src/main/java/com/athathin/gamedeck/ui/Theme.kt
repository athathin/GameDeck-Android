package com.athathin.gamedeck.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import com.athathin.gamedeck.data.AppSettings
import com.athathin.gamedeck.data.ThemeChoice

/**
 * GameDeck's colors: the PC app's dark and light themes and its accent colors (Settings › Appearance). Read through these
 * names everywhere; they are Compose state, so the whole app repaints the moment the theme or the accent changes.
 */
object Deck {
    var dark by mutableStateOf(true)
    var accentArgb by mutableStateOf(AppSettings.Accents[0].second)

    val Background get() = if (dark) Color(0xFF121218) else Color(0xFFF2F4F8)
    val Panel get() = if (dark) Color(0xFF1C1C26) else Color(0xFFFFFFFF)
    val Raised get() = if (dark) Color(0xFF262634) else Color(0xFFE4E8EF)
    val Text get() = if (dark) Color(0xFFF2F2F7) else Color(0xFF151922)
    val Muted get() = if (dark) Color(0xFFA0A0B4) else Color(0xFF667085)
    val Dim get() = if (dark) Color(0xFF6E6E82) else Color(0xFF8A93A3)
    val Accent get() = Color(accentArgb)
    val AccentSoft get() = Accent.copy(alpha = 0.18f)
    val Good = Color(0xFF3ECF8E)
    val Bad get() = if (dark) Color(0xFFFF6B6B) else Color(0xFFD93B3B)
}

/** True when the app should be dark: the choice in Settings, or the phone's own setting for "Follow the phone". */
@Composable
fun wantsDark(): Boolean = when (AppSettings.theme) {
    ThemeChoice.Dark -> true
    ThemeChoice.Light -> false
    ThemeChoice.System -> isSystemInDarkTheme()
}

@Composable
fun GameDeckTheme(content: @Composable () -> Unit) {
    Deck.dark = wantsDark()
    Deck.accentArgb = AppSettings.accent

    val base = if (Deck.dark) darkColorScheme() else lightColorScheme()
    MaterialTheme(
        colorScheme = base.copy(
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
