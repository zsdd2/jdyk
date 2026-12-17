package com.wangrizhongxian.tv

import android.graphics.Bitmap
import android.graphics.Paint
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

internal data class AlbumReferenceText(
  val raster: AlbumTextRaster,
  val pivot: Offset,
  val breathing: Boolean = false,
  val overflows: Boolean = false,
)

internal data class AlbumReferenceReadPage(val photoId: String, val source: AlbumTextPage, val text: AlbumReferenceText)

internal data class AlbumReferenceCaption(
  val title: AlbumReferenceText?,
  val description: AlbumReferenceText?,
  val closing: AlbumReferenceText?,
)

internal data class AlbumReferenceAssets(
  val background: ImageBitmap,
  val photoBackgrounds: Map<String, ImageBitmap>,
  val rasterScale: Float,
  val header: List<AlbumReferenceText>,
  val title: AlbumReferenceText?,
  val description: AlbumReferenceText?,
  val closing: AlbumReferenceText?,
  val galleryCaptions: List<AlbumReferenceCaption>,
  val galleryCards: List<ImageBitmap>,
  val galleryPhotoCards: List<ImageBitmap>,
  val galleryShadow: ImageBitmap?,
  val labels: List<AlbumReferenceText?>,
  val readingPages: List<AlbumReferenceReadPage>,
  val metadataPages: List<AlbumReferenceReadPage>,
  val sequence: AlbumReadingSequence,
  val readingText: String,
  val splitCompositions: List<AlbumSplitComposition>,
) {
  val durationMillis: Long get() = sequence.totalMillis
}

internal fun albumReferencePreviewCopy(copy: AlbumCopy): AlbumCopy {
  val lines = copy.unstructuredText?.lines() ?: return copy
  return if (lines.size == 2 && lines.all { it.isNotBlank() } &&
    albumGraphemeCount(lines[0]) <= 48 && albumGraphemeCount(lines[1]) <= 20) {
    AlbumCopy(title = lines[1], scene = lines[0])
  } else copy
}

internal fun albumReferenceReadingBounds(mode: AlbumPlaybackMode): Rect =
  Rect(108f, when (mode) { AlbumPlaybackMode.Gallery -> 884f; AlbumPlaybackMode.Split -> 840f; else -> 810f }, 1812f, 1015f)

internal fun albumReferenceReadingSequence(
  copy: AlbumCopy,
  pages: List<AlbumTextPage>,
  metadataPages: List<AlbumTextPage>,
  previewMillis: Long,
  minimumMillis: Long = 18_000,
): AlbumReadingSequence {
  val segments = mutableListOf(AlbumReadingSegment(AlbumReadingKind.First, copy.scene.ifEmpty { copy.closing }, previewMillis))
  if (pages.isEmpty() && copy.scene.isNotEmpty() && copy.closing.isNotEmpty()) {
    segments.add(AlbumReadingSegment(AlbumReadingKind.Closing, copy.closing, max(4000L, ((albumGraphemeCount(copy.closing) + 3L) / 4L) * 1000L)))
  }
  fun append(values: List<AlbumTextPage>, kind: AlbumReadingKind) {
    values.forEachIndexed { index, page ->
      segments.add(AlbumReadingSegment(kind, page.displayText, max(8000L, ((page.graphemeCount + 3L) / 4L) * 1000L), index))
    }
  }
  append(pages, AlbumReadingKind.Reading)
  append(metadataPages, AlbumReadingKind.Metadata)
  val minimum = segments.sumOf { it.durationMillis } + (segments.size - 1) * 350L
  val duration = max(18_000L, max(minimumMillis, minimum))
  segments[0] = segments[0].copy(durationMillis = segments[0].durationMillis + duration - minimum)
  return AlbumReadingSequence(segments, duration)
}

internal fun albumReferencePhotoStage(photoBottom: Float): Rect {
  val height = photoBottom.coerceIn(1f, 1080f)
  val width = height * 1920f / 1080f
  return Rect((1920f - width) / 2f, 0f, (1920f + width) / 2f, height)
}

internal fun albumReferenceGalleryMatrix(card: AlbumReferenceCard): FloatArray {
  val depth = 1750f / (1750f + card.z)
  return floatArrayOf(cos(card.angle) * depth, 0f, card.x, sin(card.angle) * .045f, depth, card.y, 0f, 0f, 1f)
}

private fun albumReferenceImage(width: Int, height: Int, scale: Float, draw: DrawScope.() -> Unit): ImageBitmap {
  val image = ImageBitmap(ceil(width * scale).toInt(), ceil(height * scale).toInt())
  CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(image), Size(width.toFloat(), height.toFloat())) {
    scale(scale, scale, Offset.Zero, draw)
  }
  return image
}

private fun albumReferenceRaster(
  layout: TextLayoutResult,
  x: Float,
  baseline: Float,
  scale: Float,
  alignment: Int = 0,
  breathing: Boolean = false,
): AlbumReferenceText {
  val left = x - layout.size.width * alignment / 2f
  val top = baseline - layout.firstBaseline
  val padding = 8f
  val image = albumReferenceImage(layout.size.width + 16, layout.size.height + 16, scale) {
    drawText(layout, topLeft = Offset(padding, padding))
  }
  return AlbumReferenceText(AlbumTextRaster(image, Offset(left - padding, top - padding), scale), Offset(x, baseline), breathing,
    layout.hasVisualOverflow || (0 until layout.lineCount).any { layout.isLineEllipsized(it) })
}

internal fun prepareAlbumReferenceAssets(
  photos: List<AlbumDecodedPhoto>,
  mode: AlbumPlaybackMode,
  layout: AlbumMeasuredLayout,
  measurer: TextMeasurer,
  actualScale: Float,
  splitSeed: Int = 0,
): AlbumReferenceAssets? {
  val main = photos.firstOrNull() ?: return null
  if (mode == AlbumPlaybackMode.SlowPan && main.width < main.height) return null
  val rasterScale = actualScale.coerceIn(.5f, 2f)
  val copy = albumReferencePreviewCopy(layout.copy)
  val originalText = layout.copy.readingText
  val photoBackgrounds = photos.filter { mode == AlbumPlaybackMode.Gallery && it.width < it.height }.mapNotNull { photo ->
    albumSoftBackground(photo.bitmap)?.let { photo.item.photoId to it }
  }.toMap()
  val overflow = linkedMapOf<String, MutableList<String>>()
  fun retain(photoId: String, text: String) {
    if (text.isNotEmpty()) overflow.getOrPut(photoId) { mutableListOf() }.add(text)
  }
  fun style(size: Float, color: Color, serif: Boolean = false, lineHeight: Float = size * 1.3f) = TextStyle(
    color = color, fontFamily = albumTypeface(if (serif) AlbumFont.Serif else AlbumFont.Sans),
    fontWeight = FontWeight.Normal, fontSize = size.sp, lineHeight = lineHeight.sp,
    platformStyle = PlatformTextStyle(includeFontPadding = false),
  )
  fun text(value: String, x: Float, baseline: Float, size: Float, color: Color, width: Float,
    serif: Boolean = false, alignment: Int = 0, breathing: Boolean = false): AlbumReferenceText? {
    if (value.isEmpty()) return null
    val measured = measurer.measure(value, style(size, color, serif), softWrap = false, maxLines = 1,
      overflow = TextOverflow.Ellipsis, constraints = Constraints(maxWidth = width.toInt().coerceAtLeast(1)), density = Density(1f))
    return albumReferenceRaster(measured, x, baseline, rasterScale, alignment, breathing)
  }
  fun metadata(item: TvPlaylistItem): String =
    listOf(item.playbackDate, item.playbackPlace).filter { it.isNotEmpty() }.joinToString(" / ")
  val slow = mode != AlbumPlaybackMode.Gallery && mode != AlbumPlaybackMode.Split
  val headerColor = if (slow) Color(0xFFF4EEDF) else Color(0xFF72776C)
  val mainMetadata = metadata(main.item)
  val leftHeader = text(if (slow) mainMetadata else "生活相册", if (slow) 108f else 96f,
    if (slow) 82f else 78f, if (slow) 25f else 24f, headerColor, 1450f)
  if (leftHeader?.overflows == true) retain(main.item.photoId, mainMetadata)
  val rightHeader = text(when (mode) { AlbumPlaybackMode.Gallery -> "空间画廊"; AlbumPlaybackMode.Split -> "动态分屏"; else -> "慢推拉" },
    if (slow) 1812f else 1824f, if (slow) 82f else 78f, if (slow) 25f else 24f, headerColor, 260f, alignment = 2)
  fun titleText(value: String): AlbumReferenceText? = when (mode) {
    AlbumPlaybackMode.Gallery -> text(value, 960f, 951f, 49f, Color(0xFF3A4035), 1728f, true, 1, true)
    AlbumPlaybackMode.Split -> text(value, 96f, 909f, 60f, Color(0xFF3C4237), 1296f, true, breathing = true)
    else -> text(value, 108f, 887f, 70f, Color(0xFFFFF4DD), 1704f, true, breathing = true)
  }
  fun descriptionText(value: String): AlbumReferenceText? = when (mode) {
    AlbumPlaybackMode.Gallery -> text(value, 960f, 1002f, 24f, Color(0xFF888B80), 1728f, alignment = 1)
    AlbumPlaybackMode.Split -> text(value, 100f, 966f, 29f, Color(0xFF7C8375), 1296f)
    else -> text(value, 112f, 949f, 30f, Color(0xFFEEE5D3), 1700f)
  }
  val title = titleText(copy.title)
  val description = descriptionText(copy.scene.ifEmpty { copy.closing })
  val closing = if (copy.closing.isEmpty()) null else descriptionText(copy.closing)
  val galleryCopies = if (mode == AlbumPlaybackMode.Gallery) photos.take(3).map { it.item.playbackCopy() } else emptyList()
  val galleryCaptions = galleryCopies.mapIndexed { index, original ->
    if (index == 0) AlbumReferenceCaption(title, description, closing) else {
      val cardCopy = albumReferencePreviewCopy(original)
      AlbumReferenceCaption(titleText(cardCopy.title), descriptionText(cardCopy.scene.ifEmpty { cardCopy.closing }),
        descriptionText(cardCopy.closing))
    }
  }
  val galleryCards = mutableListOf<ImageBitmap>()
  val galleryPhotoCards = mutableListOf<ImageBitmap>()
  val labels = mutableListOf<AlbumReferenceText?>()
  photos.take(3).forEachIndexed { index, photo ->
    val caption = photo.item.captionTitle
    val meta = metadata(photo.item)
    if (mode == AlbumPlaybackMode.Gallery) {
      val cardCaption = albumReferencePreviewCopy(galleryCopies[index]).title.ifEmpty { caption }
      val cardTitle = text(cardCaption, 30f, 50f, 29f, Color(0xFF4A4C40), 500f, true)
      val cardMetadata = text(meta, 1090f, 49f, 18f, Color(0xFF85877D), 520f, alignment = 2)
      if (cardTitle?.overflows == true) retain(photo.item.photoId, cardCaption)
      if (cardMetadata?.overflows == true) retain(photo.item.photoId, meta)
      val photoCard = albumReferenceImage(1120, 708, rasterScale) {
        drawRect(Color(0xFFFFFCF5))
        clipRect(18f, 18f, 1102f, 628f) {
          drawAlbumReferencePhoto(photo, Rect(18f, 18f, 1102f, 628f), AlbumReferenceImageMotion(1f, .5f, .5f), 1f,
            photoBackgrounds[photo.item.photoId])
        }
      }
      galleryPhotoCards.add(photoCard)
      galleryCards.add(albumReferenceImage(1120, 708, rasterScale) {
        scale(1f / rasterScale, 1f / rasterScale, Offset.Zero) { drawImage(photoCard) }
        translate(0f, 628f) {
          drawAlbumReferenceText(cardTitle, 0, true, 1f)
          drawAlbumReferenceText(cardMetadata, 0, true, 1f)
        }
      })
    }
    if (mode == AlbumPlaybackMode.Split) {
      val label = text(caption, 1458f + index * 128f, 930f,
        if (albumGraphemeCount(caption) <= 4) 24f else 18f, Color(0xFF7D8376), 112f)
      labels.add(label)
      if (label?.overflows == true) retain(photo.item.photoId, caption)
      retain(photo.item.photoId, meta)
    }
  }
  val needsBodyPages = originalText.isNotEmpty() && (copy.unstructuredText != null ||
    title?.overflows == true || description?.overflows == true || closing?.overflows == true)
  val readingBounds = albumReferenceReadingBounds(mode)
  fun pages(photoId: String, source: String): List<AlbumReferenceReadPage> {
    fun measure(value: String) = measurer.measure(value,
      style(albumReadingSpec.fontSize, Color(0xFF3C4237), lineHeight = albumReadingSpec.lineHeight),
      softWrap = false, overflow = TextOverflow.Clip,
      constraints = Constraints(maxWidth = readingBounds.width.toInt()), density = Density(1f))
    return albumPaginate(source, readingBounds.width, readingBounds.height) { value, _ ->
      val result = measure(value)
      AlbumTextMeasurement((0 until result.lineCount).maxOfOrNull { result.getLineRight(it) - result.getLineLeft(it) } ?: 0f,
        result.size.height.toFloat(), result.lineCount, result.hasVisualOverflow)
    }.map { page ->
      val result = measure(page.displayText)
      require(!result.hasVisualOverflow && result.size.height <= readingBounds.height) { "Reference reading page exceeds its safe area" }
      AlbumReferenceReadPage(photoId, page,
        albumReferenceRaster(result, readingBounds.left, readingBounds.top + result.firstBaseline, rasterScale))
    }
  }
  val readingPages = (if (needsBodyPages) pages(main.item.photoId, originalText) else emptyList()) +
    galleryCopies.drop(1).flatMapIndexed { offset, original ->
      val index = offset + 1
      val caption = galleryCaptions[index]
      if (original.unstructuredText != null || listOfNotNull(caption.title, caption.description, caption.closing).any { it.overflows })
        pages(photos[index].item.photoId, original.readingText) else emptyList()
    }
  val metadataPages = overflow.flatMap { (photoId, values) -> pages(photoId, values.distinct().joinToString("\n\n")) }
  val sequence = albumReferenceReadingSequence(copy, readingPages.map { it.source }, metadataPages.map { it.source },
    if (mode == AlbumPlaybackMode.Gallery || !needsBodyPages) 18_000 else 6000, layout.sequence.totalMillis)
  val background = albumReferenceImage(1920, 1080, rasterScale) {
    drawRect(Brush.linearGradient(0f to Color(0xFFF5F1E9), .6f to Color(0xFFEEEEE7), 1f to Color(0xFFE8E9E3),
      start = Offset.Zero, end = Offset(1920f, 1080f)))
    drawRect(Brush.radialGradient(0f to Color(0xFFFFFEF9).copy(alpha = .8f), .025f to Color(0xFFFFFEF9).copy(alpha = .8f),
      1f to Color(0xFFFFFEF9).copy(alpha = 0f),
      center = Offset(520f, 100f), radius = 1200f))
  }
  val shadow = if (mode != AlbumPlaybackMode.Gallery) null else {
    val bitmap = Bitmap.createBitmap(ceil(1312 * rasterScale).toInt(), ceil(900 * rasterScale).toInt(), Bitmap.Config.ARGB_8888)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = 0xFFFFFCF5.toInt()
      setShadowLayer(42f * rasterScale, 0f, 22f * rasterScale, 0x384A4531)
    }
    android.graphics.Canvas(bitmap).drawRect(96f * rasterScale, 96f * rasterScale, 1216f * rasterScale, 804f * rasterScale, paint)
    bitmap.asImageBitmap()
  }
  return AlbumReferenceAssets(background, photoBackgrounds, rasterScale, listOfNotNull(leftHeader, rightHeader), title, description, closing, galleryCaptions,
    galleryCards, galleryPhotoCards, shadow, labels, readingPages, metadataPages, sequence,
    listOf(originalText, main.item.captionTitle.takeIf { main.item.posterCopy == null }.orEmpty(), mainMetadata)
      .filter { it.isNotEmpty() }.distinct().joinToString("\n\n"),
    if (mode == AlbumPlaybackMode.Split) albumSplitCompositions(splitSeed, sequence.totalMillis) else emptyList())
}

private fun DrawScope.drawAlbumReferenceText(text: AlbumReferenceText?, elapsed: Long, reducedMotion: Boolean, alpha: Float) {
  if (text == null || alpha <= 0f) return
  val breathe = if (reducedMotion || !text.breathing) 0f else ((1.0 - cos(2.0 * PI * (elapsed % 6000L) / 6000.0)) / 2.0).toFloat()
  val opacity = if (text.breathing && !reducedMotion) .97f + .03f * breathe else 1f
  translate(0f, -2f * breathe) {
    scale(1f + .008f * breathe, 1f + .008f * breathe, text.pivot) {
      translate(text.raster.origin.x, text.raster.origin.y) {
        scale(1f / text.raster.scale, 1f / text.raster.scale, Offset.Zero) { drawImage(text.raster.image, alpha = alpha * opacity) }
      }
    }
  }
}

internal fun albumReferenceImageBounds(width: Int, height: Int, target: Rect, motion: AlbumReferenceImageMotion,
  fillWindow: Boolean = false): Rect =
  if (!fillWindow && width < height) albumContainedImageBounds(width, height, target)
  else albumReferenceCoverBounds(width, height, target, motion)

private fun DrawScope.drawAlbumReferencePhoto(photo: AlbumDecodedPhoto, target: Rect, motion: AlbumReferenceImageMotion, alpha: Float,
  photoBackground: ImageBitmap? = null, fillWindow: Boolean = false) {
  photoBackground?.let { image ->
    translate(target.left, target.top) {
      scale(target.width / image.width, target.height / image.height, Offset.Zero) { drawImage(image, alpha = alpha) }
    }
  }
  val bounds = albumReferenceImageBounds(photo.width, photo.height, target, motion, fillWindow)
  if (bounds.isEmpty) return
  translate(bounds.left, bounds.top) { with(photo.painter) { draw(bounds.size, alpha) } }
}

internal fun DrawScope.drawAlbumReferenceScene(
  scene: AlbumRenderedScene,
  elapsed: Long,
  authorized: Set<String>,
  alpha: Float,
  showText: Boolean,
  photoBottom: Float,
): Boolean {
  val assets = scene.referenceAssets ?: return false
  val textVisible = showText && photoBottom >= 1080f
  val stage = albumReferencePhotoStage(photoBottom)
  val primaryAllowed = scene.photos.firstOrNull()?.item?.photoId in authorized
  scale(1920f / assets.background.width, 1080f / assets.background.height, Offset.Zero) { drawImage(assets.background, alpha = alpha) }
  translate(stage.left, stage.top) {
    scale(stage.width / 1920f, stage.height / 1080f, Offset.Zero) {
      clipRect(0f, 0f, 1920f, 1080f) {
        when (scene.mode) {
          AlbumPlaybackMode.Gallery -> albumReferenceGalleryCards(elapsed, scene.reducedMotion).sortedByDescending { it.z }.forEach { card ->
            val photo = scene.photos.getOrNull(card.photoIndex) ?: return@forEach
            if (photo.item.photoId !in authorized) return@forEach
            val image = (if (textVisible) assets.galleryCards else assets.galleryPhotoCards).getOrNull(card.photoIndex) ?: return@forEach
            drawIntoCanvas { canvas ->
              canvas.save()
              canvas.nativeCanvas.concat(android.graphics.Matrix().apply { setValues(albumReferenceGalleryMatrix(card)) })
              val opacity = alpha * card.alpha
              assets.galleryShadow?.let { shadow ->
                translate(-656f, -450f) {
                  scale(1f / assets.rasterScale, 1f / assets.rasterScale, Offset.Zero) { drawImage(shadow, alpha = opacity) }
                }
              }
              translate(-560f, -354f) {
                scale(1f / assets.rasterScale, 1f / assets.rasterScale, Offset.Zero) { drawImage(image, alpha = opacity) }
              }
              canvas.restore()
            }
          }
          AlbumPlaybackMode.Split -> albumReferenceSplitPanes(elapsed, scene.reducedMotion,
            assets.splitCompositions[(if (scene.reducedMotion) 0 else (elapsed.coerceAtLeast(0) / 18_000).toInt())
              .coerceAtMost(assets.splitCompositions.lastIndex)]).forEach { pane ->
            val photo = scene.photos.getOrNull(pane.photoIndex) ?: return@forEach
            if (photo.item.photoId !in authorized) return@forEach
            val path = Path().apply { addRoundRect(RoundRect(pane.bounds, CornerRadius(15f))) }
            clipPath(path) { drawAlbumReferencePhoto(photo, pane.bounds, pane.motion, alpha * pane.alpha, fillWindow = true) }
          }
          else -> if (primaryAllowed) scene.photos.firstOrNull()?.let { photo ->
            drawAlbumReferencePhoto(photo, Rect(0f, 0f, 1920f, 1080f), albumReferenceSlowMotion(elapsed, scene.reducedMotion), alpha)
            drawRect(Brush.verticalGradient(listOf(Color(0xFF0F160E).copy(alpha = 0f), Color(0xFF0F160E).copy(alpha = .64f)), startY = 450f, endY = 1080f),
              topLeft = Offset(0f, 450f), size = Size(1920f, 630f), alpha = alpha)
            drawRect(Brush.verticalGradient(listOf(Color(0xFF141A11).copy(alpha = .28f), Color(0xFF141A11).copy(alpha = 0f)), startY = 0f, endY = 190f),
              size = Size(1920f, 190f), alpha = alpha)
          }
        }
      }
    }
  }
  if (!textVisible) return true
  if (primaryAllowed) assets.header.forEach { drawAlbumReferenceText(it, elapsed, scene.reducedMotion, alpha) }
  val frame = albumSequenceFrame(assets.sequence, elapsed, scene.reducedMotion)
  val segment = assets.sequence.segments[frame.index]
  val page = when (segment.kind) {
    AlbumReadingKind.Reading -> assets.readingPages.getOrNull(segment.pageIndex)
    AlbumReadingKind.Metadata -> assets.metadataPages.getOrNull(segment.pageIndex)
    else -> null
  }
  if (segment.kind == AlbumReadingKind.Reading || segment.kind == AlbumReadingKind.Metadata) {
    if (page != null && page.photoId in authorized) {
      val top = albumReferenceReadingBounds(scene.mode).top - 12f
      drawRect(Color(0xFFF5F1E9), Offset(0f, top), Size(1920f, 1080f - top), alpha = alpha)
      drawAlbumReferenceText(page.text, elapsed, true, alpha * frame.alpha)
    }
    return true
  }
  if (scene.mode == AlbumPlaybackMode.Gallery) {
    val (index, progress) = albumReferenceGalleryProgress(if (scene.reducedMotion) 0L else elapsed)
    fun caption(photoIndex: Int, opacity: Float) {
      if (scene.photos.getOrNull(photoIndex)?.item?.photoId !in authorized) return
      val caption = assets.galleryCaptions.getOrNull(photoIndex) ?: return
      drawAlbumReferenceText(caption.title, elapsed, scene.reducedMotion, alpha * opacity)
      drawAlbumReferenceText(if (segment.kind == AlbumReadingKind.Closing) caption.closing else caption.description,
        elapsed, scene.reducedMotion, alpha * frame.alpha * opacity)
    }
    caption(index, 1f - progress)
    if (progress > 0f) caption((index + 1) % 3, progress)
  } else if (primaryAllowed) {
    drawAlbumReferenceText(assets.title, elapsed, scene.reducedMotion, alpha)
    drawAlbumReferenceText(if (segment.kind == AlbumReadingKind.Closing) assets.closing else assets.description,
      elapsed, scene.reducedMotion, alpha * frame.alpha)
  }
  when (scene.mode) {
    AlbumPlaybackMode.Gallery -> {
      val (index, progress) = albumReferenceGalleryProgress(if (scene.reducedMotion) 0L else elapsed)
      repeat(3) { dot ->
        val active = when (dot) { index -> 1f - progress; (index + 1) % 3 -> progress; else -> 0f }
        drawCircle(Color(0xFF707D65), 3.5f, Offset(936f + dot * 24f, 1038f), alpha = alpha * (.22f + .5f * active))
      }
    }
    AlbumPlaybackMode.Split -> assets.labels.forEachIndexed { index, label ->
      if (scene.photos.getOrNull(index)?.item?.photoId in authorized) {
        drawRect(listOf(Color(0xFF8B9A78), Color(0xFFC9B48D), Color(0xFF93ABB1))[index],
          Offset(1440f + index * 128f, 919f), Size(5f, 5f), alpha = alpha)
        drawAlbumReferenceText(label, elapsed, true, alpha)
      }
    }
    else -> if (primaryAllowed) {
      drawRect(Color(0x52FFF5E1), Offset(112f, 1000f), Size(100f, 2f), alpha = alpha)
      drawRect(Color(0xFFFFF2D5), Offset(112f, 1000f), Size(35f, 2f), alpha = alpha)
    }
  }
  return true
}
