package com.wangrizhongxian.tv

import androidx.datastore.preferences.core.mutablePreferencesOf
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import kotlin.random.Random

class TvPlaybackScheduleTest {
  private val day = "2026-12-17"
  private val daily = TvPlaybackPreferences(frequency = TvPlaybackFrequency.Daily)
  private val poster = TvPlaybackPreferences(mode = AlbumPlaybackMode.StaticPoster)
  private fun item(id: String, extra: String = "") = parsePlaylistItem(
    "https://tv.example/api", JSONObject("""{
      "albumId":"play_a","photoId":"$id",
      "posterImageUrl":"/api/photos/$id/poster/${"a".repeat(64)}.jpg?assetToken=one"$extra
    }"""),
  )

  @Test fun shanghaiMidnightAndRepeatedPhotosRespectTheSharedFirstSlot() {
    val midnight = Instant.parse("2026-12-17T16:00:00Z").toEpochMilli()
    assertEquals(day, shanghaiPlaybackDate(midnight - 1))
    assertEquals("2026-12-18", shanghaiPlaybackDate(midnight))
    val photos = listOf(
      item("other", ""","dailyIndex":1,"dailyDate":"$day""""),
      item("tomorrow", ""","dailyDate":"2026-12-18","dailyIndex":0"""),
      item("today", ""","dailyDate":"$day","dailyIndex":0,"dailySchedule":[
        {"date":"$day","slot":0},{"date":"2026-12-19","slot":0},
        {"date":"2026-02-30","slot":0},{"date":"$day","slot":-1}]"""),
    )
    assertEquals(2, photos.last().dailySchedule.size)
    for (mode in AlbumPlaybackMode.entries) {
      val settings = daily.copy(mode = mode)
      assertEquals(2, playbackStartIndex(photos, settings, day, "other"))
      assertEquals(0, playbackStartIndex(photos.reversed(), settings, day))
      assertEquals(1, playbackStartIndex(photos, settings, "2026-12-18"))
      assertEquals(2, playbackStartIndex(photos, settings, "2026-12-19"))
      assertNull(playbackStepIndex(photos, 2, settings, emptySet()))
    }
  }

  @Test fun legacyDailyChoiceIsStableAcrossOrderAndRestart() {
    val items = listOf(item("b"), item("a"), item("c"))
    fun picked(values: List<TvPlaylistItem>, date: String) = values[playbackStartIndex(values, daily, date)].photoId
    assertEquals(picked(items, day), picked(items.reversed(), day))
    assertNotEquals(picked(items, day), picked(items, "2026-12-18"))
  }

  @Test fun staticPosterSkipsMissingPendingAndFailedImagesAndStopsWhenExhausted() {
    val failed = item("bad")
    val renewed = failed.copy(posterImageUrl = failed.posterImageUrl.replace("one", "two"))
    val pending = item("pending", ""","posterReady":false""")
    val valid = item("good", ""","posterReady":true""")
    val items = listOf(renewed, pending, item("missing").copy(posterImageUrl = ""), valid)
    assertFalse(pending.hasPoster)
    assertTrue(valid.hasPoster)
    assertTrue(failed.hasPoster)
    val failures = setOf(failed.posterKey)
    assertEquals(3, playbackStartIndex(items, poster, day, failed.photoId, failures))
    assertEquals(3, playbackStepIndex(items, 0, poster, failures))
    assertNull(playbackStepIndex(items, 3, poster, failures))
    assertNull(playbackStepIndex(items, 0, poster, failures + valid.posterKey, manual = true))
    assertEquals(1, playbackStepIndex(items, 0, poster.copy(mode = AlbumPlaybackMode.StaticOriginal), failures))
    val regenerated = renewed.copy(posterImageUrl = renewed.posterImageUrl.replace("a".repeat(64), "b".repeat(64)))
    assertTrue(regenerated.playable(poster.mode, failures))
  }

  @Test fun randomNeverRepeatsEvenWithDuplicateIdsAndLoopWraps() {
    val items = listOf(item("a"), item("a"), item("b"), item("c"))
    assertEquals(0, playbackStepIndex(items, 3, poster, emptySet()))
    assertEquals(3, playbackStepIndex(items, 0, poster, emptySet(), manual = true, previous = true))
    val random = Random(747)
    val settings = poster.copy(frequency = TvPlaybackFrequency.Random)
    var index = 0
    repeat(200) {
      val next = playbackStepIndex(items, index, settings, emptySet(), random = random)!!
      assertNotEquals(items[index].photoId, items[next].photoId)
      index = next
    }
    assertNull(playbackStepIndex(items.take(2), 0, settings, emptySet()))
  }

  @Test fun posterQueueAndLoopReachEveryReadyPosterAcrossUnavailableRows() {
    val items = (0 until 12).flatMap { number ->
      listOf(
        item("ready-$number", ""","posterReady":true"""),
        item("pending-$number", ""","posterReady":false"""),
        item("failed-$number"),
      )
    }
    val failed = items.filter { it.photoId.startsWith("failed-") }.map { it.posterKey }.toSet()
    val readyIndices = (0 until items.size step 3).toList()
    assertEquals(readyIndices, playbackQueueIndices(items, poster.mode, failed))
    assertEquals(items.indices.toList(), playbackQueueIndices(items, AlbumPlaybackMode.StaticOriginal, failed))

    var index = playbackStartIndex(items, poster, day)
    for ((displayIndex, readyIndex) in readyIndices.withIndex()) {
      assertEquals(readyIndex, index)
      assertEquals("${displayIndex + 1} / 12", playbackPageLabel(readyIndices.indexOf(index), readyIndices.size))
      index = playbackStepIndex(items, index, poster, failed)!!
    }
    assertEquals(readyIndices.first(), index)
    assertEquals(readyIndices.last(), playbackStepIndex(items, index, poster, failed, manual = true, previous = true))
  }

  @Test fun posterCounterDoesNotCountTheUnavailableCurrentItem() {
    val items = listOf(item("current"), item("ready"))
    val queue = playbackQueueIndices(items, poster.mode, setOf(items.first().posterKey))
    assertEquals("0 / 1", playbackPageLabel(queue.indexOf(0), queue.size))
    assertEquals("1 / 1", playbackPageLabel(queue.indexOf(1), queue.size))
    assertEquals("0 / 0", playbackPageLabel(-1, 0))
  }

  @Test fun fixedResumesByIdAndCannotRestoreRevokedPhotos() {
    val fixed = poster.copy(frequency = TvPlaybackFrequency.Fixed)
    val items = listOf(item("a"), item("b"))
    assertEquals(1, playbackStartIndex(items, fixed, day, "b"))
    assertEquals(0, playbackStartIndex(items.take(1), fixed, day, "b"))
    assertNull(playbackStepIndex(items, 1, fixed, emptySet()))
    assertEquals(0, playbackStepIndex(items, 1, fixed, emptySet(), manual = true))
  }

  @Test fun playRecordsUseTheAuthorizedPlaybackAlbumAndRemainCompatibleWithSourceAlbums() {
    val source = item("a").copy(albumId = "source_1")
    val album = TvAlbum("play_family", "", "", listOf(source), 1, 1, "family", "")
    assertFalse(playbackRecordBody(source, false).has("albumId"))
    val body = playbackRecordBody(album.playbackItems().single().copy(durationMs = 7_000L), false)
    assertEquals("play_family", body.getString("albumId"))
    assertEquals("a", body.getString("photoId"))
    assertEquals(7, body.getInt("durationSeconds"))
    assertFalse(body.getBoolean("skipped"))
  }

  @Test fun frequencyAndSecondsRoundTripIndependentlyOnEachTelevision() {
    val first = mutablePreferencesOf()
    val second = mutablePreferencesOf()
    writePlaybackPreferences(first, daily)
    for (frequency in TvPlaybackFrequency.entries) {
      for (interval in listOf(1000L, 7_000L, 2_220_000L, 86_400_000L)) {
        val chosen = poster.copy(frequency = frequency, intervalMillis = interval)
        writePlaybackPreferences(second, chosen)
        assertEquals(chosen, readPlaybackPreferences(second))
        assertEquals(daily, readPlaybackPreferences(first))
      }
    }
  }
}
