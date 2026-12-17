package com.wangrizhongxian.tv

import androidx.compose.ui.input.key.Key
import org.junit.Assert.assertEquals
import org.junit.Test

class TvLibraryGridTest {
  @Test
  fun handlesPartialRowsAndCrossesTheSixthCover() {
    assertEquals(6, moveLibraryCursor(5, 8, 3, Key.DirectionRight))
    assertEquals(7, moveLibraryCursor(5, 8, 3, Key.DirectionDown))
    assertEquals(4, moveLibraryCursor(7, 8, 3, Key.DirectionUp))
    assertEquals(6, moveLibraryCursor(6, 8, 3, Key.DirectionDown))
    assertEquals(0, moveLibraryCursor(0, 0, 3, Key.DirectionRight))
  }

  @Test
  fun allQueuePhotosCanBeReachedAndTraversedInReverse() {
    for (columns in 2..5) {
      var index = 0
      for (photo in 1..30) {
        index = moveLibraryCursor(index, 31, columns, Key.DirectionRight)
        assertEquals(photo, index)
      }
      for (photo in 29 downTo 0) {
        index = moveLibraryCursor(index, 31, columns, Key.DirectionLeft)
        assertEquals(photo, index)
      }
    }
  }
}
