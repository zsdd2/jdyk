package com.wangrizhongxian.tv

import androidx.compose.ui.geometry.Rect
import org.junit.Assert.*
import org.junit.Test

class MemoryExhibitionPlayerTest {
  @Test
  fun controlsLeaveTheWholeForegroundPhotoAboveTheirMeasuredTop() {
    for (bottom in listOf(540f, 720f, 850f)) {
      val available = albumPhotoBoundsAboveControls(albumInformationPhotoBounds, bottom)
      for (mode in AlbumPlaybackMode.entries) {
        albumPhotoSlots(mode, 3, available, .5f).forEach { slot ->
          assertTrue(slot.bottom <= bottom)
          assertTrue(albumBoundsContain(slot, albumContainedImageBounds(1024, 1536, slot)))
        }
      }
    }
    assertEquals(albumInformationPhotoBounds, albumPhotoBoundsAboveControls(albumInformationPhotoBounds, 1080f))
  }

  @Test
  fun textOpacityDoesNotJumpWhenEntryHandsOverToBreathing() {
    for (theme in albumThemes) for (description in listOf(false, true)) {
      val before = albumEntryFrame(theme, 899, description, false)
      val after = albumEntryFrame(theme, 900, description, false)
      assertEquals("theme=${theme.id} description=$description", before.alpha, after.alpha, .001f)
    }
  }

  @Test
  fun incomingGalleryPhotoMovesFromItsPreviousSideSlotToTheLargerMainSlot() {
    val slots = albumPhotoSlots(AlbumPlaybackMode.Gallery, 3, Rect(96f, 126f, 996f, 972f), 0f)
    assertEquals(slots[1], albumInterpolateRect(slots[1], slots[0], 0f))
    assertEquals(slots[0], albumInterpolateRect(slots[1], slots[0], 1f))
    val middle = albumInterpolateRect(slots[1], slots[0], .5f)
    assertTrue(middle.width > slots[1].width && middle.width < slots[0].width)
    assertTrue(middle.left > slots[1].left && middle.left < slots[0].left)
  }

  @Test
  fun everyCardStaysInsideItsPhotoWindowThroughoutTheSplitTransition() {
    val bounds = Rect(96f, 126f, 996f, 972f)
    for (mode in AlbumPlaybackMode.entries) for (count in 1..3) for (step in 0..100) {
      val slots = albumPhotoSlots(mode, count, bounds, step / 100f)
      slots.forEach { slot ->
        assertTrue(slot.width > 0 && slot.height > 0)
        assertTrue(slot.left >= bounds.left && slot.top >= bounds.top)
        assertTrue(slot.right <= bounds.right && slot.bottom <= bounds.bottom)
      }
      slots.forEachIndexed { index, a -> slots.drop(index + 1).forEach { b -> assertFalse(a.overlaps(b)) } }
    }
  }

  @Test
  fun splitChangesOnlyTheDividerAndRetainsMainPhotoFirst() {
    val bounds = Rect(0f, 0f, 1000f, 800f)
    val start = albumPhotoSlots(AlbumPlaybackMode.Split, 3, bounds, 0f)
    val end = albumPhotoSlots(AlbumPlaybackMode.Split, 3, bounds, 1f)
    assertEquals(592f, start[0].right, .01f)
    assertEquals(492f, end[0].right, .01f)
    assertEquals(0f, end[0].left, .01f)
    assertEquals(800f, end[0].height, .01f)
    assertEquals(16f, end[1].left - end[0].right, .01f)
    assertEquals(16f, end[2].top - end[1].bottom, .01f)
  }

  @Test
  fun galleryKeepsTheMainCardLargerAndSinglePhotoUsesWholeWindow() {
    val bounds = Rect(0f, 0f, 1000f, 800f)
    val slots = albumPhotoSlots(AlbumPlaybackMode.Gallery, 3, bounds, 0f)
    assertTrue(slots[0].width > slots[1].width)
    assertTrue(slots[0].height > slots[1].height)
    assertEquals(bounds, albumPhotoSlots(AlbumPlaybackMode.Gallery, 1, bounds, 0f).single())
  }

  @Test
  fun unknownCompositionNeverZoomsBeyondTheCompletePhoto() {
    for (time in 0L..28_000L step 50L) assertTrue(albumPhotoScale(time, false) in .97f..1f)
    assertEquals(.97f, albumPhotoScale(0, false), .0001f)
    assertEquals(1f, albumPhotoScale(7_000, false), .0001f)
    assertEquals(.97f, albumPhotoScale(14_000, false), .0001f)
  }

  @Test
  fun secondaryReplacementHasAnEmptyGapAndDoesNotDiscardTheLastPage() {
    val sequence = albumReadingSequence(AlbumCopy("山间有风", "远山映水", "此刻心安"))
    val firstEnd = sequence.segments[0].durationMillis
    assertEquals(AlbumSequenceFrame(0, 1f), albumSequenceFrame(sequence, firstEnd - 1, false))
    assertEquals(0f, albumSequenceFrame(sequence, firstEnd + 160, false).alpha, .0001f)
    assertEquals(0f, albumSequenceFrame(sequence, firstEnd + 190, false).alpha, .0001f)
    assertEquals(AlbumSequenceFrame(1, 1f), albumSequenceFrame(sequence, firstEnd + 350, false))
    assertEquals(1, albumSequenceFrame(sequence, sequence.totalMillis, false).index)
  }

  @Test
  fun reducedMotionUsesImmediateStaticFramesWithoutChangingReadingTime() {
    val sequence = albumReadingSequence(AlbumCopy("山间有风", "远山映水", "此刻心安"))
    for (theme in albumThemes) for (time in listOf(0L, 400L, 899L, 900L, 7_000L)) {
      assertEquals(AlbumBreathingFrame(1f, 0f, 1f), albumEntryFrame(theme, time, false, true))
      assertEquals(1f, albumPhotoScale(time, true), 0f)
    }
    assertEquals(14_000L, sequence.totalMillis)
    assertEquals(1f, albumSequenceFrame(sequence, sequence.segments[0].durationMillis + 175, true).alpha, 0f)
  }

  @Test
  fun entryEndsBeforeReadingAndBreathingHasNoOversizedOrRandomJumps() {
    for (theme in albumThemes) {
      assertEquals(0f, albumEntryFrame(theme, 0, false, false).alpha, 0f)
      for (time in 0L..15_000L step 10L) {
        val frame = albumEntryFrame(theme, time, false, false)
        assertTrue(frame.scale in .984f..1.013f)
        assertTrue(frame.translationY in -2.01f..8.01f)
        assertTrue(frame.alpha in 0f..1f)
      }
      assertEquals(1f, albumEntryFrame(theme, 900, false, false).scale, .0001f)
    }
  }

  @Test
  fun allReadingPagesReceiveTheirOwnMinimumTime() {
    val pages = (1..4).map { AlbumTextPage("正文$it", "正文$it", 60) }
    val sequence = albumReadingSequence(AlbumCopy(unstructuredText = "全文"), pages)
    assertEquals(62_000L, sequence.totalMillis)
    var time = 0L
    sequence.segments.forEachIndexed { index, segment ->
      assertTrue(segment.durationMillis >= 15_000)
      assertEquals(index, albumSequenceFrame(sequence, time, false).index)
      time += segment.durationMillis + 350
    }
    assertEquals(3, albumSequenceFrame(sequence, sequence.totalMillis - 1, false).index)
  }
}
