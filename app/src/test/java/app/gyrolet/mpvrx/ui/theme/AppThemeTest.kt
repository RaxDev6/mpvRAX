/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.theme

import androidx.compose.ui.graphics.Color
import app.gyrolet.mpvrx.R
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class AppThemeTest {

  @Test
  fun testRequiredThemesExist() {
    val themeNames = AppTheme.entries.map { it.name }.toSet()
    val requiredThemes = listOf(
      "Cloudflare",
      "CottonCandy",
      "Doom",
      "Basketball",
      "Football",
      "SketchArt",
      "Love",
    )
    for (theme in requiredThemes) {
      assertTrue(themeNames.contains(theme), "Missing expected theme: $theme")
    }
  }

  @Test
  fun testBasketballThemeColors() {
    val theme = AppTheme.Basketball
    assertEquals(R.string.theme_basketball, theme.titleRes)
    assertEquals(Color(0xFFD35400), theme.primaryLight)
    assertEquals(Color(0xFFFFB585), theme.primaryDark)
    assertEquals(Color(0xFF7E5233), theme.secondaryLight)
    assertEquals(Color(0xFFE5BD9D), theme.secondaryDark)
    assertEquals(Color(0xFFA83815), theme.tertiaryLight)
    assertEquals(Color(0xFFFFB49A), theme.tertiaryDark)
    assertEquals(Color(0xFFFFF7F2), theme.backgroundLight)
    assertEquals(Color(0xFF18120E), theme.backgroundDark)

    val lightScheme = theme.getLightColorScheme()
    assertEquals(theme.primaryLight, lightScheme.primary)
    assertEquals(theme.backgroundLight, lightScheme.background)

    val darkScheme = theme.getDarkColorScheme()
    assertEquals(theme.primaryDark, darkScheme.primary)
    assertEquals(theme.backgroundDark, darkScheme.background)

    val amoledScheme = theme.getAmoledColorScheme()
    assertEquals(Color.Black, amoledScheme.background)
    assertEquals(Color.Black, amoledScheme.surface)
    assertEquals(theme.primaryDark, amoledScheme.primary)
  }

  @Test
  fun testFootballThemeColors() {
    val theme = AppTheme.Football
    assertEquals(R.string.theme_football, theme.titleRes)
    assertEquals(Color(0xFF198047), theme.primaryLight)
    assertEquals(Color(0xFF70DB8E), theme.primaryDark)
    assertEquals(Color(0xFF486751), theme.secondaryLight)
    assertEquals(Color(0xFFB0CFB7), theme.secondaryDark)
    assertEquals(Color(0xFF1D7874), theme.tertiaryLight)
    assertEquals(Color(0xFF82D7D1), theme.tertiaryDark)
    assertEquals(Color(0xFFF3F9F4), theme.backgroundLight)
    assertEquals(Color(0xFF0D1711), theme.backgroundDark)

    val lightScheme = theme.getLightColorScheme()
    assertEquals(theme.primaryLight, lightScheme.primary)

    val darkScheme = theme.getDarkColorScheme()
    assertEquals(theme.primaryDark, darkScheme.primary)

    val amoledScheme = theme.getAmoledColorScheme()
    assertEquals(Color.Black, amoledScheme.background)
    assertEquals(Color.Black, amoledScheme.surface)
    assertEquals(theme.primaryDark, amoledScheme.primary)
  }

  @Test
  fun testSketchArtThemeColors() {
    val theme = AppTheme.SketchArt
    assertEquals(R.string.theme_sketch_art, theme.titleRes)
    assertEquals(Color(0xFF444850), theme.primaryLight)
    assertEquals(Color(0xFFC4C7D2), theme.primaryDark)
    assertEquals(Color(0xFF5D6067), theme.secondaryLight)
    assertEquals(Color(0xFFC7C9D0), theme.secondaryDark)
    assertEquals(Color(0xFF6B5546), theme.tertiaryLight)
    assertEquals(Color(0xFFDDC1AB), theme.tertiaryDark)
    assertEquals(Color(0xFFF5F3EC), theme.backgroundLight)
    assertEquals(Color(0xFF141517), theme.backgroundDark)

    val lightScheme = theme.getLightColorScheme()
    assertEquals(theme.primaryLight, lightScheme.primary)

    val darkScheme = theme.getDarkColorScheme()
    assertEquals(theme.primaryDark, darkScheme.primary)

    val amoledScheme = theme.getAmoledColorScheme()
    assertEquals(Color.Black, amoledScheme.background)
    assertEquals(Color.Black, amoledScheme.surface)
    assertEquals(theme.primaryDark, amoledScheme.primary)
  }

  @Test
  fun testLoveThemeColors() {
    val theme = AppTheme.Love
    assertEquals(R.string.theme_love, theme.titleRes)
    assertEquals(Color(0xFFB8275B), theme.primaryLight)
    assertEquals(Color(0xFFFFB0C7), theme.primaryDark)
    assertEquals(Color(0xFF755160), theme.secondaryLight)
    assertEquals(Color(0xFFE5BCD0), theme.secondaryDark)
    assertEquals(Color(0xFF8B463E), theme.tertiaryLight)
    assertEquals(Color(0xFFFFB3A7), theme.tertiaryDark)
    assertEquals(Color(0xFFFFF6F8), theme.backgroundLight)
    assertEquals(Color(0xFF181014), theme.backgroundDark)

    val lightScheme = theme.getLightColorScheme()
    assertEquals(theme.primaryLight, lightScheme.primary)

    val darkScheme = theme.getDarkColorScheme()
    assertEquals(theme.primaryDark, darkScheme.primary)

    val amoledScheme = theme.getAmoledColorScheme()
    assertEquals(Color.Black, amoledScheme.background)
    assertEquals(Color.Black, amoledScheme.surface)
    assertEquals(theme.primaryDark, amoledScheme.primary)
  }

  @Test
  fun testAllThemesGenerateValidColorSchemes() {
    for (theme in AppTheme.entries) {
      val lightScheme = theme.getLightColorScheme()
      val darkScheme = theme.getDarkColorScheme()
      val amoledScheme = theme.getAmoledColorScheme()

      assertNotNull(lightScheme)
      assertNotNull(darkScheme)
      assertNotNull(amoledScheme)

      // AMOLED schemes must always have pure black background and surface
      assertEquals(Color.Black, amoledScheme.background, "AMOLED background must be Black for ${theme.name}")
      assertEquals(Color.Black, amoledScheme.surface, "AMOLED surface must be Black for ${theme.name}")

      // Visualizer palettes
      val lightPalette = theme.toVisualizerPalette(useDarkTheme = false, amoledMode = false)
      val darkPalette = theme.toVisualizerPalette(useDarkTheme = true, amoledMode = false)
      val amoledPalette = theme.toVisualizerPalette(useDarkTheme = true, amoledMode = true)

      assertNotNull(lightPalette)
      assertNotNull(darkPalette)
      assertNotNull(amoledPalette)
    }
  }

  @Test
  fun testEnumSerializationRoundTrip() {
    for (theme in AppTheme.entries) {
      val serialized = theme.name
      val deserialized = enumValueOf<AppTheme>(serialized)
      assertEquals(theme, deserialized)
    }
  }
}
