package com.wangrizhongxian.tv

import org.junit.Assert.*
import org.junit.Test

class AlbumContrastTest {
  @Test fun texturedBackdropKeepsEveryThemeReadableOverSnowNightAndFallbackPixels() {
    for (theme in albumThemes) for (background in listOf(0xFFFFFFFF.toInt(), 0xFF000000.toInt(), 0xFF606060.toInt())) {
      val composed = albumBackdropTone(background, theme.id in listOf(2, 6, 8))
      for (ink in listOf(theme.titleColor, theme.descriptionColor)) {
        assertTrue("theme=${theme.id} background=$background ink=$ink",
          albumContrastRatio(composed, ink.toInt(), theme.breathing.minAlpha) >= 4.5)
      }
      assertTrue("metadata theme=${theme.id} background=$background",
        albumContrastRatio(composed, theme.descriptionColor.toInt()) >= 4.5)
    }
  }
  @Test fun backdropTonePreservesPhotoLuminanceAndSubtleColor() {
    val source = 0xFF366A9C.toInt()
    for (darkInk in listOf(false, true)) {
      val night = albumBackdropTone(0xFF000000.toInt(), darkInk)
      val snow = albumBackdropTone(0xFFFFFFFF.toInt(), darkInk)
      val tinted = albumBackdropTone(source, darkInk)
      assertTrue((night and 255) < (tinted and 255))
      assertTrue((tinted and 255) < (snow and 255))
      assertTrue(((tinted ushr 16) and 255) < ((tinted ushr 8) and 255))
      assertTrue(((tinted ushr 8) and 255) < (tinted and 255))
      assertEquals(255, tinted ushr 24)
    }
    assertEquals(48, albumBackdropTone(0xFF000000.toInt(), false) and 255)
    assertEquals(88, albumBackdropTone(0xFFFFFFFF.toInt(), false) and 255)
    assertEquals(184, albumBackdropTone(0xFF000000.toInt(), true) and 255)
    assertEquals(224, albumBackdropTone(0xFFFFFFFF.toInt(), true) and 255)
  }
  @Test fun extremeContrastMatchesTheStandardAndIdenticalInkFails() {
    assertEquals(21.0, albumContrastRatio(0x000000, 0xffffff), .001)
    assertEquals(1.0, albumContrastRatio(0xffffff, 0xffffff), .001)
    assertTrue(albumContrastRatio(0xfafafa, 0xfff4df) < 4.5)
    assertTrue(albumContrastRatio(0x111715, 0x29465c) < 4.5)
  }
  @Test fun breathingOpacityMustStillBeReadableAtItsLowestPoint() {
    assertTrue(albumContrastRatio(0x20262b, 0xfff4df, .94f) >= 4.5)
    assertTrue(albumContrastRatio(0xf8f4e9, 0x302d28, .94f) >= 4.5)
    assertTrue(albumContrastRatio(0x777777, 0xffffff, .94f) < 4.5)
  }
}
