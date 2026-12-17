package com.wangrizhongxian.tv

import androidx.compose.ui.input.key.Key
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class TvLibraryGridTest {
  @Test
  fun queuePreviewsUseTheAuthorizedPhotoAssetForTheCurrentMode() {
    val item = parsePlaylistItem(
      "https://tv.example/api",
      JSONObject()
        .put("photoId", "photo-1")
        .put("posterImageUrl", "/api/photos/photo-1/poster/${"a".repeat(64)}.jpg?assetToken=poster")
        .put("displayImageUrl", "/api/photos/photo-1/file?assetToken=photo"),
    )
    assertEquals(item.posterImageUrl, item.queuePreviewUrl(staticPosters = true, authorized = true))
    assertEquals(item.displayImageUrl, item.queuePreviewUrl(staticPosters = false, authorized = true))
    assertEquals("", item.queuePreviewUrl(staticPosters = true, authorized = false))
    assertEquals("", item.queuePreviewUrl(staticPosters = false, authorized = false))
  }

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
