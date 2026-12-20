package com.um.carpool.core.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeContrastTest {
    @Test
    fun textRolesMeetFourPointFiveToOneInLightAndDarkThemes() {
        listOf(UmRideLightColors, UmRideDarkColors).forEach { scheme ->
            val pairs = listOf(
                "screen text" to (scheme.onBackground to scheme.background),
                "surface text" to (scheme.onSurface to scheme.surface),
                "card body" to (scheme.onSurface to scheme.surfaceContainerLow),
                "muted text" to (scheme.onSurfaceVariant to scheme.surface),
                "primary button" to (scheme.onPrimary to scheme.primary),
                "faculty badge" to (scheme.onPrimaryContainer to scheme.primaryContainer),
                "secondary badge" to (scheme.onSecondaryContainer to scheme.secondaryContainer),
                "error text" to (scheme.error to scheme.surface),
                "error badge" to (scheme.onErrorContainer to scheme.errorContainer)
            )
            pairs.forEach { (label, pair) ->
                val ratio = contrast(pair.first, pair.second)
                assertTrue("$label contrast was $ratio", ratio >= 4.5f)
            }
        }
    }

    private fun contrast(first: Color, second: Color): Float {
        val a = first.luminance()
        val b = second.luminance()
        return (maxOf(a, b) + 0.05f) / (minOf(a, b) + 0.05f)
    }
}
