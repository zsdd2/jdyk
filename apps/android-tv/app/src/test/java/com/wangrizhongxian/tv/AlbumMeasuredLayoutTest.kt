package com.wangrizhongxian.tv

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AlbumMeasuredLayoutTest {
  @Test
  fun landscapeCanvasIsOnlyForSingleLandscapePhotos() {
    for ((width, height) in listOf(1920 to 1080, 1600 to 1200, 3000 to 1000)) {
      assertTrue(albumUsesLandscapeCanvas(AlbumPlaybackMode.SlowPan, width, height, false))
      assertFalse(albumUsesLandscapeCanvas(AlbumPlaybackMode.SlowPan, width, height, true))
      for (mode in listOf(AlbumPlaybackMode.Gallery, AlbumPlaybackMode.Split)) {
        assertFalse(albumUsesLandscapeCanvas(mode, width, height, false))
      }
    }
    for ((width, height) in listOf(1080 to 1920, 1024 to 1024, 0 to 0)) {
      assertFalse(albumUsesLandscapeCanvas(AlbumPlaybackMode.SlowPan, width, height, false))
    }
  }

  @Test
  fun landscapeCaptionUsesBottomSpaceThenMovesAbovePeople() {
    val caption = listOf(Rect(96f, 780f, 440f, 930f), Rect(828f, 804f, 1040f, 880f))
    val lake = TvCompositionHint(emptyList(), listOf(TvSafeArea(0f, 0f, 1f, .49f), TvSafeArea(.64f, .63f, .24f, .23f)))
    val bottom = albumLandscapeTextOffset(lake, 1536, 1024, 1536, 1024, caption)!!
    assertEquals(96f, bottom.y, .001f)
    val people = TvCompositionHint(emptyList(), listOf(TvSafeArea(0f, .22f, 1f, .78f)))
    val top = albumLandscapeTextOffset(people, 1536, 1024, 1536, 1024, caption)!!
    assertEquals(54f, caption.minOf { it.top } + top.y, .001f)
    assertTrue(caption.maxOf { it.bottom } + top.y + 24f < .22f * 1080f)
    assertEquals(null, albumLandscapeTextOffset(people, 1536, 1024, 1536, 1024,
      listOf(Rect(96f, 780f, 600f, 1040f))))
  }

  @Test
  fun landscapeCaptionCannotCoverSubjectsOrTrustUnknownGeometry() {
    val caption = listOf(Rect(96f, 780f, 440f, 930f))
    val protected = TvCompositionHint(emptyList(), listOf(TvSafeArea(0f, 0f, 1f, 1f)))
    assertEquals(null, albumLandscapeTextOffset(protected, 1920, 1080, 1920, 1080, caption))
    assertEquals(null, albumLandscapeTextOffset(null, 1920, 1080, 1920, 1080, caption))
    assertEquals(null, albumLandscapeTextOffset(TvCompositionHint(emptyList(), emptyList()), 1920, 1080, 1920, 1080, caption))
    assertEquals(null, albumLandscapeTextOffset(protected, 1920, 1080, 1080, 1920, caption))
    val invalid = TvCompositionHint(emptyList(), listOf(TvSafeArea(Float.NaN, 0f, 1f, 1f)))
    assertEquals(null, albumLandscapeTextOffset(invalid, 1920, 1080, 1920, 1080, caption))
  }

  @Test
  fun landscapeCaptionIncludesTheWholeSlowPanSubjectMovement() {
    val hint = TvCompositionHint(emptyList(), listOf(TvSafeArea(.1f, .2f, .1f, .8f)))
    assertEquals(null, albumLandscapeTextOffset(hint, 1920, 1080, 1920, 1080,
      listOf(Rect(420f, 100f, 500f, 1000f))))
    assertTrue(albumLandscapeTextOffset(hint, 1920, 1080, 1920, 1080,
      listOf(Rect(430f, 100f, 500f, 1000f))) != null)
    assertEquals(null, albumLandscapeTextOffset(hint, 1920, 1080, 1920, 1080,
      listOf(Rect(430f, 0f, 500f, 1100f))))
  }

  private fun selectionLayout(kind: AlbumTextLayout) = AlbumMeasuredLayout(
    Rect.Zero, null, null, null, null, null, emptyList(), emptyList(),
    albumReadingSequence(AlbumCopy("标题", "说明", "结语")), kind, false, null, AlbumCopy("标题", "说明", "结语"),
  )

  @Test
  fun automaticSelectionContinuesAfterAnEarlierThemeRequiresReading() {
    val visited = mutableListOf<Int>()
    val selected = selectAlbumMeasuredTheme(albumThemes) { theme ->
      visited.add(theme.id)
      selectionLayout(when (theme.id) {
        1 -> AlbumTextLayout.Reading
        2 -> AlbumTextLayout.Information
        else -> AlbumTextLayout.Themed
      })
    }
    assertEquals(3, selected.first.id)
    assertEquals(AlbumTextLayout.Themed, selected.second.kind)
    assertEquals(listOf(1, 2, 3), visited)
  }

  @Test
  fun unavailableOverlaysKeepTheFirstThemeAndItsOwnFallback() {
    val first = selectionLayout(AlbumTextLayout.Information)
    val selected = selectAlbumMeasuredTheme(albumThemes.drop(3)) { theme ->
      if (theme.id == 4) first else selectionLayout(AlbumTextLayout.Reading)
    }
    assertEquals(4, selected.first.id)
    assertEquals(first, selected.second)
    assertEquals(7, selectAlbumMeasuredTheme(listOf(albumThemes[6])) { first }.first.id)
  }

  @Test
  fun containMappingKeepsPortraitPhotoInsideTheActualImageWindow() {
    val image = albumContainedImageBounds(1080, 1920, Rect(0f, 0f, 1920f, 1080f))
    assertEquals(656.25f, image.left, .001f)
    assertEquals(1263.75f, image.right, .001f)
    assertEquals(0f, image.top, .001f)
    assertEquals(1080f, image.bottom, .001f)
    assertEquals(Rect.Zero, albumContainedImageBounds(0, 100, albumInformationPhotoBounds))
  }

  @Test
  fun textMarginsIncludeTheWholeBreathingAndEntryMotion() {
    val bounds = Rect(200f, 200f, 600f, 400f)
    val pivot = Offset(200f, 300f)
    val envelope = albumAnimatedEnvelope(bounds, pivot, albumThemes.first())
    assertTrue(envelope.right > bounds.right + 24f)
    assertTrue(envelope.top < bounds.top - 24f)
    assertTrue(envelope.bottom >= bounds.bottom + 6f + 24f)
    for (theme in albumThemes) {
      val area = albumAnimatedEnvelope(bounds, pivot, theme)
      for (elapsed in listOf(0L, theme.breathing.cycleMillis / 4, theme.breathing.cycleMillis / 2, theme.breathing.cycleMillis)) {
        val frame = albumBreathingFrame(theme, elapsed)
        val transformed = Rect(
          pivot.x + (bounds.left - pivot.x) * frame.scale,
          pivot.y + (bounds.top - pivot.y) * frame.scale + frame.translationY,
          pivot.x + (bounds.right - pivot.x) * frame.scale,
          pivot.y + (bounds.bottom - pivot.y) * frame.scale + frame.translationY,
        )
        assertTrue("theme ${theme.id} at $elapsed", albumBoundsContain(area, transformed))
      }
    }
  }

  @Test
  fun readingPagesHaveStaticTwelvePixelMargin() {
    val text = Rect(152f, 330f, 800f, 666f)
    val envelope = albumAnimatedEnvelope(text, text.center, albumThemes[3], description = true, static = true)
    assertEquals(Rect(140f, 318f, 812f, 678f), envelope)
    assertTrue(albumBoundsContain(albumInformationPanelBounds, envelope))
    assertTrue(albumBoundsSeparated(envelope, Rect(140f, 900f, 812f, 972f)))
  }

  @Test
  fun overlayRequiresTheWholeTextEnvelopeInsideAMappedRegion() {
    val hint = TvCompositionHint(listOf(TvSafeArea(.05f, .2f, .4f, .5f)), emptyList())
    // Fits the static region starting at x=96, but not its x=121.92 slow-pan start.
    assertFalse(allowed(hint, Rect(100f, 300f, 200f, 400f)))
    assertTrue(allowed(hint, Rect(140f, 300f, 400f, 500f)))
    assertFalse(allowed(hint, Rect(80f, 300f, 400f, 500f)))
  }

  @Test
  fun subjectProtectionIncludesTheUnionOfSlowPanPositionsAndTwentyFourPixelGap() {
    val hint = TvCompositionHint(listOf(TvSafeArea(0f, 0f, 1f, 1f)), listOf(TvSafeArea(.1f, .2f, .1f, .5f)))
    // The subject's static right edge is 384, but it reaches 401.28 at scale .97.
    assertFalse(allowed(hint, Rect(420f, 300f, 500f, 400f)))
    assertTrue(allowed(hint, Rect(430f, 300f, 500f, 400f)))
    assertFalse(albumBoundsSeparated(Rect(0f, 0f, 100f, 100f), Rect(123f, 0f, 200f, 100f)))
    assertTrue(albumBoundsSeparated(Rect(0f, 0f, 100f, 100f), Rect(124f, 0f, 200f, 100f)))
  }

  @Test
  fun uncertainImageMappingAndInvalidSuggestionsCannotEnableOverlay() {
    val envelope = listOf(Rect(140f, 200f, 400f, 400f))
    val valid = TvCompositionHint(listOf(TvSafeArea(0f, 0f, 1f, 1f)), emptyList())
    assertFalse(albumOverlayAllowed(null, 1920, 1080, 1920, 1080, envelope))
    assertFalse(albumOverlayAllowed(valid, 1080, 1920, 1920, 1080, envelope))
    assertFalse(albumOverlayAllowed(valid, 1920, 1080, 0, 0, envelope))
    assertFalse(allowed(TvCompositionHint(listOf(TvSafeArea(Float.NaN, 0f, 1f, 1f)), emptyList()), envelope.first()))
    assertFalse(allowed(TvCompositionHint(listOf(TvSafeArea(.8f, 0f, .4f, 1f)), emptyList()), envelope.first()))
    assertFalse(allowed(TvCompositionHint(emptyList(), emptyList()), envelope.first()))
  }

  @Test
  fun compactTextKeepsActualPixelMinimumsWithoutChangingTheCanvas() {
    val scale = 1f / 3f
    val title = albumReadableSpec(AlbumTextSpec(56f, 76f, 2, 12), 28f, scale)
    val body = albumReadableSpec(albumReadingSpec, 16f, scale)
    val metadata = albumReadableSpec(albumMetadataSpec, 12f, scale)
    assertTrue(title.fontSize * scale >= 28f)
    assertTrue(body.fontSize * scale >= 16f)
    assertTrue(metadata.fontSize * scale >= 12f)
    assertTrue(title.lineHeight / title.fontSize >= 76f / 56f)
    assertEquals(albumReadingSpec.maxLines, body.maxLines)
    assertEquals(Rect(1008f, 54f, 1824f, 1026f), albumInformationPhotoBounds)
  }

  @Test
  fun posterKeepsTextLeftOfTheCompletePhotoAndMultiImageBandBelowIt() {
    val safe = Rect(96f, 54f, 1824f, 1026f)
    listOf(albumInformationPhotoBounds, albumInformationPanelBounds, albumMultiPhotoBounds, albumMultiTextBounds).forEach {
      assertTrue(albumBoundsContain(safe, it))
    }
    assertTrue(albumInformationPanelBounds.right + 24f <= albumInformationPhotoBounds.left)
    assertTrue(albumMultiPhotoBounds.bottom + 24f <= albumMultiTextBounds.top)
    assertTrue(albumMultiPhotoBounds.width > albumInformationPhotoBounds.width * 2)
    listOf(1080 to 1920, 1920 to 1080, 1024 to 1024).forEach { (width, height) ->
      val image = albumContainedImageBounds(width, height, albumInformationPhotoBounds)
      assertTrue("${width}x${height} image must remain inside its photo slot: $image",
        albumBoundsContain(albumInformationPhotoBounds, image))
      assertEquals(width.toFloat() / height, image.width / image.height, .001f)
    }
  }

  @Test
  fun posterShortTitlesUseApprovedSizesAndKeepTheThemeTypography() {
    albumThemes.forEach { theme ->
      val plan = albumPosterTextPlan(AlbumCopy("林间有光", "树影轻摇，笑意留在光里", "此刻心安"), theme)
      assertEquals(theme.titleSize, plan.title.fontSize)
      assertEquals(1, plan.title.maxLines)
      assertEquals(theme.descriptionSize, plan.description.fontSize)
      assertTrue(plan.title.lineHeight >= plan.title.fontSize * theme.titleLineHeightFactor)
      assertTrue(plan.description.lineHeight >= theme.descriptionSize * theme.descriptionLineHeightFactor)
    }
    assertEquals(0, albumPosterTextPlan(AlbumCopy(scene = "说明"), albumThemes.first()).title.maxLines)
    assertEquals(93f, albumPosterTextPlan(AlbumCopy(title = "林间有光"), albumThemes.first()).title.lineHeight)
  }

  @Test
  fun posterRetainsLongTitleAndFullReadingBoundaries() {
    for (count in listOf(17, 24)) {
      val plan = albumPosterTextPlan(AlbumCopy(title = "字".repeat(count)), albumThemes.first())
      assertEquals(AlbumTextLayout.Information, plan.kind)
      assertEquals(AlbumTextSpec(56f, 76f, 2, 12, 56f * .015f), plan.title)
    }
    listOf(AlbumCopy(title = "字".repeat(25)), AlbumCopy(scene = "字".repeat(37)),
      AlbumCopy(closing = "字".repeat(37)), AlbumCopy(unstructuredText = "English\n\n原始全文👨‍👩‍👧‍👦")).forEach { copy ->
      assertEquals(AlbumTextLayout.Reading, albumPosterTextPlan(copy, albumThemes.first()).kind)
    }
    assertEquals(albumReadingSpec, albumPosterTextPlan(AlbumCopy(title = "字".repeat(25)), albumThemes.first()).description)
  }

  @Test
  fun bottomBandRejectsMeasuredOverflowAndCollisionWhileAlternatingDescriptionsShareSpace() {
    val title = Rect(96f, 780f, 760f, 960f)
    val description = Rect(828f, 804f, 1452f, 928f)
    val metadata = Rect(1500f, 804f, 1812f, 892f)
    val groups = listOf(listOf(title, description, metadata), listOf(title, description, metadata))
    assertTrue(albumTextEnvelopesFit(groups, albumMultiTextBounds, albumMultiPhotoBounds))
    assertFalse(albumTextEnvelopesFit(listOf(listOf(Rect(96f, 780f, 760f, 1030f), description)), albumMultiTextBounds, albumMultiPhotoBounds))
    assertFalse(albumTextEnvelopesFit(listOf(listOf(Rect(96f, 780f, 820f, 960f), description)), albumMultiTextBounds, albumMultiPhotoBounds))
    assertFalse(albumTextEnvelopesFit(listOf(listOf(Rect(96f, 730f, 400f, 850f))),
      Rect(96f, 54f, 1824f, 1026f), albumMultiPhotoBounds))
  }

  @Test
  fun drawingStyleKeepsTheMeasuredFontAndExactFixedMetrics() {
    val style = albumTextStyle(AlbumTextSpec(56f, 76f, 2, 12, 1f), AlbumFont.Serif, Color.White, align = TextAlign.Center)
    assertEquals(56f, style.fontSize.value, .001f)
    assertEquals(76f, style.lineHeight.value, .001f)
    assertEquals(1f, style.letterSpacing.value, .001f)
    assertEquals(TextAlign.Center, style.textAlign)
    assertNotEquals(FontFamily.Serif, albumTypeface(AlbumFont.Serif))
    assertNotEquals(FontFamily.Cursive, albumTypeface(AlbumFont.Handwriting))
    assertEquals(FontFamily.SansSerif, albumTypeface(AlbumFont.Sans))
  }

  @Test
  fun referenceTypographyKeepsDistinctSizesTrackingAndVerticalPoem() {
    assertEquals(listOf(68f, 76f, 76f, 72f, 64f, 72f, 76f, 60f, 68f), albumThemes.map { it.titleSize })
    assertEquals(listOf(28f, 28f, 30f, 28f, 27f, 28f, 29f, 27f, 28f), albumThemes.map { it.descriptionSize })
    val copy = AlbumCopy("山野之间", "与风同行", "心归山野")
    val poem = albumPosterTextPlan(copy, albumThemes[2])
    assertTrue(poem.vertical)
    assertEquals(1, poem.title.maxGraphemesPerLine)
    assertEquals(1, poem.description.maxGraphemesPerLine)
    assertEquals(3f, poem.description.letterSpacing, .001f)
    assertEquals(0f, albumTextPlan(copy, 7).title.letterSpacing, .001f)
  }

  @Test
  fun texturedThemePlacementStillRequiresReliableUncoveredSubjectGeometry() {
    val title = listOf(Rect(140f, 650f, 480f, 830f))
    val hint = TvCompositionHint(emptyList(), listOf(TvSafeArea(.6f, .1f, .3f, .8f)))
    assertTrue(albumTextAvoidsSubjects(hint, 1920, 1080, 1920, 1080, title))
    assertFalse(albumTextAvoidsSubjects(hint, 1920, 1080, 1080, 1920, title))
    assertFalse(albumTextAvoidsSubjects(null, 1920, 1080, 1920, 1080, title))
    assertFalse(albumTextAvoidsSubjects(hint, 1920, 1080, 1920, 1080, listOf(Rect(1200f, 650f, 1400f, 830f))))
  }

  private fun allowed(hint: TvCompositionHint, envelope: Rect) =
    albumOverlayAllowed(hint, 1920, 1080, 1920, 1080, listOf(envelope))
}
