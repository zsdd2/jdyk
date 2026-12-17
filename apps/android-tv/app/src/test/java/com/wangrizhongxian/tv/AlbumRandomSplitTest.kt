package com.wangrizhongxian.tv

import androidx.compose.ui.geometry.Rect
import kotlin.math.max
import kotlin.math.min
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AlbumRandomSplitTest {
  private val frame = Rect(96f, 174f, 1824f, 786f)
  private val layouts = AlbumSplitLayout.entries

  @Test
  fun generatedCompositionsAreRepeatableAndCoverTheWholeScene() {
    val durations = mapOf(-1L to 1, 0L to 1, 1L to 1, 18_000L to 1,
      18_001L to 2, 36_000L to 2, 36_001L to 3, 108_000L to 6)
    for (seed in listOf(Int.MIN_VALUE, -1, 0, 1, 67, Int.MAX_VALUE)) {
      for ((duration, count) in durations) {
        val compositions = albumSplitCompositions(seed, duration)
        assertEquals("seed=$seed duration=$duration", count, compositions.size)
        assertEquals(compositions, albumSplitCompositions(seed, duration))
      }
    }
  }

  @Test
  fun everyShuffleBagContainsAllLayoutsWithoutRepeatingAcrossItsBoundary() {
    for (seed in 0 until 16) {
      val compositions = albumSplitCompositions(seed, 24 * 18_000L)
      compositions.chunked(layouts.size).forEach { bag ->
        assertEquals("seed=$seed bag=$bag", layouts.toSet(), bag.map { it.layout }.toSet())
      }
      compositions.zipWithNext().forEach { (first, second) ->
        assertNotEquals("seed=$seed", first.layout, second.layout)
      }
    }
  }

  @Test
  fun differentSeedsVaryRatiosNeighborOrderAndStageOrder() {
    val sequences = (0 until 32).map { albumSplitCompositions(it, 108_000L) }
    val compositions = sequences.flatten()
    assertTrue(sequences.distinct().size > 1)
    assertTrue(compositions.map { it.mainFraction }.distinct().size > 1)
    assertTrue(compositions.map { it.secondaryStart }.distinct().size > 1)
    assertTrue(compositions.map { it.secondaryEnd }.distinct().size > 1)
    assertEquals(setOf(false, true), compositions.map { it.swapNeighbors }.toSet())
    assertEquals(setOf(false, true), compositions.map { it.pairFirst }.toSet())
  }

  @Test
  fun sampledRandomCyclesKeepDistinctPhotosInsideTheFixedFrameWithoutOverlap() {
    val samples = (0L..18_000L step 137L).toList() + listOf(
      2999L, 3000L, 3001L, 5999L, 6000L, 6001L, 9000L, 10_000L,
      12_500L, 12_999L, 13_000L, 13_001L, 15_499L, 15_500L, 15_501L, 17_999L, 18_000L,
    )
    for (seed in 0 until 8) {
      for (composition in albumSplitCompositions(seed, 12 * 18_000L)) {
        for (elapsed in samples) {
          assertValidPanes(albumReferenceSplitPanes(elapsed, composition = composition),
            "seed=$seed elapsed=$elapsed composition=$composition")
        }
      }
    }
  }

  @Test
  fun eachLayoutPlacesItsMainPhotoOnTheNamedEdgeAndColumnsStayFullHeight() {
    val geometry = layouts.map { layout ->
      val panes = albumReferenceSplitPanes(6000, composition = AlbumSplitComposition(layout = layout))
      assertEquals(3, panes.size)
      val main = panes.single { it.photoIndex == 0 }.bounds
      val neighbors = panes.filter { it.photoIndex != 0 }.map { it.bounds }
      when (layout) {
        AlbumSplitLayout.MainLeft, AlbumSplitLayout.ColumnsLeft -> {
          assertEquals(frame.left, main.left, .001f)
          assertEquals(frame.height, main.height, .001f)
          assertTrue(neighbors.all { main.right < it.left })
        }
        AlbumSplitLayout.MainRight, AlbumSplitLayout.ColumnsRight -> {
          assertEquals(frame.right, main.right, .001f)
          assertEquals(frame.height, main.height, .001f)
          assertTrue(neighbors.all { it.right < main.left })
        }
        AlbumSplitLayout.MainTop -> {
          assertEquals(frame.top, main.top, .001f)
          assertEquals(frame.width, main.width, .001f)
          assertTrue(neighbors.all { main.bottom < it.top })
        }
        AlbumSplitLayout.MainBottom -> {
          assertEquals(frame.bottom, main.bottom, .001f)
          assertEquals(frame.width, main.width, .001f)
          assertTrue(neighbors.all { it.bottom < main.top })
        }
      }
      when (layout) {
        AlbumSplitLayout.MainLeft, AlbumSplitLayout.MainRight -> {
          assertEquals(neighbors[0].left, neighbors[1].left, .001f)
          assertEquals(neighbors[0].right, neighbors[1].right, .001f)
          assertTrue(neighbors[0].bottom < neighbors[1].top)
        }
        AlbumSplitLayout.MainTop, AlbumSplitLayout.MainBottom -> {
          assertEquals(neighbors[0].top, neighbors[1].top, .001f)
          assertEquals(neighbors[0].bottom, neighbors[1].bottom, .001f)
          assertTrue(neighbors[0].right < neighbors[1].left)
        }
        AlbumSplitLayout.ColumnsLeft, AlbumSplitLayout.ColumnsRight -> {
          neighbors.forEach {
            assertEquals(frame.top, it.top, .001f)
            assertEquals(frame.bottom, it.bottom, .001f)
          }
          assertTrue(neighbors[0].right < neighbors[1].left || neighbors[1].right < neighbors[0].left)
        }
      }
      panes.map { it.bounds }
    }
    assertEquals(layouts.size, geometry.distinct().size)
  }

  @Test
  fun compositionChangesAtCycleBoundariesKeepTheMainPhotoContinuous() {
    for (seed in 0 until 16) {
      albumSplitCompositions(seed, 12 * 18_000L).zipWithNext().forEach { (old, next) ->
        val end = albumReferenceSplitPanes(18_000, composition = old).single()
        val start = albumReferenceSplitPanes(0, composition = next).single()
        assertEquals(0, start.photoIndex)
        assertEquals(frame, start.bounds)
        assertEquals(start, end)
        val before = albumReferenceSplitPanes(17_999, composition = old).single()
        val after = albumReferenceSplitPanes(18_001, composition = next).single()
        assertEquals(0, before.photoIndex)
        assertEquals(0, after.photoIndex)
        assertBoundsClose(before.bounds, after.bounds)
        assertEquals(before.motion.zoom, after.motion.zoom, .00001f)
        assertEquals(before.motion.focusX, after.motion.focusX, .00001f)
        assertEquals(before.motion.focusY, after.motion.focusY, .00001f)
        assertEquals(before.alpha, after.alpha, .00001f)
      }
    }
  }

  @Test
  fun swappingNeighborsMovesTheirWindowsButKeepsMotionAttachedToEachPhoto() {
    for (layout in layouts) {
      val composition = AlbumSplitComposition(layout = layout)
      for (elapsed in listOf(6000L, 8000L, 10_000L)) {
        val original = albumReferenceSplitPanes(elapsed, composition = composition).associateBy { it.photoIndex }
        val swapped = albumReferenceSplitPanes(elapsed, composition = composition.copy(swapNeighbors = true))
          .associateBy { it.photoIndex }
        assertEquals(setOf(0, 1, 2), swapped.keys)
        assertEquals(original.getValue(0), swapped.getValue(0))
        assertEquals(original.getValue(1).bounds, swapped.getValue(2).bounds)
        assertEquals(original.getValue(2).bounds, swapped.getValue(1).bounds)
        for (photoIndex in 1..2) {
          assertEquals(original.getValue(photoIndex).motion, swapped.getValue(photoIndex).motion)
          assertEquals(original.getValue(3 - photoIndex).alpha, swapped.getValue(photoIndex).alpha, .000001f)
        }
      }
    }
  }

  @Test
  fun pairFirstAndTrioFirstVisitTheirStagesInTheRequestedOrder() {
    for (layout in layouts) {
      for (swapNeighbors in listOf(false, true)) {
        val trioFirst = AlbumSplitComposition(layout = layout, swapNeighbors = swapNeighbors)
        val pairFirst = trioFirst.copy(pairFirst = true)
        assertEquals(3, albumReferenceSplitPanes(6000, composition = trioFirst).size)
        assertEquals(2, albumReferenceSplitPanes(14_000, composition = trioFirst).size)
        assertEquals(2, albumReferenceSplitPanes(6000, composition = pairFirst).size)
        assertEquals(3, albumReferenceSplitPanes(10_000, composition = pairFirst).size)
        for (composition in listOf(trioFirst, pairFirst)) {
          for (elapsed in listOf(0L, 3000L, 18_000L)) {
            assertEquals(listOf(0), albumReferenceSplitPanes(elapsed, composition = composition).map { it.photoIndex })
          }
        }
      }
    }
  }

  @Test
  fun reducedMotionFreezesEveryCompositionIncludingItsPhotoMotionAtSixSeconds() {
    for (composition in albumSplitCompositions(38, 24 * 18_000L)) {
      val frozen = albumReferenceSplitPanes(6000, composition = composition)
      for (elapsed in listOf(-1L, 0L, 4500L, 9000L, 14_000L, 17_999L, 36_000L, Long.MAX_VALUE)) {
        assertEquals(frozen, albumReferenceSplitPanes(elapsed, reducedMotion = true, composition = composition))
      }
    }
  }

  @Test
  fun reevaluatingAPausedFrameIsIndependentOfCallsForOtherTimesAndSeeds() {
    val compositions = albumSplitCompositions(19, 12 * 18_000L)
    for ((index, composition) in compositions.withIndex()) {
      for (elapsed in listOf(0L, 4500L, 6000L, 8000L, 11_500L, 16_750L)) {
        val paused = albumReferenceSplitPanes(elapsed, composition = composition)
        albumReferenceSplitPanes(elapsed + 2300, composition = compositions[(index + 1) % compositions.size])
        albumSplitCompositions(index + 100, 108_000L)
        assertEquals(paused, albumReferenceSplitPanes(elapsed, composition = composition))
        assertEquals(paused, albumReferenceSplitPanes(elapsed + 18_000, composition = composition))
      }
      assertEquals(albumReferenceSplitPanes(0, composition = composition),
        albumReferenceSplitPanes(-1, composition = composition))
    }
  }

  private fun assertValidPanes(panes: List<AlbumReferencePane>, context: String) {
    assertTrue(context, panes.size in 1..3)
    assertEquals(context, panes.size, panes.map { it.photoIndex }.distinct().size)
    assertTrue(context, panes.any { it.photoIndex == 0 })
    panes.forEach { pane ->
      assertTrue(context, pane.photoIndex in 0..2)
      assertTrue(context, pane.alpha.isFinite() && pane.alpha in 0f..1f)
      val bounds = pane.bounds
      assertTrue(context, listOf(bounds.left, bounds.top, bounds.right, bounds.bottom).all { it.isFinite() })
      assertTrue(context, bounds.width > 0f && bounds.height > 0f)
      assertTrue(context, bounds.left >= frame.left - .001f && bounds.top >= frame.top - .001f)
      assertTrue(context, bounds.right <= frame.right + .001f && bounds.bottom <= frame.bottom + .001f)
      assertTrue(context, pane.motion.zoom.isFinite() && pane.motion.zoom > 0f)
      assertTrue(context, pane.motion.focusX.isFinite() && pane.motion.focusY.isFinite())
    }
    panes.forEachIndexed { index, pane ->
      panes.drop(index + 1).forEach { other ->
        val overlapWidth = min(pane.bounds.right, other.bounds.right) - max(pane.bounds.left, other.bounds.left)
        val overlapHeight = min(pane.bounds.bottom, other.bounds.bottom) - max(pane.bounds.top, other.bounds.top)
        assertTrue("$context overlap=${pane.bounds},${other.bounds}", overlapWidth <= .001f || overlapHeight <= .001f)
      }
    }
  }

  private fun assertBoundsClose(first: Rect, second: Rect) {
    assertEquals(first.left, second.left, .001f)
    assertEquals(first.top, second.top, .001f)
    assertEquals(first.right, second.right, .001f)
    assertEquals(first.bottom, second.bottom, .001f)
  }
}
