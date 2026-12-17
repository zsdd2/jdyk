package com.wangrizhongxian.tv

import android.content.Context
import coil3.network.HttpException
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.allowHardware
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.URI
import java.net.URLDecoder
import java.security.MessageDigest
import okio.ByteString.Companion.decodeBase64
import org.json.JSONArray
import org.json.JSONObject

/**
 * Only use after the host has checked the current session's authorized playlist.
 * A cache hit cannot establish authorization or detect a server-side revocation.
 */
internal fun playbackImageRequest(
  context: Context,
  url: String,
  width: Int,
  height: Int,
  offline: Boolean,
  thumbnail: Boolean = false,
): ImageRequest {
  val key = playbackImageCacheKey(url)
  val safeWidth = width.coerceAtLeast(1)
  val safeHeight = height.coerceAtLeast(1)
  return ImageRequest.Builder(context)
    .data(url)
    .size(safeWidth, safeHeight)
    .allowHardware(false)
    .memoryCacheKey(playbackMemoryCacheKey(key, safeWidth, safeHeight, thumbnail))
    .diskCacheKey(key)
    .memoryCachePolicy(CachePolicy.ENABLED)
    .diskCachePolicy(if (offline) CachePolicy.READ_ONLY else CachePolicy.ENABLED)
    .networkCachePolicy(if (offline) CachePolicy.DISABLED else CachePolicy.ENABLED)
    .build()
}

internal fun playbackThumbnailRequest(context: Context, url: String, offline: Boolean): ImageRequest =
  playbackImageRequest(context, url, width = 480, height = 270, offline = offline, thumbnail = true)

internal fun playbackMemoryCacheKey(assetKey: String, width: Int, height: Int, thumbnail: Boolean): String =
  "$assetKey|${width}x$height" + if (thumbnail) "|thumbnail" else ""

internal fun isTransientPosterDownloadError(error: Throwable): Boolean = when (error) {
  is ConnectException, is SocketTimeoutException -> true
  is HttpException -> error.response.code in setOf(408, 500, 502, 503, 504)
  else -> false
}

/**
 * The backend signs photo/derivative URLs using assetToken=v2.payload.hmac.
 * Expiry and HMAC rotate independently of image content. Keep the token's device,
 * token version and kind so a new device/session cannot inherit another scope.
 * Unknown tokens and parameters are kept verbatim, including legacy signatures.
 */
internal fun playbackImageCacheKey(url: String): String {
  val normalized = try {
    val uri = URI(url)
    val path = uri.path.orEmpty().removePrefix("/api")
    val supportedScheme = uri.scheme == null || uri.scheme.equals("http", true) || uri.scheme.equals("https", true)
    if (!supportedScheme || !(path.startsWith("/photos/") || path.startsWith("/derivatives/"))) {
      url
    } else {
      val query = uri.rawQuery
      if (query == null) {
        url
      } else {
        val normalizedQuery = query.split('&').joinToString("&") { parameter ->
          val name = parameter.substringBefore('=')
          if (decodeQueryPart(name) != "assetToken" || !parameter.contains('=')) {
            parameter
          } else {
            val token = decodeQueryPart(parameter.substringAfter('='))
            val scope = token?.let(::photoAssetTokenScope)
            if (scope == null) parameter else "$name=scope.$scope"
          }
        }
        // Preserve the original authority, escaping, parameter order and fragment.
        val queryStart = url.indexOf('?')
        val fragmentStart = url.indexOf('#', queryStart)
        url.substring(0, queryStart + 1) + normalizedQuery +
          if (fragmentStart < 0) "" else url.substring(fragmentStart)
      }
    }
  } catch (_: Exception) {
    url
  }
  return "tv-playback-v1:${sha256(normalized)}"
}

private fun decodeQueryPart(value: String): String? =
  try { URLDecoder.decode(value, "UTF-8") } catch (_: IllegalArgumentException) { null }

private fun photoAssetTokenScope(token: String): String? {
  val parts = token.split('.')
  if (parts.size != 3 || parts[0] != "v2" || parts[2].isEmpty()) return null
  return try {
    val payload = JSONObject(parts[1].decodeBase64()?.utf8() ?: return null)
    // Fail closed if a future token adds another field with authorization meaning.
    if (payload.keys().asSequence().toSet() != setOf("exp", "kind", "subject", "version")) return null
    val expiry = payload.get("exp") as? Number ?: return null
    if (!expiry.toDouble().isFinite()) return null
    val kind = payload.get("kind") as? String ?: return null
    val subject = payload.get("subject") as? String ?: return null
    val version = payload.get("version") as? String ?: return null
    if (kind != "admin" && kind != "device") return null
    sha256(JSONArray(listOf(kind, subject, version)).toString())
  } catch (_: Exception) {
    null
  }
}

private fun sha256(value: String): String =
  MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
    .joinToString("") { "%02x".format(it.toInt() and 0xff) }
