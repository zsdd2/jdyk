package com.wangrizhongxian.tv

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import org.junit.Assert.*
import org.junit.Test

class AlbumSceneAssetsTest {
  @Test fun separatePeopleCanShareAFullWidthProtectionBelowTheCaption() {
    val people = listOf(Rect(176f, 220f, 700f, 1080f), Rect(640f, 250f, 1100f, 1080f), Rect(1060f, 270f, 1740f, 1080f))
    assertEquals(listOf(Rect(0f, 220f, 1920f, 1080f)),
      albumBackdropProtectedAreas(people, listOf(Rect(96f, 54f, 620f, 180f))))
    assertEquals(people, albumBackdropProtectedAreas(people, listOf(Rect(96f, 54f, 620f, 200f))))
  }

  @Test fun backgroundBlurPreservesFlatPhotoColorsAndDoesNotChangeSourcePixels() {
    val color = 0xFF728B4A.toInt()
    val original = IntArray(192 * 108) { color }
    val blurred = albumBlurPixels(original, 192, 108)
    assertArrayEquals(original, blurred)
    assertNotSame(original, blurred)
  }

  @Test fun backgroundBlurSoftensEdgesWithoutWrappingOppositePhotoEdges() {
    val source = IntArray(20) { if (it < 10) 0xFFFFFFFF.toInt() else 0xFF000000.toInt() }
    val blurred = albumBlurPixels(source, 20, 1)
    assertEquals(0xFFFFFFFF.toInt(), blurred.first())
    assertEquals(0xFF000000.toInt(), blurred.last())
    assertTrue((blurred[9] and 255) in 1..254)
    assertTrue((blurred[10] and 255) in 1..254)
    assertEquals(0xFFFFFFFF.toInt(), source[9])
    assertEquals(0xFF000000.toInt(), source[10])
  }

  @Test fun backdropMaskKeepsTheTextSolidAndFeathersOnlyOutsideItsExtraMargin() {
    val bounds = listOf(Rect(400f, 300f, 800f, 600f))
    assertEquals(255, albumBackdropAlpha(400f, 300f, bounds))
    assertEquals(255, albumBackdropAlpha(800f, 600f, bounds))
    assertEquals(255, albumBackdropAlpha(388f, 450f, bounds))
    assertEquals(128, albumBackdropAlpha(268f, 450f, bounds))
    assertEquals(0, albumBackdropAlpha(148f, 450f, bounds))
    assertTrue(albumBackdropAlpha(268f, 168f, bounds) < albumBackdropAlpha(268f, 450f, bounds))
    val fade = (0..240).map { albumBackdropAlpha(388f - it, 450f, bounds) }
    assertTrue(fade.zipWithNext().all { (first, next) -> first >= next })
    assertEquals(0, albumBackdropAlpha(500f, 450f, emptyList()))
  }

  @Test fun independentTextAreasDoNotCreateASolidPlateBetweenThem() {
    val bounds = listOf(Rect(100f, 100f, 300f, 200f), Rect(1400f, 800f, 1800f, 900f))
    assertEquals(255, albumBackdropAlpha(200f, 150f, bounds))
    assertEquals(255, albumBackdropAlpha(1600f, 850f, bounds))
    assertEquals(0, albumBackdropAlpha(960f, 540f, bounds))
  }

  @Test fun broadGroupProtectionExtendsAcrossThePhotoWhenTextStaysAboveIt() {
    val people = Rect(180f, 280f, 1740f, 780f)
    val title = Rect(96f, 54f, 800f, 256f)
    val protected = albumBackdropProtectedAreas(listOf(people), listOf(title)).single()
    assertEquals(Rect(0f, 280f, 1920f, 780f), protected)
    assertTrue(albumBoundsContain(protected, people))
    assertEquals(0f, albumBackdropSubjectOpacity(0f, 400f, listOf(protected)), 0f)
    assertEquals(1f, albumBackdropSubjectOpacity(title.center.x, title.bottom, listOf(protected)), 0f)
  }

  @Test fun broadProtectionDoesNotExpandThroughSideTextOrItsRequiredGap() {
    val people = Rect(300f, 280f, 1800f, 780f)
    val sideText = Rect(96f, 320f, 260f, 500f)
    assertTrue(albumBoundsSeparated(people, sideText))
    assertEquals(listOf(people), albumBackdropProtectedAreas(listOf(people), listOf(sideText)))
    val closeTitle = Rect(96f, 54f, 800f, 257f)
    assertEquals(listOf(people), albumBackdropProtectedAreas(listOf(people), listOf(closeTitle)))
  }

  @Test fun smallSubjectProtectionKeepsItsOriginalShape() {
    val person = Rect(1200f, 300f, 1600f, 850f)
    val title = Rect(96f, 54f, 800f, 200f)
    assertEquals(listOf(person), albumBackdropProtectedAreas(listOf(person), listOf(title)))
  }

  @Test fun missingSubjectHintsDoNotCreateProtection() {
    assertTrue(albumBackdropProtectedAreas(emptyList(), listOf(Rect(96f, 54f, 800f, 200f))).isEmpty())
  }

  @Test fun subjectProtectionRemovesTheWholeAreaAndRecoversSmoothlyOverTwentyFourPixels() {
    val subjects = listOf(Rect(400f, 300f, 600f, 500f), Rect(900f, 600f, 1100f, 800f))
    for (subject in subjects) {
      for (x in listOf(subject.left, subject.center.x, subject.right)) {
        for (y in listOf(subject.top, subject.center.y, subject.bottom)) {
          assertEquals(0f, albumBackdropSubjectOpacity(x, y, subjects), 0f)
        }
      }
    }
    val fade = (0..24).map { albumBackdropSubjectOpacity(600f + it, 400f, subjects) }
    assertEquals(0f, fade.first(), 0f)
    assertEquals(.5f, fade[12], .0001f)
    assertEquals(1f, fade.last(), 0f)
    assertTrue(fade.zipWithNext().all { (first, next) -> first <= next })
    assertEquals(1f, albumBackdropSubjectOpacity(650f, 400f, subjects), 0f)
  }

  @Test fun protectionUsesDistanceToTheCornerWithoutExtendingASquareHalo() {
    val subjects = listOf(Rect(400f, 300f, 600f, 500f))
    assertEquals(albumBackdropSubjectOpacity(610f, 400f, subjects),
      albumBackdropSubjectOpacity(606f, 508f, subjects), .0001f)
    assertEquals(1f, albumBackdropSubjectOpacity(618f, 518f, subjects), 0f)
    assertEquals(1f, albumBackdropSubjectOpacity(500f, 400f, emptyList()), 0f)
  }

  @Test fun protectedPhotoPixelsStayUntintedWhileTextBeyondTheGapRemainsReadable() {
    val source = IntArray(192 * 108) { 0xFFFFFFFF.toInt() }
    val bounds = listOf(Rect(400f, 300f, 900f, 600f))
    val subjects = listOf(Rect(500f, 300f, 700f, 500f))
    for (theme in albumThemes) {
      val pixels = albumBackdropPixels(source, 192, 108, bounds,
        theme.id in listOf(2, 6, 8), theme.id == 9, subjects)
      for (y in 30 until 50) for (x in 50 until 70) assertEquals(0, pixels[y * 192 + x])
      // This sample is 25 canvas pixels beyond the subject, inside the unchanged text envelope.
      val textBackdrop = pixels[40 * 192 + 72]
      assertEquals(255, textBackdrop ushr 24)
      assertTrue(albumContrastRatio(textBackdrop, theme.titleColor.toInt(), theme.breathing.minAlpha) >= 4.5)
      assertTrue(albumContrastRatio(textBackdrop, theme.descriptionColor.toInt(), theme.breathing.minAlpha) >= 4.5)
    }
    assertTrue(source.all { it == 0xFFFFFFFF.toInt() })
  }

  @Test fun emptyOrDistantProtectionLeavesTheOriginalBackdropPixelsUnchanged() {
    val source = IntArray(192 * 108) { 0xFF7292AB.toInt() }
    val bounds = listOf(Rect(400f, 300f, 800f, 600f))
    val original = albumBackdropPixels(source, 192, 108, bounds, darkInk = false)
    assertArrayEquals(original, albumBackdropPixels(source, 192, 108, bounds, darkInk = false, protectedAreas = emptyList()))
    assertArrayEquals(original, albumBackdropPixels(source, 192, 108, bounds, darkInk = false,
      protectedAreas = listOf(Rect(1600f, 850f, 1800f, 950f))))
    assertEquals(255, original[45 * 192 + 40] ushr 24)
    assertEquals(0, original[45 * 192 + 10])
  }

  @Test fun informationSidebarReachesTheLeftScreenEdgeWithoutMovingItsTextEnvelope() {
    val text = Rect(140f, 318f, 812f, 678f)
    val backdrop = albumBackdropPrimaryBounds(text, layoutLandscape = false, bottomBand = false, themeId = 1)
    assertTrue(albumBoundsContain(backdrop, text))
    assertEquals(text.right, backdrop.right, 0f)
    for (y in listOf(0f, 540f, 1080f)) assertEquals(255, albumBackdropAlpha(0f, y, listOf(backdrop)))
    assertEquals(0, albumBackdropAlpha(1824f, 540f, listOf(backdrop)))
  }

  @Test fun galleryBandAndCinemaFlowerThemesGrowDownToTheFullScreenBottom() {
    val text = Rect(120f, 792f, 1788f, 1002f)
    val backdrops = listOf(
      albumBackdropPrimaryBounds(text, layoutLandscape = false, bottomBand = true, themeId = 1),
      albumBackdropPrimaryBounds(text, layoutLandscape = true, bottomBand = false, themeId = 5),
      albumBackdropPrimaryBounds(text, layoutLandscape = true, bottomBand = false, themeId = 8),
    )
    for (backdrop in backdrops) {
      assertTrue(albumBoundsContain(backdrop, text))
      assertEquals(text.top, backdrop.top, 0f)
      for (x in listOf(0f, 960f, 1920f)) assertEquals(255, albumBackdropAlpha(x, 1080f, listOf(backdrop)))
      assertEquals(0, albumBackdropAlpha(960f, 500f, listOf(backdrop)))
    }
  }

  @Test fun landscapeTitleGroupsBlendInFromTheirNearestScreenCorner() {
    val cases = listOf(
      Triple(Rect(120f, 650f, 900f, 980f), Offset(0f, 1080f), Offset(1920f, 0f)),
      Triple(Rect(140f, 150f, 450f, 700f), Offset(0f, 0f), Offset(1920f, 1080f)),
      Triple(Rect(1180f, 400f, 1790f, 720f), Offset(1920f, 1080f), Offset(0f, 0f)),
      Triple(Rect(1210f, 340f, 1810f, 650f), Offset(1920f, 0f), Offset(0f, 1080f)),
    )
    for ((text, nearCorner, oppositeCorner) in cases) {
      val backdrop = albumBackdropPrimaryBounds(text, layoutLandscape = true, bottomBand = false, themeId = 1)
      assertTrue(albumBoundsContain(backdrop, text))
      assertEquals(255, albumBackdropAlpha(nearCorner.x, nearCorner.y, listOf(backdrop)))
      assertEquals(0, albumBackdropAlpha(oppositeCorner.x, oppositeCorner.y, listOf(backdrop)))
    }
  }

  @Test fun backdropPixelsRetainPhotoDetailsAndDoNotMutateTheBlurredSource() {
    val source = IntArray(192 * 108) { if (it % 192 < 60) 0xFF18304C.toInt() else 0xFF94B4D8.toInt() }
    val original = source.copyOf()
    val bounds = listOf(Rect(400f, 300f, 800f, 600f))
    val pixels = albumBackdropPixels(source, 192, 108, bounds, darkInk = false)
    assertArrayEquals(original, source)
    assertNotSame(source, pixels)
    assertEquals(255, pixels[45 * 192 + 40] ushr 24)
    assertEquals(255, pixels[45 * 192 + 70] ushr 24)
    assertNotEquals(pixels[45 * 192 + 40], pixels[45 * 192 + 70])
    assertTrue((pixels[45 * 192 + 34] ushr 24) in 1..254)
    assertEquals(0, pixels[45 * 192 + 10])
    val mono = albumBackdropPixels(source, 192, 108, bounds, darkInk = false, monochrome = true)
    for (pixel in mono.filter { it ushr 24 > 0 }) {
      assertEquals((pixel ushr 16) and 255, (pixel ushr 8) and 255)
      assertEquals((pixel ushr 8) and 255, pixel and 255)
    }
    assertArrayEquals(original, source)
  }

  @Test fun neutralFallbackPixelsStillProvideReadableTextInsideTheMask() {
    val source = IntArray(192 * 108) { 0xFF606060.toInt() }
    val bounds = listOf(Rect(400f, 300f, 800f, 600f))
    for (theme in albumThemes) {
      val pixels = albumBackdropPixels(source, 192, 108, bounds, theme.id in listOf(2, 6, 8), theme.id == 9)
      val backdrop = pixels[45 * 192 + 50]
      assertEquals(255, backdrop ushr 24)
      assertTrue(albumContrastRatio(backdrop, theme.titleColor.toInt(), theme.breathing.minAlpha) >= 4.5)
      assertTrue(albumContrastRatio(backdrop, theme.descriptionColor.toInt(), theme.breathing.minAlpha) >= 4.5)
      assertEquals(0, pixels[45 * 192 + 10])
    }
  }
}
