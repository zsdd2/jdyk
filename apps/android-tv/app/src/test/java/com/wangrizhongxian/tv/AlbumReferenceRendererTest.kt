package com.wangrizhongxian.tv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import androidx.compose.ui.geometry.Rect

class AlbumReferenceRendererTest {
  @Test
  fun splitWindowsAlwaysCoverLandscapeAndPortraitPhotosWithoutStretching() {
    val slots = listOf(
      Rect(96f, 174f, 1824f, 786f),
      Rect(96f, 174f, 1824f, 490f),
      Rect(96f, 174f, 496f, 786f),
      Rect(96f, 174f, 97f, 786f),
      Rect(96f, 174f, 1824f, 175f),
    )
    for ((width, height) in listOf(1672 to 941, 1024 to 1536)) {
      for (motion in listOf(AlbumReferenceImageMotion(1f, .5f, .5f), AlbumReferenceImageMotion(1.065f, .66f, .46f))) {
        for (slot in slots) {
          val bounds = albumReferenceImageBounds(width, height, slot, motion, fillWindow = true)
          assertEquals(albumReferenceCoverBounds(width, height, slot, motion), bounds)
          assertTrue(bounds.left <= slot.left + .001f && bounds.top <= slot.top + .001f)
          assertTrue(bounds.right >= slot.right - .001f && bounds.bottom >= slot.bottom - .001f)
          assertEquals(width.toFloat() / height, bounds.width / bounds.height, .001f)
        }
      }
    }
  }

  @Test
  fun movingSplitDividersKeepPhotosContinuousAndCoveringEveryWindow() {
    val motion = AlbumReferenceImageMotion(1.01f, .66f, .50f)
    val dividerPaths = listOf(
      (1..1728).map { width -> Rect(96f, 174f, 96f + width, 786f) },
      (1..612).map { height -> Rect(96f, 174f, 496f, 174f + height) },
    )
    for ((width, height) in listOf(1672 to 941, 1024 to 1536)) {
      for (slots in dividerPaths) {
        val bounds = slots.map { slot ->
          albumReferenceImageBounds(width, height, slot, motion, fillWindow = true).also { image ->
            assertTrue(albumBoundsContain(image, slot))
            assertEquals(width.toFloat() / height, image.width / image.height, .001f)
          }
        }
        bounds.zipWithNext().forEach { (before, after) ->
          assertTrue(kotlin.math.abs(before.left - after.left) < 2f)
          assertTrue(kotlin.math.abs(before.right - after.right) < 2f)
          assertTrue(kotlin.math.abs(before.top - after.top) < 2f)
          assertTrue(kotlin.math.abs(before.bottom - after.bottom) < 2f)
        }
      }
    }
  }

  @Test
  fun portraitSubjectsStayWholeWithoutChangingLandscapeReferenceCropping() {
    val slot = Rect(18f, 18f, 1102f, 628f)
    val motion = AlbumReferenceImageMotion(1.065f, .55f, .46f)
    val portrait = albumReferenceImageBounds(1024, 1536, slot, motion)
    assertTrue(albumBoundsContain(slot, portrait))
    assertEquals(1024f / 1536f, portrait.width / portrait.height, .001f)
    assertEquals(slot.height, portrait.height, .001f)
    assertEquals(albumReferenceCoverBounds(1672, 941, slot, motion), albumReferenceImageBounds(1672, 941, slot, motion))
  }

  @Test
  fun userSelectedLongerIntervalIsPreservedWithoutShorteningAnyReadingPage() {
    val pages = listOf(AlbumTextPage("正文", "正文", 2))
    val sequence = albumReferenceReadingSequence(AlbumCopy(), pages, emptyList(), 6000, 60_000)
    assertEquals(60_000L, sequence.totalMillis)
    assertEquals(8000L, sequence.segments.last().durationMillis)
    assertEquals(51_650L, sequence.segments.first().durationMillis)
  }

  @Test
  fun savedTwoLineCopyUsesTheActualSecondLineAsItsTitle() {
    val original = AlbumCopy(unstructuredText = "茶还温着，笑声正好\n相聚，是最好的时光")
    val preview = albumReferencePreviewCopy(original)
    assertEquals("相聚，是最好的时光", preview.title)
    assertEquals("茶还温着，笑声正好", preview.scene)
    assertEquals("茶还温着，笑声正好\n相聚，是最好的时光", original.readingText)
    assertEquals(preview, albumReferencePreviewCopy(AlbumCopy(unstructuredText = "茶还温着，笑声正好\r\n相聚，是最好的时光")))
  }

  @Test
  fun ambiguousAndLongSavedCopyRemainsUnstructuredForCompleteReading() {
    for (value in listOf("单行原文", "第一行\n第二行\n第三行", "说明\n", "字".repeat(49) + "\n标题", "说明\n" + "字".repeat(21))) {
      val original = AlbumCopy(unstructuredText = value)
      assertEquals(original, albumReferencePreviewCopy(original))
    }
    val structured = AlbumCopy("原有标题", "原有说明", "原有结语")
    assertEquals(structured, albumReferencePreviewCopy(structured))
  }

  @Test
  fun shortReferenceSceneLastsAtLeastOneCompleteMotionLoop() {
    val sequence = albumReferenceReadingSequence(AlbumCopy("标题", "说明"), emptyList(), emptyList(), 6000)
    assertEquals(18_000L, sequence.totalMillis)
    assertEquals(18_000L, sequence.segments.single().durationMillis)
  }

  @Test
  fun galleryShowsItsEntireReferenceLoopBeforeCompleteReadingPages() {
    val body = listOf(AlbumTextPage("原正文", "原正文", 3))
    val metadata = listOf(AlbumTextPage("完整拍摄地点", "完整拍摄地点", 6))
    val sequence = albumReferenceReadingSequence(AlbumCopy(), body, metadata, 18_000)
    assertEquals(listOf(AlbumReadingKind.First, AlbumReadingKind.Reading, AlbumReadingKind.Metadata), sequence.segments.map { it.kind })
    assertEquals(18_000L, sequence.segments[0].durationMillis)
    assertEquals(34_700L, sequence.totalMillis)
    assertEquals(0, sequence.segmentIndexAt(17_999))
    assertEquals(1, sequence.segmentIndexAt(18_350))
    assertEquals(2, sequence.segmentIndexAt(26_700))
    assertEquals(listOf("", "原正文", "完整拍摄地点"), sequence.segments.map { it.text })
  }

  @Test
  fun allBodyAndMetadataPagesKeepTheirOwnReadingTimeAndIndex() {
    val body = listOf(AlbumTextPage("一", "一", 1), AlbumTextPage("长文", "长文", 80))
    val metadata = listOf(AlbumTextPage("地点一", "地点一", 3), AlbumTextPage("地点二", "地点二", 3))
    val sequence = albumReferenceReadingSequence(AlbumCopy("短标题", "说明"), body, metadata, 6000)
    assertEquals(listOf(6000L, 8000L, 20_000L, 8000L, 8000L), sequence.segments.map { it.durationMillis })
    assertEquals(listOf(0, 0, 1, 0, 1), sequence.segments.map { it.pageIndex })
    assertEquals(51_400L, sequence.totalMillis)
  }

  @Test
  fun shortClosingIsPreservedWithoutTruncatingTheFirstDescription() {
    val sequence = albumReferenceReadingSequence(AlbumCopy("标题", "第一段说明", "完整结语"), emptyList(), emptyList(), 6000)
    assertEquals(listOf("第一段说明", "完整结语"), sequence.segments.map { it.text })
    assertEquals(18_000L, sequence.totalMillis)
    assertEquals(AlbumReadingKind.Closing, sequence.segments.last().kind)
  }

  @Test
  fun readingAreasStayBelowTheGalleryPrintsAndSplitPhotos() {
    val gallery = albumReferenceReadingBounds(AlbumPlaybackMode.Gallery)
    val split = albumReferenceReadingBounds(AlbumPlaybackMode.Split)
    assertTrue(gallery.top > 509f + 3f + 708f / 2f)
    assertTrue(split.top > 174f + 612f)
    for (mode in AlbumPlaybackMode.entries) {
      val bounds = albumReferenceReadingBounds(mode)
      assertTrue(bounds.height >= albumReadingSpec.lineHeight * 2)
      assertTrue(bounds.bottom <= 1015f)
      assertTrue(bounds.left >= 96f && bounds.right <= 1824f)
    }
  }

  @Test
  fun controlsScaleTheWholeReferenceStageWithoutStretchingIt() {
    for (bottom in listOf(120f, 540f, 720f, 1080f)) {
      val stage = albumReferencePhotoStage(bottom)
      assertEquals(bottom, stage.bottom, .001f)
      assertEquals(1920f / 1080f, stage.width / stage.height, .001f)
      assertEquals(960f, stage.center.x, .001f)
      assertEquals(0f, stage.top, .001f)
    }
  }

  @Test
  fun galleryUsesTheReferencesFlatAffineProjectionForItsEntirePrint() {
    val card = albumReferenceGalleryCards(5250).first()
    val matrix = albumReferenceGalleryMatrix(card)
    assertEquals(.58931746f, matrix[0], .000001f)
    assertEquals(.03305465f, matrix[3], .000001f)
    assertEquals(.86848635f, matrix[4], .000001f)
    assertEquals(card.x, matrix[2], 0f)
    assertEquals(card.y, matrix[5], 0f)
    assertEquals(0f, matrix[1], 0f)
    assertEquals(0f, matrix[6], 0f)
    assertEquals(0f, matrix[7], 0f)
    assertEquals(1f, matrix[8], 0f)
    assertFalse(matrix[0] == matrix[4])
  }
}
