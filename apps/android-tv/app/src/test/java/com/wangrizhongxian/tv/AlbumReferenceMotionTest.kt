package com.wangrizhongxian.tv

import androidx.compose.ui.geometry.Rect
import kotlin.math.cos
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AlbumReferenceMotionTest {
  @Test
  fun slowPanReachesTheReferencePeakAndReturnsToItsStartingCrop() {
    val start = AlbumReferenceImageMotion(1f, .48f, .46f)
    assertEquals(start, albumReferenceSlowMotion(0))
    assertEquals(AlbumReferenceImageMotion(1.065f, .55f, .46f), albumReferenceSlowMotion(9000))
    assertEquals(start, albumReferenceSlowMotion(18_000))
    assertEquals(albumReferenceSlowMotion(4500), albumReferenceSlowMotion(13_500))
  }

  @Test
  fun galleryHoldsForFourAndAHalfSecondsThenUsesTheReferenceQuinticEase() {
    assertEquals(0 to 0f, albumReferenceGalleryProgress(0))
    assertEquals(0 to 0f, albumReferenceGalleryProgress(4500))
    assertEquals(.103515625f, albumReferenceGalleryProgress(4875).second, .000001f)
    assertEquals(0 to .5f, albumReferenceGalleryProgress(5250))
    assertEquals(.896484375f, albumReferenceGalleryProgress(5625).second, .000001f)
    assertEquals(1 to 0f, albumReferenceGalleryProgress(6000))
    assertEquals(2 to 0f, albumReferenceGalleryProgress(12_000))
    assertEquals(0 to 0f, albumReferenceGalleryProgress(18_000))
  }

  @Test
  fun galleryTurnsTheAdjacentPrintsEdgewardAtTheDepthSwap() {
    val cards = albumReferenceGalleryCards(5250)
    assertEquals(listOf(0, 1, 2), cards.map { it.photoIndex })
    assertCard(cards[0], 625f, 511.89778f, 265f, .825f, .85f)
    assertCard(cards[1], 1295f, 510.71613f, 265f, -.825f, .85f)
    assertCard(cards[2], 960f, 508.72736f, 1180f, 0f, .48f)
    fun halfWidth(card: AlbumReferenceCard) = 560f * cos(card.angle) * 1750f / (1750f + card.z)
    assertTrue(cards[0].x + halfWidth(cards[0]) < cards[1].x - halfWidth(cards[1]))
  }

  @Test
  fun galleryKeepsEachPhysicalPhotoContinuousAcrossEverySlotChange() {
    for (boundary in listOf(6000L, 12_000L, 18_000L)) {
      val before = albumReferenceGalleryCards(boundary - 1)
      val after = albumReferenceGalleryCards(boundary + 1)
      before.zip(after).forEach { (a, b) ->
        assertEquals(a.photoIndex, b.photoIndex)
        assertCard(b, a.x, a.y, a.z, a.angle, a.alpha, .005f)
      }
    }
    assertEquals(listOf(290f, 960f, 1630f), albumReferenceGalleryCards(6000).map { it.x })
    assertEquals(listOf(1630f, 290f, 960f), albumReferenceGalleryCards(12_000).map { it.x })
    assertEquals(albumReferenceGalleryCards(0), albumReferenceGalleryCards(18_000))
  }

  @Test
  fun splitOpensIntoTheReferenceThreeWindowsAndAdjustsTheirDivider() {
    for (time in listOf(0L, 3000L)) {
      val pane = albumReferenceSplitPanes(time).single()
      assertEquals(0, pane.photoIndex)
      assertBounds(pane.bounds, 96f, 174f, 1728f, 612f)
    }
    val halfway = albumReferenceSplitPanes(4500)
    assertBounds(halfway[0].bounds, 96f, 174f, 1386.5f, 612f)
    assertBounds(halfway[1].bounds, 1492.5f, 174f, 331.5f, 318.24f)
    val open = albumReferenceSplitPanes(6000)
    assertEquals(listOf(0, 1, 2), open.map { it.photoIndex })
    assertBounds(open[0].bounds, 96f, 174f, 1045f, 612f)
    assertBounds(open[1].bounds, 1161f, 174f, 663f, 318.24f)
    assertBounds(open[2].bounds, 1161f, 512.24f, 663f, 273.76f)
    assertEquals(348.84f, albumReferenceSplitPanes(8000)[1].bounds.height, .001f)
    val shifted = albumReferenceSplitPanes(10_000)
    assertBounds(shifted[1].bounds, 1161f, 174f, 663f, 379.44f)
    assertBounds(shifted[2].bounds, 1161f, 573.44f, 663f, 212.56f)
  }

  @Test
  fun splitFadesTheSeaByItsRemainingHeightAndDoesNotRestoreItWhileClosing() {
    val halfway = albumReferenceSplitPanes(11_500)
    assertBounds(halfway[1].bounds, 1161f, 174f, 663f, 495.72f)
    assertBounds(halfway[2].bounds, 1161f, 679.72f, 663f, 106.28f)
    assertEquals(.99806924f, halfway[2].alpha, .000001f)
    val fading = albumReferenceSplitPanes(12_000).last()
    assertEquals(2, fading.photoIndex)
    assertEquals(47.49316f, fading.bounds.height, .001f)
    assertEquals(.20211738f, fading.alpha, .000001f)
    for (time in listOf(12_500L, 13_000L, 15_500L, 16_750L)) {
      assertEquals(listOf(0, 1), albumReferenceSplitPanes(time).map { it.photoIndex })
    }
    for (time in listOf(13_000L, 15_500L)) {
      assertBounds(albumReferenceSplitPanes(time)[1].bounds, 1161f, 174f, 663f, 612f)
    }
    val closing = albumReferenceSplitPanes(16_750)
    assertBounds(closing[0].bounds, 96f, 174f, 1386.5f, 612f)
    assertBounds(closing[1].bounds, 1492.5f, 174f, 331.5f, 612f)
    assertEquals(albumReferenceSplitPanes(0), albumReferenceSplitPanes(18_000))
    for (time in listOf(3050L, 17_950L)) assertEquals(listOf(0), albumReferenceSplitPanes(time).map { it.photoIndex })
  }

  @Test
  fun splitKeepsPhotoMotionStaticWhileTheWindowsStillAnimate() {
    val panes = albumReferenceSplitPanes(12_000)
    assertEquals(listOf(.49f, .66f, .74f), panes.map { it.motion.focusX })
    assertEquals(listOf(.40f, .50f, .64f), panes.map { it.motion.focusY })
    val expected = panes.associate { it.photoIndex to it.motion.copy(zoom = 1f) }
    for (composition in albumSplitCompositions(67, 12 * 18_000L)) {
      for (time in 0L..18_000L step 137L) {
        albumReferenceSplitPanes(time, composition = composition).forEach { pane ->
          assertEquals(expected.getValue(pane.photoIndex), pane.motion)
        }
      }
    }
    assertEquals(albumReferenceSplitPanes(0), albumReferenceSplitPanes(2999))
    assertEquals(albumReferenceSplitPanes(13_000), albumReferenceSplitPanes(15_000))
    assertTrue(albumReferenceSplitPanes(0).first().bounds != albumReferenceSplitPanes(6000).first().bounds)
  }

  @Test
  fun reducedMotionUsesAStableCompositionForEveryMode() {
    for (time in listOf(0L, 5250L, 9000L, 13_000L, 17_000L, 36_000L, Long.MAX_VALUE)) {
      assertEquals(albumReferenceSlowMotion(0), albumReferenceSlowMotion(time, reducedMotion = true))
      assertEquals(albumReferenceGalleryCards(0), albumReferenceGalleryCards(time, reducedMotion = true))
      assertEquals(albumReferenceSplitPanes(6000), albumReferenceSplitPanes(time, reducedMotion = true))
    }
  }

  @Test
  fun allModesRepeatEveryEighteenSecondsAndClampNegativeElapsedTime() {
    for (time in listOf(1L, 4500L, 5250L, 11_500L, 17_999L)) {
      assertEquals(albumReferenceSlowMotion(time), albumReferenceSlowMotion(time + 18_000))
      assertEquals(albumReferenceGalleryCards(time), albumReferenceGalleryCards(time + 18_000))
      assertEquals(albumReferenceGalleryProgress(time), albumReferenceGalleryProgress(time + 18_000))
      assertEquals(albumReferenceSplitPanes(time), albumReferenceSplitPanes(time + 18_000))
    }
    assertEquals(albumReferenceSlowMotion(0), albumReferenceSlowMotion(-1))
    assertEquals(albumReferenceGalleryCards(0), albumReferenceGalleryCards(-1))
    assertEquals(albumReferenceSplitPanes(0), albumReferenceSplitPanes(-1))
  }

  @Test
  fun coverFillsItsWindowAndUsesFocusToCropTheOverflow() {
    assertBounds(albumReferenceCoverBounds(100, 200, Rect(10f, 20f, 210f, 120f),
      AlbumReferenceImageMotion(1f, .5f, .5f)), 10f, -130f, 200f, 400f)
    assertBounds(albumReferenceCoverBounds(200, 100, Rect(0f, 0f, 100f, 100f),
      AlbumReferenceImageMotion(1f, .25f, .5f)), -25f, 0f, 200f, 100f)
    assertBounds(albumReferenceCoverBounds(100, 200, Rect(0f, 0f, 200f, 100f),
      AlbumReferenceImageMotion(1.2f, .5f, .5f)), -20f, -190f, 240f, 480f)
  }

  @Test
  fun coverRejectsInvalidImageSizesWindowsAndMotion() {
    val target = Rect(0f, 0f, 200f, 100f)
    val motion = AlbumReferenceImageMotion(1f, .5f, .5f)
    for ((width, height) in listOf(0 to 100, 100 to 0, -1 to 100, 100 to -1)) {
      assertEquals(Rect.Zero, albumReferenceCoverBounds(width, height, target, motion))
    }
    for (invalid in listOf(Rect.Zero, Rect(10f, 0f, 0f, 100f), Rect(0f, 10f, 100f, 0f),
      Rect(Float.NaN, 0f, 100f, 100f), Rect(0f, 0f, Float.POSITIVE_INFINITY, 100f))) {
      assertEquals(Rect.Zero, albumReferenceCoverBounds(100, 100, invalid, motion))
    }
    for (invalid in listOf(motion.copy(zoom = 0f), motion.copy(zoom = Float.NaN),
      motion.copy(focusX = Float.NaN), motion.copy(focusY = Float.POSITIVE_INFINITY))) {
      assertEquals(Rect.Zero, albumReferenceCoverBounds(100, 100, target, invalid))
    }
  }

  private fun assertCard(card: AlbumReferenceCard, x: Float, y: Float, z: Float, angle: Float, alpha: Float, tolerance: Float = .001f) {
    assertEquals(x, card.x, tolerance)
    assertEquals(y, card.y, tolerance)
    assertEquals(z, card.z, tolerance)
    assertEquals(angle, card.angle, tolerance)
    assertEquals(alpha, card.alpha, tolerance)
  }

  private fun assertBounds(bounds: Rect, x: Float, y: Float, width: Float, height: Float) {
    assertEquals(x, bounds.left, .001f)
    assertEquals(y, bounds.top, .001f)
    assertEquals(width, bounds.width, .001f)
    assertEquals(height, bounds.height, .001f)
  }
}
