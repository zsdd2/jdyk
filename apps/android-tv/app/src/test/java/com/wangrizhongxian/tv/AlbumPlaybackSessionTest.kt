package com.wangrizhongxian.tv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AlbumPlaybackSessionTest {
  @Test
  fun resizedLayoutRestartsReadingWithFrozenCopyButCannotRestoreRevokedPhotos() {
    val session = AlbumPlaybackSession()
    val original = item("one")
    session.select(original, 1, setOf("one"))
    val identity = session.currentIdentity!!
    session.markReady(identity, emptyList(), setOf("one"))
    session.tick(identity, 1000, false, true)
    session.tick(identity, 3000, false, true)
    assertFalse(session.markReady(identity, emptyList(), setOf("one")))
    assertTrue(session.markReady(identity, emptyList(), setOf("one"), replaceReadyLayout = true))
    assertEquals(original, session.snapshot)
    assertEquals(0L, session.elapsedMillis)
    assertEquals(0L, session.tick(identity, 20_000, false, true))
    assertFalse(session.markReady(identity, emptyList(), emptySet(), replaceReadyLayout = true))
    assertNull(session.snapshot)
  }

  @Test
  fun refreshAndSignedUrlChangesKeepSnapshotAndClock() {
    val session = AlbumPlaybackSession()
    val initial = item("one")
    session.select(initial, 1, setOf("one"))
    val identity = session.currentIdentity!!
    session.markReady(identity, emptyList(), setOf("one"))
    session.tick(identity, 1000, paused = false, foreground = true)
    session.tick(identity, 2500, paused = false, foreground = true)

    val refreshed = initial.copy(aiComment = "updated caption", displayImageUrl = "https://example.test/renewed", durationMs = 40_000)
    assertEquals(initial, session.select(refreshed, 1, setOf("one")))
    assertEquals(identity, session.currentIdentity)
    assertEquals(1500L, session.elapsedMillis)
    assertTrue(session.ready)
  }

  @Test
  fun samePhotoOnNewVisitRestartsAndUsesLatestCopy() {
    val session = AlbumPlaybackSession()
    val initial = item("one")
    session.select(initial, 1, setOf("one"))
    val firstVisit = session.currentIdentity!!
    session.markReady(firstVisit, emptyList(), setOf("one"))
    session.tick(firstVisit, 1000, false, true)
    session.tick(firstVisit, 3000, false, true)

    val refreshed = initial.copy(aiComment = "second visit")
    assertEquals(refreshed, session.select(refreshed, 2, setOf("one")))
    assertNotEquals(firstVisit, session.currentIdentity)
    assertFalse(session.ready)
    assertEquals(0L, session.elapsedMillis)
  }

  @Test
  fun quickSwitchRejectsOldReadyAndOldClockCallbacks() {
    val session = AlbumPlaybackSession()
    session.select(item("one"), 1, setOf("one", "two"))
    val first = session.currentIdentity!!
    session.select(item("two"), 2, setOf("one", "two"))
    val second = session.currentIdentity!!
    assertFalse(session.markReady(first, listOf(item("one")), setOf("one", "two")))
    assertFalse(session.ready)
    session.markReady(second, emptyList(), setOf("one", "two"))
    session.tick(second, 1000, false, true)
    session.tick(first, 50_000, false, true)
    assertEquals(500L, session.tick(second, 1500, false, true))
    assertEquals("two", session.snapshot?.photoId)
  }

  @Test
  fun loadingPauseBackgroundAndMenuDisposalNeverConsumeReadingTime() {
    val session = AlbumPlaybackSession()
    session.select(item("one"), 1, setOf("one"))
    val identity = session.currentIdentity!!
    assertEquals(0L, session.tick(identity, 1000, false, true))
    assertEquals(0L, session.tick(identity, 11_000, false, true))
    session.markReady(identity, emptyList(), setOf("one"))
    assertEquals(0L, session.tick(identity, 12_000, false, true))
    assertEquals(1000L, session.tick(identity, 13_000, false, true))
    assertEquals(1000L, session.tick(identity, 14_000, true, true))
    assertEquals(1000L, session.tick(identity, 40_000, false, true))
    assertEquals(1500L, session.tick(identity, 40_500, false, true))
    assertEquals(1500L, session.tick(identity, 41_000, false, false))
    assertEquals(1500L, session.tick(identity, 100_000, false, true))
    assertEquals(2000L, session.tick(identity, 100_500, false, true))
    session.suspendClock()
    assertEquals(2000L, session.tick(identity, 200_000, false, true))
    assertEquals(2500L, session.tick(identity, 200_500, false, true))
  }

  @Test
  fun neighborsFreezeOnceAndOnlyUseDistinctReadyItemsFromAuthorizedAlbum() {
    val session = AlbumPlaybackSession()
    val authorized = setOf("one", "two", "three", "four")
    session.select(item("one"), 1, authorized)
    val identity = session.currentIdentity!!
    val supplied = listOf(item("one"), item("two", albumId = "other-album"), item("two"), item("two"), item("not-authorized"), item("three"), item("four"))
    assertTrue(session.markReady(identity, supplied, authorized))
    assertEquals(listOf("two", "three"), session.neighbors.map { it.photoId })
    assertFalse(session.markReady(identity, listOf(item("four")), authorized))
    assertEquals(listOf("two", "three"), session.neighbors.map { it.photoId })
  }

  @Test
  fun revocationImmediatelyRemovesPreviewsAndInvalidatesCurrentPhoto() {
    val session = AlbumPlaybackSession()
    session.select(item("one"), 1, setOf("one", "two", "three"))
    val identity = session.currentIdentity!!
    session.markReady(identity, listOf(item("two"), item("three")), setOf("one", "two", "three"))
    session.tick(identity, 1000, false, true)
    session.tick(identity, 2000, false, true)
    assertTrue(session.retainAuthorized("album", setOf("one", "three")))
    assertEquals(listOf("three"), session.neighbors.map { it.photoId })
    assertFalse(session.retainAuthorized("album", setOf("three")))
    assertNull(session.snapshot)
    assertTrue(session.neighbors.isEmpty())
    assertFalse(session.ready)
    assertEquals(1000L, session.tick(identity, 20_000, false, true))
    assertNull(session.select(item("one"), 1, setOf("one")))
    assertEquals("one", session.select(item("one"), 2, setOf("one"))?.photoId)
  }

  @Test
  fun samePhotoAndNonceInDifferentAlbumAreDifferentVisits() {
    val session = AlbumPlaybackSession()
    session.select(item("one"), 1, setOf("one"))
    val identity = session.currentIdentity!!
    session.markReady(identity, emptyList(), setOf("one"))
    session.select(item("one", albumId = "other-album"), 1, setOf("one"))
    assertNotEquals(identity, session.currentIdentity)
    assertFalse(session.ready)
    assertFalse(session.retainAuthorized("album", emptySet()))
    assertEquals("other-album", session.snapshot?.albumId)
  }

  @Test
  fun copiedCollectionsCannotBeMutatedByTheLivePlaylist() {
    val variants = mutableListOf(TvNarrationVariant("title", "closing", "scene"))
    val tags = mutableListOf("initial")
    val regions = mutableListOf(TvSafeArea(.1f, .1f, .2f, .2f))
    val session = AlbumPlaybackSession()
    session.select(item("one").copy(narrationVariants = variants, aiTags = tags, compositionHint = TvCompositionHint(regions, regions)), 1, setOf("one"))
    variants.clear()
    tags.clear()
    regions.clear()
    assertEquals(1, session.snapshot?.narrationVariants?.size)
    assertEquals(listOf("initial"), session.snapshot?.aiTags)
    assertEquals(1, session.snapshot?.compositionHint?.protectedRegions?.size)
  }

  @Test
  fun duplicateReadyAndOutOfOrderTicksDoNotResetOrDoubleCountTime() {
    val session = AlbumPlaybackSession()
    session.select(item("one"), 1, setOf("one"))
    val identity = session.currentIdentity!!
    session.markReady(identity, emptyList(), setOf("one"))
    session.tick(identity, 1000, false, true)
    session.tick(identity, 2000, false, true)
    assertFalse(session.markReady(identity, emptyList(), setOf("one")))
    assertEquals(1000L, session.tick(identity, 1500, false, true))
    assertEquals(1500L, session.tick(identity, 2500, false, true))
    session.clear()
    assertNull(session.currentIdentity)
    assertNull(session.snapshot)
    assertEquals(0L, session.elapsedMillis)
  }

  private fun item(photoId: String, albumId: String = "album") = TvPlaylistItem(
    aiComment = "scene\ntitle\nclosing",
    aiCommentStatus = "completed",
    aiLocked = false,
    aiScore = null,
    aiScoreStatus = "completed",
    aiTags = emptyList(),
    albumId = albumId,
    albumName = "Album",
    animationTemplateId = "cinematic_soft",
    captionStyle = "warm_memory",
    captionText = "",
    captionTitle = "",
    displayTemplateId = "classic-memory-v1",
    displayImageUrl = "https://example.test/$photoId",
    durationMs = 14_000,
    aiImageUrl = "",
    fontStyle = "serif",
    fontWeight = "light",
    layoutTemplateId = "bottom_gradient",
    layoutPosition = "left_bottom",
    location = "",
    mediaHeight = 1080,
    mediaOrientation = "landscape",
    mediaWidth = 1920,
    narrationVariants = emptyList(),
    photoId = photoId,
    safeArea = TvSafeArea(.1f, .1f, .2f, .2f),
    takenAt = "",
    textColor = "#FFFFFF",
    topMetaLocation = "",
    topMetaTime = "",
    topMetaWeather = "",
  )
}
