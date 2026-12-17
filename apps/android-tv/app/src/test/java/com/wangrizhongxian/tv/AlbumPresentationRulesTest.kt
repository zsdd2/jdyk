package com.wangrizhongxian.tv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AlbumPresentationRulesTest {
  @Test
  fun referenceModesNeedThreeReadyPhotosAndPortraitKeepsItsLayoutTheme() {
    for (mode in AlbumPlaybackMode.entries) for (count in 0..2) {
      assertEquals(if (mode.isStatic) mode else AlbumPlaybackMode.SlowPan, albumPlaybackMode(mode, 2, count))
    }
    for (theme in albumThemes) {
      val unified = albumReferencePortraitTheme(theme)
      assertEquals(theme.id, unified.id)
      assertEquals(theme.titleSize, unified.titleSize)
      assertEquals(AlbumFont.Serif, unified.titleFont)
      assertEquals(400, unified.titleWeight)
      assertEquals(6000L, unified.breathing.cycleMillis)
      assertEquals(1.008f, unified.breathing.maxScale)
    }
  }

  @Test
  fun automaticThemeCandidatesAreStableAndVisitEachThemeOnce() {
    val expectedIds = (1..9).toSet()
    listOf("", "家庭相册", "photo-1", "family-album").forEach { photoId ->
      val candidates = albumThemeCandidates(photoId, 0)
      assertEquals(candidates, albumThemeCandidates(photoId, 0))
      assertEquals(9, candidates.size)
      assertEquals(expectedIds, candidates.map { it.id }.toSet())
    }
    assertEquals(listOf(7, 8, 9, 1, 2, 3, 4, 5, 6), albumThemeCandidates("photo-1", 0).map { it.id })
  }

  @Test
  fun explicitlyRequestedThemeRemainsTheOnlyCandidate() {
    albumThemes.forEach { theme ->
      assertEquals(listOf(theme), albumThemeCandidates("photo-1", theme.id))
      assertEquals(listOf(theme), albumThemeCandidates("different-photo", theme.id))
    }
  }

  @Test
  fun unknownThemeIdsUseTheSameAutomaticCandidateOrder() {
    val automatic = albumThemeCandidates("family-album", 0)
    listOf(-1, 10, Int.MIN_VALUE, Int.MAX_VALUE).forEach { id ->
      assertEquals(automatic, albumThemeCandidates("family-album", id))
    }
  }

  @Test
  fun negativeAndMinimumIntegerHashesProduceValidCyclicCandidates() {
    assertTrue("photo-negative".hashCode() < 0)
    assertEquals(listOf(2, 3, 4, 5, 6, 7, 8, 9, 1), albumThemeCandidates("photo-negative", 0).map { it.id })
    assertEquals(Int.MIN_VALUE, "polygenelubricants".hashCode())
    assertEquals(listOf(8, 9, 1, 2, 3, 4, 5, 6, 7), albumThemeCandidates("polygenelubricants", 0).map { it.id })
  }

  @Test
  fun titleBoundaryMatrixUsesFixedSizesThenInformationThenPages() {
    val boundaries = listOf(0, 1, 3, 4, 6, 7, 8, 12, 13, 14, 15, 16, 17, 24, 25, 48, 49)
    boundaries.forEach { count ->
      val plan = albumTextPlan(AlbumCopy(title = "字".repeat(count)), 1)
      assertEquals("title $count", when {
        count >= 25 -> AlbumTextLayout.Reading
        count >= 17 -> AlbumTextLayout.Information
        else -> AlbumTextLayout.Themed
      }, plan.kind)
      assertEquals("title size $count", when {
        count >= 25 -> 36f
        count >= 17 -> 56f
        count >= 13 -> 64f
        else -> 68f
      }, plan.title.fontSize)
      if (count == 0) assertEquals(0, plan.title.maxLines)
    }
  }

  @Test
  fun descriptionAndClosingEachHaveTheSameIndependentBoundaries() {
    listOf(0, 1, 6, 7, 8, 16, 17, 18, 19, 24, 36, 37, 48, 49).forEach { count ->
      listOf(AlbumCopy(scene = "字".repeat(count)), AlbumCopy(closing = "字".repeat(count))).forEach { copy ->
        assertEquals("description $count", if (count >= 37) AlbumTextLayout.Reading else AlbumTextLayout.Themed, albumTextPlan(copy, 1).kind)
      }
    }
    assertEquals(AlbumTextLayout.Themed, albumTextPlan(AlbumCopy(scene = "字".repeat(36), closing = "字".repeat(36)), 1).kind)
  }

  @Test
  fun themeExceptionsTakePriorityOverGenericLineRules() {
    assertEquals(2, albumTextPlan(AlbumCopy(title = "春日有风"), 2).title.maxLines)
    assertEquals(1, albumTextPlan(AlbumCopy(title = "字".repeat(14)), 5).title.maxLines)
    assertEquals(2, albumTextPlan(AlbumCopy(title = "字".repeat(15)), 5).title.maxLines)
    assertEquals(AlbumTextLayout.Information, albumTextPlan(AlbumCopy(scene = "字".repeat(19)), 5).kind)
    assertEquals(AlbumTextLayout.Information, albumTextPlan(AlbumCopy(title = "字".repeat(13)), 4).kind)
    assertEquals(1, albumTextPlan(AlbumCopy(title = "字".repeat(7)), 6).title.maxLines)
    assertEquals(AlbumTextLayout.Themed, albumTextPlan(AlbumCopy(title = "字".repeat(7), scene = "字".repeat(36)), 7).kind)
    assertEquals(AlbumTextLayout.Information, albumTextPlan(AlbumCopy(title = "字".repeat(8)), 7).kind)
    assertEquals(1, albumTextPlan(AlbumCopy(title = "字".repeat(12)), 8).title.maxLines)
    assertEquals(AlbumTextLayout.Information, albumTextPlan(AlbumCopy(title = "字".repeat(13)), 8).kind)
  }

  @Test
  fun verticalThemeRequiresThreeShortChineseSegmentsAndEnoughHeight() {
    val copy = AlbumCopy("山间清风", "并肩远行", "此刻心安")
    val plan = albumTextPlan(copy, 3)
    assertTrue(plan.vertical)
    assertEquals(92f, plan.title.lineHeight)
    assertEquals(6, plan.title.maxLines)
    assertEquals(1, plan.title.maxGraphemesPerLine)
    listOf(copy.copy(title = "山间，风"), copy.copy(scene = "A家人在"), copy.copy(closing = "此刻"), copy.copy(title = "字".repeat(7))).forEach {
      assertEquals(AlbumTextLayout.Information, albumTextPlan(it, 3).kind)
    }
  }

  @Test
  fun savedCopyWinsAndEnglishAndOriginalParagraphsSurvive() {
    val first = AlbumCopy("第一组", "第一段", "结尾")
    val selected = AlbumCopy("Home 🏠", "Morning light", "此刻心安")
    assertEquals(selected, albumCopy("Morning light\nHome 🏠\n此刻心安", listOf(first, selected)))
    assertEquals(selected, albumCopy("Morning light\nHome 🏠\n此刻心安", listOf(first)))
    val original = "原始英文 English\n\n家人 👨‍👩‍👧‍👦\n第四行\n"
    assertEquals(original, albumCopy(original, listOf(first)).readingText)
    assertEquals(AlbumTextLayout.Reading, albumTextPlan(albumCopy(original, listOf(first)), 1).kind)
    assertEquals(AlbumTextLayout.Reading, albumTextPlan(AlbumCopy(title = "一\n二\n三"), 1).kind)
    assertEquals(first, albumCopy("", listOf(first)))
  }

  @Test
  fun automaticMotionRepeatsWithoutChangingAfterFallback() {
    val expected = listOf(AlbumPlaybackMode.SlowPan, AlbumPlaybackMode.SlowPan, AlbumPlaybackMode.Gallery, AlbumPlaybackMode.SlowPan, AlbumPlaybackMode.Split)
    assertEquals(expected + expected, (0L..9L).map { albumPlaybackMode(AlbumPlaybackMode.Auto, it, 3) })
    assertEquals(AlbumPlaybackMode.SlowPan, albumPlaybackMode(AlbumPlaybackMode.Auto, 2, 1))
    assertEquals(AlbumPlaybackMode.Split, albumPlaybackMode(AlbumPlaybackMode.Auto, 4, 3))
    assertEquals(AlbumPlaybackMode.SlowPan, albumPlaybackMode(AlbumPlaybackMode.Split, 4, 3, false))
  }

  @Test
  fun graphemesKeepCombiningCharactersFlagsEmojiAndSurrogatesWhole() {
    val clusters = listOf("春", "e\u0301", "👍🏽", "🇨🇳", "👨‍👩‍👧‍👦", "1️⃣", "𠮷", "\r\n", "क्‍ष")
    assertEquals(clusters, albumGraphemes(clusters.joinToString("")))
    assertEquals(2, albumGraphemeCount("春日"))
    assertEquals(3, albumGraphemeCount("春日，"))
    assertEquals(4, albumGraphemeCount("2026"))
    assertEquals(2, albumGraphemeCount("A家"))
    assertEquals(listOf("🇨🇳", "🇫🇷", "🇺"), albumGraphemes("🇨🇳🇫🇷🇺"))
  }

  @Test
  fun lineCandidatesRespectManualLinesPunctuationAndKeepEveryCharacter() {
    val text = "家人，今天（一起）出发"
    val candidates = albumLineCandidates(text, 2, 8)
    assertTrue(candidates.isNotEmpty())
    candidates.forEach { lines ->
      assertEquals(text, lines.joinToString(""))
      assertFalse(lines.last().startsWith("，") || lines.last().startsWith("）"))
      assertFalse(lines.first().endsWith("（"))
      assertTrue(lines.all { albumGraphemeCount(it) <= 8 })
    }
    assertEquals(listOf("Hello", "家人"), albumLineCandidates("Hello\n家人", 2, 8).first())
    assertTrue(albumLineCandidates("一\n二\n三", 2, 8).isEmpty())
    assertEquals("Hello world", albumLineCandidates("Hello world", 2, 8).first().joinToString(""))
  }

  @Test
  fun paginationUsesMeasurementPreservesFullSourceAndDoesNotSplitEmoji() {
    val source = "Morning WWWW iiii\r\n\r\n" + "家人👨‍👩‍👧‍👦👍🏽e\u0301，远行。".repeat(32) + "\n最后一行。\n"
    val pages = albumPaginate(source, 140f, 168f, ::fixtureMeasure)
    assertTrue(pages.size > 1)
    assertEquals(source, pages.joinToString("") { it.sourceText })
    pages.forEach { page ->
      val measured = fixtureMeasure(page.displayText, albumReadingSpec)
      assertTrue(measured.width <= 140f)
      assertTrue(measured.height <= 168f)
      assertTrue(page.displayText.lines().all { albumGraphemeCount(it) <= 18 })
    }
    assertEquals(albumGraphemes(source), pages.flatMap { albumGraphemes(it.sourceText) })
  }

  @Test
  fun sameCharacterCountWithDifferentWidthsProducesDifferentPagination() {
    val wide = albumPaginate("W".repeat(36), 72f, 56f, ::fixtureMeasure)
    val narrow = albumPaginate("i".repeat(36), 72f, 56f, ::fixtureMeasure)
    assertTrue(wide.size > narrow.size)
    assertEquals("W".repeat(36), wide.joinToString("") { it.sourceText })
  }

  @Test
  fun punctuationRunsFallBackToMeasuredGraphemeBoundariesWithoutLosingText() {
    val sources = listOf(
      "!".repeat(37),
      "。".repeat(41),
      "（".repeat(33),
      "(".repeat(35),
      "👨‍👩‍👧‍👦" + "!".repeat(35) + "👍🏽" + "。".repeat(31) + "e\u0301",
    )
    sources.forEach { source ->
      listOf(12f, 60f, 216f).forEach { width ->
        val pages = albumPaginate(source, width, 112f, ::fixtureMeasure)
        assertEquals(source, pages.joinToString("") { it.sourceText })
        assertEquals(source, pages.joinToString("") { it.displayText.lines().joinToString("") })
        assertEquals(albumGraphemes(source), pages.flatMap { albumGraphemes(it.sourceText) })
        pages.forEach { page ->
          val measured = fixtureMeasure(page.displayText, albumReadingSpec)
          assertTrue(measured.width <= width)
          assertTrue(measured.height <= 112f)
          assertTrue(page.displayText.lines().all { albumGraphemeCount(it) <= 18 })
        }
      }
    }
  }

  @Test(expected = IllegalArgumentException::class)
  fun impossibleMeasurementNeverShrinksOrPretendsTheGlyphFits() {
    albumPaginate("👨‍👩‍👧‍👦", 10f, 56f) { _, _ -> AlbumTextMeasurement(100f, 56f, 1) }
  }

  @Test
  fun readingBudgetIncludesBothDescriptionsAndMetadataTransitions() {
    val copy = AlbumCopy(title = "字".repeat(7), scene = "字".repeat(13), closing = "字".repeat(7))
    val ordinary = albumReadingSequence(copy)
    assertEquals(14_000L, ordinary.totalMillis)
    assertEquals(listOf(9650L, 4000L), ordinary.segments.map { it.durationMillis })
    assertEquals(0, ordinary.segmentIndexAt(9999))
    assertEquals(1, ordinary.segmentIndexAt(10000))
    val meta = AlbumTextPage("位置", "位置", 2)
    val extended = albumReadingSequence(copy, metadataPages = listOf(meta))
    assertEquals(19_000L, extended.totalMillis)
    assertEquals(listOf(AlbumReadingKind.First, AlbumReadingKind.Closing, AlbumReadingKind.Metadata), extended.segments.map { it.kind })
    assertEquals(extended.totalMillis, extended.segments.sumOf { it.durationMillis } + 700L)
    assertEquals(18_000L, albumReadingSequence(AlbumCopy("字".repeat(16), "字".repeat(36), "字".repeat(8))).totalMillis)
    assertEquals(30_000L, albumReadingSequence(copy, userIntervalMillis = 30_000).totalMillis)
    val metadataOnly = albumReadingSequence(AlbumCopy(), metadataPages = listOf(meta, meta))
    assertEquals(17_000L, metadataOnly.totalMillis)
    assertTrue(metadataOnly.segments.all { it.kind == AlbumReadingKind.Metadata })
  }

  @Test
  fun closingOnlyStartsImmediatelyAndEveryReadingPageReceivesItsTime() {
    val closing = albumReadingSequence(AlbumCopy(closing = "最后一句"))
    assertEquals(1, closing.segments.size)
    assertEquals("最后一句", closing.segments.first().text)
    val pages = (0..3).map { AlbumTextPage("全文", "全文", 32) }
    val reading = albumReadingSequence(AlbumCopy(unstructuredText = "全文"), pages)
    assertEquals(34_000L, reading.totalMillis)
    assertEquals(4, reading.segments.size)
    assertTrue(reading.segments.all { it.durationMillis >= 8000 })
    assertEquals(3, reading.segmentIndexAt(33_999))
  }

  @Test
  fun breathingUsesAFullRoundTripAndRespectsStaticAndGroupedStyles() {
    albumThemes.forEach { theme ->
      val initial = albumBreathingFrame(theme, 0)
      val peak = albumBreathingFrame(theme, theme.breathing.cycleMillis / 2)
      val final = albumBreathingFrame(theme, theme.breathing.cycleMillis)
      assertEquals(initial, final)
      assertEquals(theme.breathing.maxScale, peak.scale, .00001f)
      assertEquals(-theme.breathing.floatPixels, peak.translationY, .00001f)
      assertEquals(AlbumBreathingFrame(1f, 0f, 1f), albumBreathingFrame(theme, 2000, reducedMotion = true))
    }
    listOf(3, 5, 8).forEach { id -> assertEquals(1f, albumThemes[id - 1].breathing.maxScale) }
    val morning = albumThemes[5]
    assertEquals(1f, albumBreathingFrame(morning, 2750, description = true).scale)
    assertEquals(-1f, albumBreathingFrame(morning, 2750, description = true).translationY)
    assertEquals(albumBreathingFrame(albumThemes[7], 2000), albumBreathingFrame(albumThemes[7], 2000, description = true))
  }

  // Deliberately unequal fixture glyph widths test control flow; this is not real-font fit evidence.
  private fun fixtureMeasure(text: String, spec: AlbumTextSpec): AlbumTextMeasurement {
    val lines = text.lines()
    val widths = lines.map { line -> albumGraphemes(line).fold(0) { width, cluster -> width + when (cluster) { "W" -> 24; "i" -> 4; else -> 12 } } }
    return AlbumTextMeasurement((widths.maxOrNull() ?: 0).toFloat(), lines.size * spec.lineHeight, lines.size)
  }

  @Test
  fun unicode17GraphemeBreakConformanceSamples() {
    unicodeGraphemeCases.split(';').forEach { sample ->
      val expected = sample.split('÷').filter { it.isNotEmpty() }.map { cluster ->
        cluster.split('×').joinToString("") { String(Character.toChars(it.toInt(16))) }
      }
      assertEquals(sample, expected, albumGraphemes(expected.joinToString("")))
    }
  }
}

// Unicode 17.0.0 auxiliary/GraphemeBreakTest.txt, all 766 official boundary samples.
// Unicode data license and copyright notice are included in AlbumPresentationRules.kt.
private const val unicodeGraphemeCases =
  "÷000D÷000D÷;÷000D÷0308÷000D÷;÷000D×000A÷;÷000D÷0308÷000A÷;÷000D÷0000÷;÷000D÷0308÷0000÷;÷000D÷094D÷;÷000D÷0308×094D÷;" +
  "÷000D÷0300÷;÷000D÷0308×0300÷;÷000D÷200C÷;÷000D÷0308×200C÷;÷000D÷200D÷;÷000D÷0308×200D÷;÷000D÷1F1E6÷;÷000D÷0308÷1F1E6÷;" +
  "÷000D÷06DD÷;÷000D÷0308÷06DD÷;÷000D÷0903÷;÷000D÷0308×0903÷;÷000D÷1100÷;÷000D÷0308÷1100÷;÷000D÷1160÷;÷000D÷0308÷1160÷;" +
  "÷000D÷11A8÷;÷000D÷0308÷11A8÷;÷000D÷AC00÷;÷000D÷0308÷AC00÷;÷000D÷AC01÷;÷000D÷0308÷AC01÷;÷000D÷0915÷;÷000D÷0308÷0915÷;" +
  "÷000D÷00A9÷;÷000D÷0308÷00A9÷;÷000D÷0020÷;÷000D÷0308÷0020÷;÷000D÷0378÷;÷000D÷0308÷0378÷;÷000A÷000D÷;÷000A÷0308÷000D÷;" +
  "÷000A÷000A÷;÷000A÷0308÷000A÷;÷000A÷0000÷;÷000A÷0308÷0000÷;÷000A÷094D÷;÷000A÷0308×094D÷;÷000A÷0300÷;÷000A÷0308×0300÷;" +
  "÷000A÷200C÷;÷000A÷0308×200C÷;÷000A÷200D÷;÷000A÷0308×200D÷;÷000A÷1F1E6÷;÷000A÷0308÷1F1E6÷;÷000A÷06DD÷;÷000A÷0308÷06DD÷;" +
  "÷000A÷0903÷;÷000A÷0308×0903÷;÷000A÷1100÷;÷000A÷0308÷1100÷;÷000A÷1160÷;÷000A÷0308÷1160÷;÷000A÷11A8÷;÷000A÷0308÷11A8÷;" +
  "÷000A÷AC00÷;÷000A÷0308÷AC00÷;÷000A÷AC01÷;÷000A÷0308÷AC01÷;÷000A÷0915÷;÷000A÷0308÷0915÷;÷000A÷00A9÷;÷000A÷0308÷00A9÷;" +
  "÷000A÷0020÷;÷000A÷0308÷0020÷;÷000A÷0378÷;÷000A÷0308÷0378÷;÷0000÷000D÷;÷0000÷0308÷000D÷;÷0000÷000A÷;÷0000÷0308÷000A÷;" +
  "÷0000÷0000÷;÷0000÷0308÷0000÷;÷0000÷094D÷;÷0000÷0308×094D÷;÷0000÷0300÷;÷0000÷0308×0300÷;÷0000÷200C÷;÷0000÷0308×200C÷;" +
  "÷0000÷200D÷;÷0000÷0308×200D÷;÷0000÷1F1E6÷;÷0000÷0308÷1F1E6÷;÷0000÷06DD÷;÷0000÷0308÷06DD÷;÷0000÷0903÷;÷0000÷0308×0903÷;" +
  "÷0000÷1100÷;÷0000÷0308÷1100÷;÷0000÷1160÷;÷0000÷0308÷1160÷;÷0000÷11A8÷;÷0000÷0308÷11A8÷;÷0000÷AC00÷;÷0000÷0308÷AC00÷;" +
  "÷0000÷AC01÷;÷0000÷0308÷AC01÷;÷0000÷0915÷;÷0000÷0308÷0915÷;÷0000÷00A9÷;÷0000÷0308÷00A9÷;÷0000÷0020÷;÷0000÷0308÷0020÷;" +
  "÷0000÷0378÷;÷0000÷0308÷0378÷;÷094D÷000D÷;÷094D×0308÷000D÷;÷094D÷000A÷;÷094D×0308÷000A÷;÷094D÷0000÷;÷094D×0308÷0000÷;" +
  "÷094D×094D÷;÷094D×0308×094D÷;÷094D×0300÷;÷094D×0308×0300÷;÷094D×200C÷;÷094D×0308×200C÷;÷094D×200D÷;÷094D×0308×200D÷;" +
  "÷094D÷1F1E6÷;÷094D×0308÷1F1E6÷;÷094D÷06DD÷;÷094D×0308÷06DD÷;÷094D×0903÷;÷094D×0308×0903÷;÷094D÷1100÷;÷094D×0308÷1100÷;" +
  "÷094D÷1160÷;÷094D×0308÷1160÷;÷094D÷11A8÷;÷094D×0308÷11A8÷;÷094D÷AC00÷;÷094D×0308÷AC00÷;÷094D÷AC01÷;÷094D×0308÷AC01÷;" +
  "÷094D÷0915÷;÷094D×0308÷0915÷;÷094D÷00A9÷;÷094D×0308÷00A9÷;÷094D÷0020÷;÷094D×0308÷0020÷;÷094D÷0378÷;÷094D×0308÷0378÷;" +
  "÷0300÷000D÷;÷0300×0308÷000D÷;÷0300÷000A÷;÷0300×0308÷000A÷;÷0300÷0000÷;÷0300×0308÷0000÷;÷0300×094D÷;÷0300×0308×094D÷;" +
  "÷0300×0300÷;÷0300×0308×0300÷;÷0300×200C÷;÷0300×0308×200C÷;÷0300×200D÷;÷0300×0308×200D÷;÷0300÷1F1E6÷;÷0300×0308÷1F1E6÷;" +
  "÷0300÷06DD÷;÷0300×0308÷06DD÷;÷0300×0903÷;÷0300×0308×0903÷;÷0300÷1100÷;÷0300×0308÷1100÷;÷0300÷1160÷;÷0300×0308÷1160÷;" +
  "÷0300÷11A8÷;÷0300×0308÷11A8÷;÷0300÷AC00÷;÷0300×0308÷AC00÷;÷0300÷AC01÷;÷0300×0308÷AC01÷;÷0300÷0915÷;÷0300×0308÷0915÷;" +
  "÷0300÷00A9÷;÷0300×0308÷00A9÷;÷0300÷0020÷;÷0300×0308÷0020÷;÷0300÷0378÷;÷0300×0308÷0378÷;÷200C÷000D÷;÷200C×0308÷000D÷;" +
  "÷200C÷000A÷;÷200C×0308÷000A÷;÷200C÷0000÷;÷200C×0308÷0000÷;÷200C×094D÷;÷200C×0308×094D÷;÷200C×0300÷;÷200C×0308×0300÷;" +
  "÷200C×200C÷;÷200C×0308×200C÷;÷200C×200D÷;÷200C×0308×200D÷;÷200C÷1F1E6÷;÷200C×0308÷1F1E6÷;÷200C÷06DD÷;÷200C×0308÷06DD÷;" +
  "÷200C×0903÷;÷200C×0308×0903÷;÷200C÷1100÷;÷200C×0308÷1100÷;÷200C÷1160÷;÷200C×0308÷1160÷;÷200C÷11A8÷;÷200C×0308÷11A8÷;" +
  "÷200C÷AC00÷;÷200C×0308÷AC00÷;÷200C÷AC01÷;÷200C×0308÷AC01÷;÷200C÷0915÷;÷200C×0308÷0915÷;÷200C÷00A9÷;÷200C×0308÷00A9÷;" +
  "÷200C÷0020÷;÷200C×0308÷0020÷;÷200C÷0378÷;÷200C×0308÷0378÷;÷200D÷000D÷;÷200D×0308÷000D÷;÷200D÷000A÷;÷200D×0308÷000A÷;" +
  "÷200D÷0000÷;÷200D×0308÷0000÷;÷200D×094D÷;÷200D×0308×094D÷;÷200D×0300÷;÷200D×0308×0300÷;÷200D×200C÷;÷200D×0308×200C÷;" +
  "÷200D×200D÷;÷200D×0308×200D÷;÷200D÷1F1E6÷;÷200D×0308÷1F1E6÷;÷200D÷06DD÷;÷200D×0308÷06DD÷;÷200D×0903÷;÷200D×0308×0903÷;" +
  "÷200D÷1100÷;÷200D×0308÷1100÷;÷200D÷1160÷;÷200D×0308÷1160÷;÷200D÷11A8÷;÷200D×0308÷11A8÷;÷200D÷AC00÷;÷200D×0308÷AC00÷;" +
  "÷200D÷AC01÷;÷200D×0308÷AC01÷;÷200D÷0915÷;÷200D×0308÷0915÷;÷200D÷00A9÷;÷200D×0308÷00A9÷;÷200D÷0020÷;÷200D×0308÷0020÷;" +
  "÷200D÷0378÷;÷200D×0308÷0378÷;÷1F1E6÷000D÷;÷1F1E6×0308÷000D÷;÷1F1E6÷000A÷;÷1F1E6×0308÷000A÷;÷1F1E6÷0000÷;÷1F1E6×0308÷0000÷;" +
  "÷1F1E6×094D÷;÷1F1E6×0308×094D÷;÷1F1E6×0300÷;÷1F1E6×0308×0300÷;÷1F1E6×200C÷;÷1F1E6×0308×200C÷;÷1F1E6×200D÷;" +
  "÷1F1E6×0308×200D÷;÷1F1E6×1F1E6÷;÷1F1E6×0308÷1F1E6÷;÷1F1E6÷06DD÷;÷1F1E6×0308÷06DD÷;÷1F1E6×0903÷;÷1F1E6×0308×0903÷;" +
  "÷1F1E6÷1100÷;÷1F1E6×0308÷1100÷;÷1F1E6÷1160÷;÷1F1E6×0308÷1160÷;÷1F1E6÷11A8÷;÷1F1E6×0308÷11A8÷;÷1F1E6÷AC00÷;" +
  "÷1F1E6×0308÷AC00÷;÷1F1E6÷AC01÷;÷1F1E6×0308÷AC01÷;÷1F1E6÷0915÷;÷1F1E6×0308÷0915÷;÷1F1E6÷00A9÷;÷1F1E6×0308÷00A9÷;" +
  "÷1F1E6÷0020÷;÷1F1E6×0308÷0020÷;÷1F1E6÷0378÷;÷1F1E6×0308÷0378÷;÷06DD÷000D÷;÷06DD×0308÷000D÷;÷06DD÷000A÷;÷06DD×0308÷000A÷;" +
  "÷06DD÷0000÷;÷06DD×0308÷0000÷;÷06DD×094D÷;÷06DD×0308×094D÷;÷06DD×0300÷;÷06DD×0308×0300÷;÷06DD×200C÷;÷06DD×0308×200C÷;" +
  "÷06DD×200D÷;÷06DD×0308×200D÷;÷06DD×1F1E6÷;÷06DD×0308÷1F1E6÷;÷06DD×06DD÷;÷06DD×0308÷06DD÷;÷06DD×0903÷;÷06DD×0308×0903÷;" +
  "÷06DD×1100÷;÷06DD×0308÷1100÷;÷06DD×1160÷;÷06DD×0308÷1160÷;÷06DD×11A8÷;÷06DD×0308÷11A8÷;÷06DD×AC00÷;÷06DD×0308÷AC00÷;" +
  "÷06DD×AC01÷;÷06DD×0308÷AC01÷;÷06DD×0915÷;÷06DD×0308÷0915÷;÷06DD×00A9÷;÷06DD×0308÷00A9÷;÷06DD×0020÷;÷06DD×0308÷0020÷;" +
  "÷06DD×0378÷;÷06DD×0308÷0378÷;÷0903÷000D÷;÷0903×0308÷000D÷;÷0903÷000A÷;÷0903×0308÷000A÷;÷0903÷0000÷;÷0903×0308÷0000÷;" +
  "÷0903×094D÷;÷0903×0308×094D÷;÷0903×0300÷;÷0903×0308×0300÷;÷0903×200C÷;÷0903×0308×200C÷;÷0903×200D÷;÷0903×0308×200D÷;" +
  "÷0903÷1F1E6÷;÷0903×0308÷1F1E6÷;÷0903÷06DD÷;÷0903×0308÷06DD÷;÷0903×0903÷;÷0903×0308×0903÷;÷0903÷1100÷;÷0903×0308÷1100÷;" +
  "÷0903÷1160÷;÷0903×0308÷1160÷;÷0903÷11A8÷;÷0903×0308÷11A8÷;÷0903÷AC00÷;÷0903×0308÷AC00÷;÷0903÷AC01÷;÷0903×0308÷AC01÷;" +
  "÷0903÷0915÷;÷0903×0308÷0915÷;÷0903÷00A9÷;÷0903×0308÷00A9÷;÷0903÷0020÷;÷0903×0308÷0020÷;÷0903÷0378÷;÷0903×0308÷0378÷;" +
  "÷1100÷000D÷;÷1100×0308÷000D÷;÷1100÷000A÷;÷1100×0308÷000A÷;÷1100÷0000÷;÷1100×0308÷0000÷;÷1100×094D÷;÷1100×0308×094D÷;" +
  "÷1100×0300÷;÷1100×0308×0300÷;÷1100×200C÷;÷1100×0308×200C÷;÷1100×200D÷;÷1100×0308×200D÷;÷1100÷1F1E6÷;÷1100×0308÷1F1E6÷;" +
  "÷1100÷06DD÷;÷1100×0308÷06DD÷;÷1100×0903÷;÷1100×0308×0903÷;÷1100×1100÷;÷1100×0308÷1100÷;÷1100×1160÷;÷1100×0308÷1160÷;" +
  "÷1100÷11A8÷;÷1100×0308÷11A8÷;÷1100×AC00÷;÷1100×0308÷AC00÷;÷1100×AC01÷;÷1100×0308÷AC01÷;÷1100÷0915÷;÷1100×0308÷0915÷;" +
  "÷1100÷00A9÷;÷1100×0308÷00A9÷;÷1100÷0020÷;÷1100×0308÷0020÷;÷1100÷0378÷;÷1100×0308÷0378÷;÷1160÷000D÷;÷1160×0308÷000D÷;" +
  "÷1160÷000A÷;÷1160×0308÷000A÷;÷1160÷0000÷;÷1160×0308÷0000÷;÷1160×094D÷;÷1160×0308×094D÷;÷1160×0300÷;÷1160×0308×0300÷;" +
  "÷1160×200C÷;÷1160×0308×200C÷;÷1160×200D÷;÷1160×0308×200D÷;÷1160÷1F1E6÷;÷1160×0308÷1F1E6÷;÷1160÷06DD÷;÷1160×0308÷06DD÷;" +
  "÷1160×0903÷;÷1160×0308×0903÷;÷1160÷1100÷;÷1160×0308÷1100÷;÷1160×1160÷;÷1160×0308÷1160÷;÷1160×11A8÷;÷1160×0308÷11A8÷;" +
  "÷1160÷AC00÷;÷1160×0308÷AC00÷;÷1160÷AC01÷;÷1160×0308÷AC01÷;÷1160÷0915÷;÷1160×0308÷0915÷;÷1160÷00A9÷;÷1160×0308÷00A9÷;" +
  "÷1160÷0020÷;÷1160×0308÷0020÷;÷1160÷0378÷;÷1160×0308÷0378÷;÷11A8÷000D÷;÷11A8×0308÷000D÷;÷11A8÷000A÷;÷11A8×0308÷000A÷;" +
  "÷11A8÷0000÷;÷11A8×0308÷0000÷;÷11A8×094D÷;÷11A8×0308×094D÷;÷11A8×0300÷;÷11A8×0308×0300÷;÷11A8×200C÷;÷11A8×0308×200C÷;" +
  "÷11A8×200D÷;÷11A8×0308×200D÷;÷11A8÷1F1E6÷;÷11A8×0308÷1F1E6÷;÷11A8÷06DD÷;÷11A8×0308÷06DD÷;÷11A8×0903÷;÷11A8×0308×0903÷;" +
  "÷11A8÷1100÷;÷11A8×0308÷1100÷;÷11A8÷1160÷;÷11A8×0308÷1160÷;÷11A8×11A8÷;÷11A8×0308÷11A8÷;÷11A8÷AC00÷;÷11A8×0308÷AC00÷;" +
  "÷11A8÷AC01÷;÷11A8×0308÷AC01÷;÷11A8÷0915÷;÷11A8×0308÷0915÷;÷11A8÷00A9÷;÷11A8×0308÷00A9÷;÷11A8÷0020÷;÷11A8×0308÷0020÷;" +
  "÷11A8÷0378÷;÷11A8×0308÷0378÷;÷AC00÷000D÷;÷AC00×0308÷000D÷;÷AC00÷000A÷;÷AC00×0308÷000A÷;÷AC00÷0000÷;÷AC00×0308÷0000÷;" +
  "÷AC00×094D÷;÷AC00×0308×094D÷;÷AC00×0300÷;÷AC00×0308×0300÷;÷AC00×200C÷;÷AC00×0308×200C÷;÷AC00×200D÷;÷AC00×0308×200D÷;" +
  "÷AC00÷1F1E6÷;÷AC00×0308÷1F1E6÷;÷AC00÷06DD÷;÷AC00×0308÷06DD÷;÷AC00×0903÷;÷AC00×0308×0903÷;÷AC00÷1100÷;÷AC00×0308÷1100÷;" +
  "÷AC00×1160÷;÷AC00×0308÷1160÷;÷AC00×11A8÷;÷AC00×0308÷11A8÷;÷AC00÷AC00÷;÷AC00×0308÷AC00÷;÷AC00÷AC01÷;÷AC00×0308÷AC01÷;" +
  "÷AC00÷0915÷;÷AC00×0308÷0915÷;÷AC00÷00A9÷;÷AC00×0308÷00A9÷;÷AC00÷0020÷;÷AC00×0308÷0020÷;÷AC00÷0378÷;÷AC00×0308÷0378÷;" +
  "÷AC01÷000D÷;÷AC01×0308÷000D÷;÷AC01÷000A÷;÷AC01×0308÷000A÷;÷AC01÷0000÷;÷AC01×0308÷0000÷;÷AC01×094D÷;÷AC01×0308×094D÷;" +
  "÷AC01×0300÷;÷AC01×0308×0300÷;÷AC01×200C÷;÷AC01×0308×200C÷;÷AC01×200D÷;÷AC01×0308×200D÷;÷AC01÷1F1E6÷;÷AC01×0308÷1F1E6÷;" +
  "÷AC01÷06DD÷;÷AC01×0308÷06DD÷;÷AC01×0903÷;÷AC01×0308×0903÷;÷AC01÷1100÷;÷AC01×0308÷1100÷;÷AC01÷1160÷;÷AC01×0308÷1160÷;" +
  "÷AC01×11A8÷;÷AC01×0308÷11A8÷;÷AC01÷AC00÷;÷AC01×0308÷AC00÷;÷AC01÷AC01÷;÷AC01×0308÷AC01÷;÷AC01÷0915÷;÷AC01×0308÷0915÷;" +
  "÷AC01÷00A9÷;÷AC01×0308÷00A9÷;÷AC01÷0020÷;÷AC01×0308÷0020÷;÷AC01÷0378÷;÷AC01×0308÷0378÷;÷0915÷000D÷;÷0915×0308÷000D÷;" +
  "÷0915÷000A÷;÷0915×0308÷000A÷;÷0915÷0000÷;÷0915×0308÷0000÷;÷0915×094D÷;÷0915×0308×094D÷;÷0915×0300÷;÷0915×0308×0300÷;" +
  "÷0915×200C÷;÷0915×0308×200C÷;÷0915×200D÷;÷0915×0308×200D÷;÷0915÷1F1E6÷;÷0915×0308÷1F1E6÷;÷0915÷06DD÷;÷0915×0308÷06DD÷;" +
  "÷0915×0903÷;÷0915×0308×0903÷;÷0915÷1100÷;÷0915×0308÷1100÷;÷0915÷1160÷;÷0915×0308÷1160÷;÷0915÷11A8÷;÷0915×0308÷11A8÷;" +
  "÷0915÷AC00÷;÷0915×0308÷AC00÷;÷0915÷AC01÷;÷0915×0308÷AC01÷;÷0915÷0915÷;÷0915×0308÷0915÷;÷0915÷00A9÷;÷0915×0308÷00A9÷;" +
  "÷0915÷0020÷;÷0915×0308÷0020÷;÷0915÷0378÷;÷0915×0308÷0378÷;÷00A9÷000D÷;÷00A9×0308÷000D÷;÷00A9÷000A÷;÷00A9×0308÷000A÷;" +
  "÷00A9÷0000÷;÷00A9×0308÷0000÷;÷00A9×094D÷;÷00A9×0308×094D÷;÷00A9×0300÷;÷00A9×0308×0300÷;÷00A9×200C÷;÷00A9×0308×200C÷;" +
  "÷00A9×200D÷;÷00A9×0308×200D÷;÷00A9÷1F1E6÷;÷00A9×0308÷1F1E6÷;÷00A9÷06DD÷;÷00A9×0308÷06DD÷;÷00A9×0903÷;÷00A9×0308×0903÷;" +
  "÷00A9÷1100÷;÷00A9×0308÷1100÷;÷00A9÷1160÷;÷00A9×0308÷1160÷;÷00A9÷11A8÷;÷00A9×0308÷11A8÷;÷00A9÷AC00÷;÷00A9×0308÷AC00÷;" +
  "÷00A9÷AC01÷;÷00A9×0308÷AC01÷;÷00A9÷0915÷;÷00A9×0308÷0915÷;÷00A9÷00A9÷;÷00A9×0308÷00A9÷;÷00A9÷0020÷;÷00A9×0308÷0020÷;" +
  "÷00A9÷0378÷;÷00A9×0308÷0378÷;÷0020÷000D÷;÷0020×0308÷000D÷;÷0020÷000A÷;÷0020×0308÷000A÷;÷0020÷0000÷;÷0020×0308÷0000÷;" +
  "÷0020×094D÷;÷0020×0308×094D÷;÷0020×0300÷;÷0020×0308×0300÷;÷0020×200C÷;÷0020×0308×200C÷;÷0020×200D÷;÷0020×0308×200D÷;" +
  "÷0020÷1F1E6÷;÷0020×0308÷1F1E6÷;÷0020÷06DD÷;÷0020×0308÷06DD÷;÷0020×0903÷;÷0020×0308×0903÷;÷0020÷1100÷;÷0020×0308÷1100÷;" +
  "÷0020÷1160÷;÷0020×0308÷1160÷;÷0020÷11A8÷;÷0020×0308÷11A8÷;÷0020÷AC00÷;÷0020×0308÷AC00÷;÷0020÷AC01÷;÷0020×0308÷AC01÷;" +
  "÷0020÷0915÷;÷0020×0308÷0915÷;÷0020÷00A9÷;÷0020×0308÷00A9÷;÷0020÷0020÷;÷0020×0308÷0020÷;÷0020÷0378÷;÷0020×0308÷0378÷;" +
  "÷0378÷000D÷;÷0378×0308÷000D÷;÷0378÷000A÷;÷0378×0308÷000A÷;÷0378÷0000÷;÷0378×0308÷0000÷;÷0378×094D÷;÷0378×0308×094D÷;" +
  "÷0378×0300÷;÷0378×0308×0300÷;÷0378×200C÷;÷0378×0308×200C÷;÷0378×200D÷;÷0378×0308×200D÷;÷0378÷1F1E6÷;÷0378×0308÷1F1E6÷;" +
  "÷0378÷06DD÷;÷0378×0308÷06DD÷;÷0378×0903÷;÷0378×0308×0903÷;÷0378÷1100÷;÷0378×0308÷1100÷;÷0378÷1160÷;÷0378×0308÷1160÷;" +
  "÷0378÷11A8÷;÷0378×0308÷11A8÷;÷0378÷AC00÷;÷0378×0308÷AC00÷;÷0378÷AC01÷;÷0378×0308÷AC01÷;÷0378÷0915÷;÷0378×0308÷0915÷;" +
  "÷0378÷00A9÷;÷0378×0308÷00A9÷;÷0378÷0020÷;÷0378×0308÷0020÷;÷0378÷0378÷;÷0378×0308÷0378÷;÷000D×000A÷0061÷000A÷0308÷;" +
  "÷0061×0308÷;÷0020×200D÷0646÷;÷0646×200D÷0020÷;÷1100×1100÷;÷AC00×11A8÷1100÷;÷AC01×11A8÷1100÷;÷1F1E6×1F1E7÷1F1E8÷0062÷;" +
  "÷0061÷1F1E6×1F1E7÷1F1E8÷0062÷;÷0061÷1F1E6×1F1E7×200D÷1F1E8÷0062÷;÷0061÷1F1E6×200D÷1F1E7×1F1E8÷0062÷;" +
  "÷0061÷1F1E6×1F1E7÷1F1E8×1F1E9÷0062÷;÷0061×200D÷;÷0061×0308÷0062÷;÷0061×0903÷0062÷;÷0061÷0600×0062÷;÷1F476×1F3FF÷1F476÷;" +
  "÷0061×1F3FF÷1F476÷;÷0061×1F3FF÷1F476×200D×1F6D1÷;÷1F476×1F3FF×0308×200D×1F476×1F3FF÷;÷1F6D1×200D×1F6D1÷;÷0061×200D÷1F6D1÷;" +
  "÷2701×200D÷2701÷;÷0061×200D÷2701÷;÷0915÷0924÷;÷0915×094D×0924÷;÷0915×094D×094D×0924÷;÷0915×094D×200D×0924÷;" +
  "÷0915×093C×200D×094D×0924÷;÷0915×093C×094D×200D×0924÷;÷0915×094D×0924×094D×092F÷;÷0915×094D÷0061÷;÷0061×094D÷0924÷;" +
  "÷003F×094D÷0924÷;÷0915×094D×094D×0924÷;÷0AB8×0AFB×0ACD×0AB8×0AFB÷;÷1019×1039×1018÷102C×1037÷;" +
  "÷1004×103A×1039×1011×1039×1011÷;÷1B12×1B01÷1B32×1B44×1B2F÷1B32×1B44×1B22×1B44×1B2C÷1B32×1B44×1B22×1B38÷;" +
  "÷179F×17D2×178F×17D2×179A×17B8÷;÷1B26÷1B17×1B44×1B13÷;÷1B27÷1B13×1B44×1B0B÷1B0B×1B04÷;÷1795×17D2×17AF÷1798÷;" +
  "÷17A0×17D2×17AB÷1791×17D0÷1799÷"
