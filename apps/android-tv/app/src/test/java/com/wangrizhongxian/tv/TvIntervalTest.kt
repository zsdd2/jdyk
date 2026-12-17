package com.wangrizhongxian.tv

import androidx.datastore.preferences.core.mutablePreferencesOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TvIntervalTest {
  @Test
  fun presetsAndCustomIntervalsPreserveOtherSettingsWhenSavedAndReadBack() {
    val storage = mutablePreferencesOf()
    val previous = TvPlaybackPreferences(mode = AlbumPlaybackMode.StaticPoster, frequency = TvPlaybackFrequency.Random)
    for (value in intervalRows.flatten() + listOf(1_000L, 14_000L, 3_723_000L, 86_399_000L)) {
      val chosen = previous.copy(intervalMillis = value)
      writePlaybackPreferences(storage, chosen)
      assertEquals(chosen, readPlaybackPreferences(storage))
    }
  }

  @Test
  fun presetsKeepTheirUnitsAndRestoreTheSelectedButton() {
    assertEquals(
      listOf(
        listOf("3 秒", "5 秒", "10 秒", "30 秒"),
        listOf("30 分钟", "60 分钟", "120 分钟"),
        listOf("4 小时", "8 小时", "24 小时"),
      ),
      intervalRows.map { it.map(::intervalLabel) },
    )
    intervalRows.forEachIndexed { row, values ->
      values.forEachIndexed { column, millis ->
        val cursor = IntervalCursor.at(millis)
        assertEquals(IntervalCursor(row, column), cursor)
        assertEquals(millis, cursor.millis)
      }
    }
    assertEquals("60 分钟", intervalLabel(3_600_000L))
    assertEquals("120 分钟", intervalLabel(7_200_000L))
    assertEquals("1小时2分3秒", intervalLabel(3_723_000L))
    assertEquals("1小时3秒", intervalLabel(3_603_000L))
    assertEquals("2分17秒", intervalLabel(137_000L))
  }

  @Test
  fun shortcutsSelectStrictNeighborsWithoutReversingOrWrappingAtTheEnds() {
    assertEquals(1_000L, adjacentInterval(1_000L, -1))
    assertEquals(3_000L, adjacentInterval(1_000L, 1))
    assertEquals(3_000L, adjacentInterval(3_000L, -1))
    assertEquals(10_000L, adjacentInterval(14_000L, -1))
    assertEquals(30_000L, adjacentInterval(14_000L, 1))
    assertEquals(1_800_000L, adjacentInterval(30_000L, 1))
    assertEquals(7_200_000L, adjacentInterval(14_400_000L, -1))
    assertEquals(86_400_000L, adjacentInterval(86_400_000L, 1))
    assertEquals(14_000L, adjacentInterval(14_000L, 0))
  }

  @Test
  fun verticalFocusFollowsButtonCentersAndCustomIsASingleStop() {
    val custom = IntervalCursor.at(14_000L)
    assertEquals(IntervalCursor(3, 0), custom)
    assertNull(custom.millis)
    assertEquals(custom, custom.move(0, 1))
    assertEquals(custom, custom.move(1, 0))
    val middle = custom.move(0, -1)
    assertEquals(IntervalCursor(2, 1), middle)
    assertEquals(custom, middle.move(0, 1))
    val right = middle.move(1, 0).move(0, -1)
    assertEquals(IntervalCursor(1, 2), right)
    assertEquals(right, right.move(1, 0))
    val top = right.move(0, -1)
    assertEquals(IntervalCursor(0, 3), top)
    assertEquals(top, top.move(0, -1))
    assertEquals(right, top.move(0, 1))
    assertEquals(IntervalCursor(1, 1), top.move(-1, 0).move(0, 1))
    assertEquals(IntervalCursor(0, 0), IntervalCursor(0, 0).move(-1, 0))
  }

  @Test
  fun customTimeRoundTripsEveryWholeSecondThroughOneDay() {
    for (millis in 1_000L..86_400_000L step 1_000L) {
      assertEquals(millis, IntervalTime.from(millis).millis)
    }
    assertEquals(IntervalTime(1, 2, 3), IntervalTime.from(3_723_000L))
    assertNull(IntervalTime(0, 0, 0).millis)
    assertNull(IntervalTime(0, 60, 0).millis)
    assertNull(IntervalTime(1, 0, -1).millis)
    assertNull(IntervalTime(24, 0, 1).millis)
    assertNull(IntervalTime(25, 0, 0).millis)
  }

  @Test
  fun arrowsCycleTheSelectedFieldAndLeaveTheDayBoundaryInEitherDirection() {
    val day = IntervalTime(24, 0, 0)
    assertEquals(day, IntervalTime(23, 59, 59).adjust(0, 1))
    assertEquals(day, IntervalTime(0, 2, 3).adjust(0, -1))
    assertEquals(IntervalTime(0, 0, 0), day.adjust(0, 1))
    assertEquals(IntervalTime(0, 1, 0), day.adjust(1, 1))
    assertEquals(IntervalTime(23, 59, 0), day.adjust(1, -1))
    assertEquals(IntervalTime(0, 0, 1), day.adjust(2, 1))
    assertEquals(IntervalTime(23, 59, 59), day.adjust(2, -1))
    assertEquals(IntervalTime(1, 0, 3), IntervalTime(1, 59, 3).adjust(1, 1))
    assertEquals(IntervalTime(1, 2, 59), IntervalTime(1, 2, 0).adjust(2, -1))
  }

  @Test
  fun numericInputReplacesOneFieldAndRejectsOutOfRangeValues() {
    val time = IntervalTime(1, 2, 3)
    assertEquals(IntervalTime(12, 2, 3), time.replace(0, 12))
    assertEquals(IntervalTime(1, 59, 3), time.replace(1, 59))
    assertEquals(IntervalTime(1, 2, 0), time.replace(2, 0))
    assertEquals(time, time.replace(0, 25))
    assertEquals(time, time.replace(1, 60))
    assertEquals(time, time.replace(2, -1))
    val day = time.replace(0, 24)
    assertEquals(IntervalTime(24, 0, 0), day)
    assertEquals(day, day.replace(1, 1))
    assertEquals(day, day.replace(2, 1))
  }
}
