package com.wangrizhongxian.tv

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

internal data class AlbumTextRaster(val image: ImageBitmap, val origin: Offset, val scale: Float)

internal fun albumTextRasters(layout: AlbumMeasuredLayout, actualScale: Float): Map<AlbumMeasuredText, AlbumTextRaster> {
  val scale = actualScale.coerceIn(.5f, 2f)
  val padding = 16f
  // Only the three animated text blocks need textures; arbitrarily long reading pages stay static.
  return listOfNotNull(layout.title, layout.scene, layout.closing).associateWith { block ->
    val width = ceil((block.layout.size.width + padding * 2) * scale).toInt().coerceAtLeast(1)
    val height = ceil((block.layout.size.height + padding * 2) * scale).toInt().coerceAtLeast(1)
    val image = ImageBitmap(width, height)
    CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(image), Size(width.toFloat(), height.toFloat())) {
      scale(scale, scale, Offset.Zero) { drawText(block.layout, topLeft = Offset(padding, padding)) }
    }
    AlbumTextRaster(image, block.position - Offset(padding, padding), scale)
  }
}

internal fun albumSoftBackground(source: Bitmap?, containForeground: Boolean = false): ImageBitmap? {
  if (source == null) return null
  val width = 192
  val height = 108
  val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
  val canvas = android.graphics.Canvas(bitmap)
  val fit = max(width.toFloat() / source.width, height.toFloat() / source.height)
  val target = android.graphics.RectF((width - source.width * fit) / 2, (height - source.height * fit) / 2,
    (width + source.width * fit) / 2, (height + source.height * fit) / 2)
  val paint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
  canvas.drawBitmap(source, null, target, paint)
  if (containForeground) {
    val contained = albumContainedImageBounds(source.width, source.height, Rect(0f, 0f, width.toFloat(), height.toFloat()))
    target.set(contained.left, contained.top, contained.right, contained.bottom)
    canvas.drawBitmap(source, null, target, paint)
  }
  val pixels = IntArray(width * height)
  bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
  bitmap.setPixels(albumBlurPixels(pixels, width, height), 0, width, 0, 0, width, height)
  return bitmap.asImageBitmap()
}

internal fun albumTextBackdrop(
  background: ImageBitmap?,
  layout: AlbumMeasuredLayout,
  theme: AlbumTheme,
  protectedAreas: List<Rect> = emptyList(),
): ImageBitmap? {
  val primary = listOfNotNull(layout.title, layout.scene, layout.closing).map { it.envelope }.reduceOrNull { first, next ->
    Rect(min(first.left, next.left), min(first.top, next.top), max(first.right, next.right), max(first.bottom, next.bottom))
  }
  val primaryBackdrop = primary?.let {
    albumBackdropPrimaryBounds(it, layout.landscape, (layout.panelBounds?.width ?: 0f) > 1200f, theme.id)
  }
  val envelopes = listOfNotNull(primaryBackdrop, layout.metadata?.envelope) +
    (layout.readingPages + layout.metadataPages).map { it.envelope }
  if (envelopes.isEmpty()) return null
  val width = background?.width ?: 192
  val height = background?.height ?: 108
  val pixels = IntArray(width * height) { 0xFF606060.toInt() }
  background?.readPixels(pixels)
  val textEnvelopes = (listOfNotNull(layout.title, layout.scene, layout.closing, layout.metadata) +
    layout.readingPages + layout.metadataPages).map { it.envelope }
  val protected = albumBackdropProtectedAreas(protectedAreas, textEnvelopes)
  val tinted = albumBackdropPixels(pixels, width, height, envelopes, theme.id in listOf(2, 6, 8), theme.id == 9, protected)
  return Bitmap.createBitmap(tinted, width, height, Bitmap.Config.ARGB_8888).asImageBitmap()
}

internal fun albumBackdropProtectedAreas(protectedAreas: List<Rect>, textEnvelopes: List<Rect>): List<Rect> {
  val group = protectedAreas.reduceOrNull { first, next ->
    Rect(min(first.left, next.left), min(first.top, next.top), max(first.right, next.right), max(first.bottom, next.bottom))
  } ?: return protectedAreas
  val fullWidth = Rect(0f, group.top, 1920f, group.bottom)
  return if (group.width >= 1920f * .7f && textEnvelopes.all { albumBoundsSeparated(fullWidth, it, 24f) })
    listOf(fullWidth) else protectedAreas
}

internal fun albumBackdropPrimaryBounds(bounds: Rect, layoutLandscape: Boolean, bottomBand: Boolean, themeId: Int): Rect {
  if ((!layoutLandscape && bottomBand) || (layoutLandscape && (themeId == 5 || themeId == 8))) {
    return Rect(0f, bounds.top, 1920f, 1080f)
  }
  if (!layoutLandscape) return Rect(0f, 0f, bounds.right, 1080f)
  val left = bounds.center.x < 960f
  val top = bounds.center.y < 540f
  return Rect(if (left) 0f else bounds.left, if (top) 0f else bounds.top,
    if (left) bounds.right else 1920f, if (top) bounds.bottom else 1080f)
}

internal fun albumBackdropAlpha(x: Float, y: Float, envelopes: List<Rect>): Int =
  envelopes.maxOfOrNull { bounds ->
    // The solid margin keeps bilinear sampling outside the complete animated text envelope.
    val dx = max(0f, max(bounds.left - 12f - x, x - bounds.right - 12f))
    val dy = max(0f, max(bounds.top - 12f - y, y - bounds.bottom - 12f))
    val opacity = (1f - sqrt(dx * dx + dy * dy) / 240f).coerceIn(0f, 1f)
    (255f * opacity * opacity * (3f - 2f * opacity)).roundToInt()
  } ?: 0

internal fun albumBackdropSubjectOpacity(x: Float, y: Float, protectedAreas: List<Rect>): Float =
  protectedAreas.minOfOrNull { bounds ->
    val dx = max(0f, max(bounds.left - x, x - bounds.right))
    val dy = max(0f, max(bounds.top - y, y - bounds.bottom))
    val distance = (sqrt(dx * dx + dy * dy) / 24f).coerceIn(0f, 1f)
    distance * distance * (3f - 2f * distance)
  } ?: 1f

internal fun albumBackdropPixels(
  pixels: IntArray,
  width: Int,
  height: Int,
  envelopes: List<Rect>,
  darkInk: Boolean,
  monochrome: Boolean = false,
  protectedAreas: List<Rect> = emptyList(),
): IntArray {
  require(width > 0 && height > 0 && pixels.size == width * height)
  return IntArray(pixels.size) { index ->
    val x = (index % width + .5f) * 1920f / width
    val y = (index / width + .5f) * 1080f / height
    val alpha = (albumBackdropAlpha(x, y, envelopes) * albumBackdropSubjectOpacity(x, y, protectedAreas)).roundToInt()
    if (alpha == 0) 0 else {
      var tone = albumBackdropTone(pixels[index], darkInk)
      if (monochrome) {
        val grey = (((tone ushr 16) and 255) * .2126f + ((tone ushr 8) and 255) * .7152f + (tone and 255) * .0722f).roundToInt()
        tone = (grey shl 16) or (grey shl 8) or grey
      }
      (alpha shl 24) or (tone and 0xFFFFFF)
    }
  }
}

internal fun albumBlurPixels(pixels: IntArray, width: Int, height: Int): IntArray {
  require(width > 0 && height > 0 && pixels.size == width * height)
  var source = pixels
  // A tiny, two-pass blur is prepared once per photo, including on Android 6–11.
  for (horizontal in listOf(true, false)) {
    val output = IntArray(source.size)
    for (y in 0 until height) for (x in 0 until width) {
      var red = 0; var green = 0; var blue = 0
      for (offset in -4..4) {
        val px = if (horizontal) (x + offset).coerceIn(0, width - 1) else x
        val py = if (horizontal) y else (y + offset).coerceIn(0, height - 1)
        val color = source[py * width + px]
        red += (color ushr 16) and 255; green += (color ushr 8) and 255; blue += color and 255
      }
      output[y * width + x] = (255 shl 24) or ((red / 9) shl 16) or ((green / 9) shl 8) or (blue / 9)
    }
    source = output
  }
  return source
}
