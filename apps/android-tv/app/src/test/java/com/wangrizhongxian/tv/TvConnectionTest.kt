package com.wangrizhongxian.tv

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TvConnectionTest {
  @Test
  fun albumRequestsKeepAuthorizationFailuresDistinctFromNetworkFailures() = runBlocking {
    val requests = mutableListOf<Pair<String, String?>>()
    var status = 401
    val client = OkHttpClient.Builder().addInterceptor { chain ->
      val request = chain.request()
      requests += request.url.encodedPath to request.header("X-Device-Token")
      Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
        .code(status).message("fixture").body("{}".toResponseBody()).build()
    }.build()
    for (code in listOf(401, 403, 503)) {
      status = code
      val list = fetchAlbums("http://127.0.0.1", "device-secret", client)
      val detail = fetchAlbumDetail("http://127.0.0.1/api", "device-secret", "family", client)
      assertFalse(list.ok)
      assertFalse(detail.ok)
      assertEquals(code, list.statusCode)
      assertEquals(code, detail.statusCode)
      assertEquals(code == 401 || code == 403, isDeviceAuthorizationFailure(list.statusCode))
    }
    assertEquals(6, requests.size)
    assertTrue(requests.all { it.second == "device-secret" })
    assertEquals("/api/device/albums/family", requests[1].first)
  }

  @Test
  fun updateManifestUsesTheSameApiBaseForEverySupportedServerAddress() = runBlocking {
    val paths = mutableListOf<String>()
    val client = OkHttpClient.Builder().addInterceptor { chain ->
      val request = chain.request()
      paths += request.url.encodedPath
      val body = """{"data":{"apkUrl":"http://127.0.0.1/update.apk","versionCode":${BuildConfig.VERSION_CODE + 1},"versionName":"99.0.0"}}"""
      Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
        .code(200).message("fixture").body(body.toResponseBody()).build()
    }.build()
    for (url in listOf("http://127.0.0.1", "http://127.0.0.1/", "http://127.0.0.1/api", "http://127.0.0.1/api/")) {
      val result = AppUpdateManager.fetchLatest(url, client)
      assertTrue(result.isSuccess)
      assertEquals(BuildConfig.VERSION_CODE + 1, result.getOrThrow()?.versionCode)
    }
    assertEquals(List(4) { "/api/device/app-update/latest" }, paths)
  }

  @Test
  fun refreshedPlaylistKeepsTheCurrentPhotoWhenItsOrderChanges() {
    fun item(id: String) = parsePlaylistItem("http://127.0.0.1/api", JSONObject("""{"photoId":"$id"}"""))
    val items = listOf(item("new-photo"), item("current-photo"))
    assertEquals(1, refreshedPhotoIndex(items, "current-photo"))
    assertEquals(0, refreshedPhotoIndex(items, "removed-photo"))
    assertEquals(0, refreshedPhotoIndex(emptyList(), "removed-photo"))
  }
}
