package com.wangrizhongxian.tv

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.toArgb
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

private val albumLinearChannel = DoubleArray(256) {
  val value = it / 255.0
  if (value <= .04045) value / 12.92 else ((value + .055) / 1.055).pow(2.4)
}

internal fun albumBackdropTone(pixel: Int, darkInk: Boolean): Int {
  val grey = ((pixel ushr 16) and 255) * .2126f + ((pixel ushr 8) and 255) * .7152f + (pixel and 255) * .0722f
  var output = 255 shl 24
  for (shift in 16 downTo 0 step 8) {
    val mixed = grey * .8f + ((pixel ushr shift) and 255) * .2f
    val channel = if (darkInk) 184f + mixed * .16f else 48f + mixed * .16f
    output = output or (channel.toInt().coerceIn(0, 255) shl shift)
  }
  return output
}

internal fun albumContrastRatio(background: Int, foreground: Int, alpha: Float = 1f): Double {
  fun channel(rgb: Int, shift: Int) = (rgb ushr shift) and 255
  fun luminance(rgb: Int) = .2126 * albumLinearChannel[channel(rgb, 16)] +
    .7152 * albumLinearChannel[channel(rgb, 8)] + .0722 * albumLinearChannel[channel(rgb, 0)]
  var mixed = 0
  for (shift in 16 downTo 0 step 8) {
    val value = channel(background, shift) * (1 - alpha) + channel(foreground, shift) * alpha
    mixed = mixed or (value.toInt().coerceIn(0, 255) shl shift)
  }
  val first = luminance(background)
  val second = luminance(mixed)
  return (max(first, second) + .05) / (min(first, second) + .05)
}

internal fun albumHasReadableOverlay(photo: AlbumDecodedPhoto, layout: AlbumMeasuredLayout, theme: AlbumTheme): Boolean {
  val bitmap = photo.bitmap ?: return false
  val pixels = IntArray(bitmap.width * bitmap.height)
  try { bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height) }
  catch (_: Exception) { return false }
  val imageBounds = albumContainedImageBounds(bitmap.width, bitmap.height, Rect(0f, 0f, 1920f, 1080f))
  val blocks = listOfNotNull(layout.title, layout.scene, layout.closing, layout.metadata)
  for (block in blocks) {
    // Inverse-map both scale extremes; every source pixel in their union is checked once at preparation.
    val mapped = listOf(.97f, 1f).map { zoom ->
      val left = 960f + (imageBounds.left - 960f) * zoom
      val top = 540f + (imageBounds.top - 540f) * zoom
      Rect((block.envelope.left - left) / (imageBounds.width * zoom) * bitmap.width,
        (block.envelope.top - top) / (imageBounds.height * zoom) * bitmap.height,
        (block.envelope.right - left) / (imageBounds.width * zoom) * bitmap.width,
        (block.envelope.bottom - top) / (imageBounds.height * zoom) * bitmap.height)
    }
    val left = floor(mapped.minOf { it.left }).toInt().coerceIn(0, bitmap.width - 1)
    val top = floor(mapped.minOf { it.top }).toInt().coerceIn(0, bitmap.height - 1)
    val right = ceil(mapped.maxOf { it.right }).toInt().coerceIn(left + 1, bitmap.width)
    val bottom = ceil(mapped.maxOf { it.bottom }).toInt().coerceIn(top + 1, bitmap.height)
    val text = block.layout.layoutInput.style.color.toArgb()
    for (y in top until bottom) for (x in left until right) {
      var pixel = pixels[y * bitmap.width + x]
      if ((pixel ushr 24) != 255) return false
      val plate = layout.panelBounds
      if (plate != null && albumBoundsContain(plate, block.envelope)) {
        val color = layout.panelColor ?: return false
        val rgb = color.toArgb()
        var blended = 0
        for (shift in 16 downTo 0 step 8) {
          val value = ((rgb ushr shift) and 255) * color.alpha + ((pixel ushr shift) and 255) * (1 - color.alpha)
          blended = blended or (value.toInt() shl shift)
        }
        pixel = blended
      }
      if (albumContrastRatio(pixel, text, theme.breathing.minAlpha) < 4.6) return false
    }
  }
  return true
}
