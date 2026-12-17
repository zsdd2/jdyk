package com.wangrizhongxian.tv

import java.util.Base64
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class TvPlaybackImageCacheTest {
  private fun token(
    expiry: Long = 100,
    signature: String = "signature",
    kind: String = "device",
    subject: String = "tv-1",
    version: String = "device-token-hash",
    extraField: Boolean = false,
  ): String {
    val payload = JSONObject().put("exp", expiry).put("kind", kind)
      .put("subject", subject).put("version", version)
    if (extraField) payload.put("futureScope", "album-1")
    val encoded = Base64.getUrlEncoder().withoutPadding().encodeToString(payload.toString().toByteArray())
    return "v2.$encoded.$signature"
  }

  private fun url(
    token: String = token(),
    origin: String = "http://nas:3999",
    path: String = "/api/photos/photo-1/file",
    variant: String = "original",
    version: String = "image-hash-1",
  ): String = "$origin$path?variant=$variant&version=$version&assetToken=$token"

  @Test
  fun signingRotationReusesTheSameImageInTheSameAuthorizationScope() {
    assertEquals(playbackImageCacheKey(url()), playbackImageCacheKey(url(token(200, "new-signature"))))
    assertEquals(playbackImageCacheKey(url(token(expiry = 1))), playbackImageCacheKey(url(token(expiry = 999999))))
  }

  @Test
  fun serviceContentAndVariantRemainSeparate() {
    val baseline = playbackImageCacheKey(url())
    for (other in listOf(
      url(origin = "http://other-nas:3999"),
      url(origin = "http://nas:4000"),
      url(origin = "https://nas:3999"),
      url(path = "/api/photos/photo-2/file"),
      url(path = "/api/photos/photo-1/poster/content-hash.jpg"),
      url(variant = "tv"),
      url(version = "image-hash-2"),
      url() + "&crop=face",
      url() + "&expires=123&signature=legacy",
    )) assertNotEquals(baseline, playbackImageCacheKey(other))
  }

  @Test
  fun changedDeviceTokenAndPrincipalDoNotInheritCachedAssets() {
    val baseline = playbackImageCacheKey(url())
    for (other in listOf(
      token(subject = "tv-2"),
      token(version = "renewed-device-token-hash"),
      token(kind = "admin", subject = ""),
    )) assertNotEquals(baseline, playbackImageCacheKey(url(other)))
  }

  @Test
  fun unknownOrMalformedAuthorizationIsKeptVerbatim() {
    for (pair in listOf(
      "opaque-one" to "opaque-two",
      "v2.invalid.first" to "v2.invalid.second",
      token(extraField = true) to token(expiry = 200, extraField = true),
      token().replace("v2.", "v3.") to token(200).replace("v2.", "v3."),
    )) assertNotEquals(playbackImageCacheKey(url(pair.first)), playbackImageCacheKey(url(pair.second)))
  }

  @Test
  fun onlyBackendPhotoAndDerivativeTokensAreNormalized() {
    for (path in listOf("/photos/p/file", "/derivatives/p/tv.jpg", "/api/derivatives/p/tv.jpg")) {
      assertEquals(playbackImageCacheKey(url(path = path)),
        playbackImageCacheKey(url(token(200), path = path)))
    }
    for (path in listOf("/api/account/avatar", "/external/photos/p.jpg")) {
      assertNotEquals(playbackImageCacheKey(url(path = path)),
        playbackImageCacheKey(url(token(200), path = path)))
    }
  }

  @Test
  fun rawParametersDuplicatesAndFragmentsArePreserved() {
    val signed = url()
    val rotated = url(token(200))
    for (tail in listOf("&crop=x%2By", "&crop=x+y", "&variant=thumb&variant=tv", "#preview")) {
      assertEquals(playbackImageCacheKey(signed + tail), playbackImageCacheKey(rotated + tail))
      assertNotEquals(playbackImageCacheKey(signed), playbackImageCacheKey(signed + tail))
    }
    assertNotEquals(playbackImageCacheKey(signed + "&crop=x%2By"), playbackImageCacheKey(signed + "&crop=x+y"))
  }

  @Test
  fun nonNetworkAndInvalidUrlsDoNotHaveTokensStripped() {
    for (origin in listOf("file://", "http://[invalid")) {
      assertNotEquals(playbackImageCacheKey(url(origin = origin)),
        playbackImageCacheKey(url(token(200), origin = origin)))
    }
    assertNotEquals(playbackImageCacheKey("/api/photos/p/file?variant=original"),
      playbackImageCacheKey("/api/photos/p/file?variant=tv"))
    assertNotEquals(playbackImageCacheKey(""), playbackImageCacheKey("/api/photos/p/file"))
  }
}
