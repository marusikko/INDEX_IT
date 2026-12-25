package dev.folio.ui

import android.content.SharedPreferences
import androidx.compose.runtime.*

private const val INTERFACE_THEME = "interfaceTheme"
private const val LIQUID_DOTS = "liquidDots"

internal enum class InterfaceTheme(val label: String) {
    BLOCKS("Blocks"), DOTS("Dots"), GLASS2("Glass"), OVERCAST("Light Blue")
}

internal var interfaceTheme by mutableStateOf(InterfaceTheme.DOTS)
    private set

internal val glass: Boolean get() = glass2 || overcast

// Keep this separate from the Day / System / Dark appearance preference.
internal fun restoreInterfaceTheme(prefs: SharedPreferences) {
    val saved = prefs.getString(INTERFACE_THEME, null)
    if (saved == "GLASS") return prefs.chooseInterfaceTheme(InterfaceTheme.GLASS2)
    val current = InterfaceTheme.entries.firstOrNull { it.name == saved }
    if (current != null) {
        interfaceTheme = current
    } else {
        val legacy = if (prefs.getBoolean(LIQUID_DOTS, true)) InterfaceTheme.DOTS else InterfaceTheme.BLOCKS
        prefs.chooseInterfaceTheme(legacy)
    }
}

internal fun SharedPreferences.chooseInterfaceTheme(theme: InterfaceTheme) {
    edit().putString(INTERFACE_THEME, theme.name).remove(LIQUID_DOTS).apply()
    interfaceTheme = theme
}

internal val overcast: Boolean get() = interfaceTheme == InterfaceTheme.OVERCAST

@Composable
internal fun rememberLiquidEnabled(): Boolean = interfaceTheme == InterfaceTheme.DOTS
internal val glass2: Boolean get() = interfaceTheme == InterfaceTheme.GLASS2
