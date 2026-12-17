package com.wangrizhongxian.tv

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

internal data class AlbumMeasuredText(
  val layout: TextLayoutResult,
  val position: Offset,
  val envelope: Rect,
  val sourceText: String,
  val pivot: Offset,
)

internal data class AlbumMeasuredLayout(
  val photoBounds: Rect,
  val panelBounds: Rect?,
  val title: AlbumMeasuredText?,
  val scene: AlbumMeasuredText?,
  val closing: AlbumMeasuredText?,
  val metadata: AlbumMeasuredText?,
  val readingPages: List<AlbumMeasuredText>,
  val metadataPages: List<AlbumMeasuredText>,
  val sequence: AlbumReadingSequence,
  val kind: AlbumTextLayout,
  val vertical: Boolean,
  val panelColor: Color?,
  val copy: AlbumCopy,
  val poster: Boolean = false,
  val landscape: Boolean = false,
)

internal fun selectAlbumMeasuredTheme(
  themes: List<AlbumTheme>,
  prepare: (AlbumTheme) -> AlbumMeasuredLayout,
): Pair<AlbumTheme, AlbumMeasuredLayout> {
  var fallback: Pair<AlbumTheme, AlbumMeasuredLayout>? = null
  for (theme in themes) {
    val candidate = theme to prepare(theme)
    if (candidate.second.kind == AlbumTextLayout.Themed) return candidate
    if (fallback == null) fallback = candidate
  }
  return requireNotNull(fallback)
}

private val albumSerif = FontFamily(
  Font(R.font.noto_serif_sc_regular, FontWeight.Normal),
  Font(R.font.noto_serif_sc_medium, FontWeight.Medium),
)
private val albumHandwriting = FontFamily(Font(R.font.shangshou_zhuiguang))
internal fun albumTypeface(font: AlbumFont): FontFamily = when (font) {
  AlbumFont.Serif -> albumSerif
  AlbumFont.Handwriting -> albumHandwriting
  AlbumFont.Sans -> FontFamily.SansSerif
}

internal fun albumTextStyle(
  spec: AlbumTextSpec,
  font: AlbumFont,
  color: Color,
  weight: Int = 400,
  align: TextAlign = TextAlign.Left,
  shadow: Shadow? = null,
): TextStyle = TextStyle(
  color = color,
  fontFamily = albumTypeface(font),
  fontWeight = FontWeight(weight),
  fontSize = spec.fontSize.sp,
  lineHeight = spec.lineHeight.sp,
  letterSpacing = spec.letterSpacing.sp,
  textAlign = align,
  platformStyle = PlatformTextStyle(includeFontPadding = false),
  shadow = shadow,
)

internal val albumInformationPhotoBounds = Rect(1008f, 54f, 1824f, 1026f)
internal val albumInformationPanelBounds = Rect(128f, 294f, 920f, 972f)
internal val albumMultiPhotoBounds = Rect(96f, 54f, 1824f, 720f)
internal val albumMultiTextBounds = Rect(96f, 744f, 1824f, 1026f)
internal val albumCanvasBounds = Rect(0f, 0f, 1920f, 1080f)
private val albumScreenSafeBounds = Rect(96f, 54f, 1824f, 1026f)

internal fun albumContainedImageBounds(width: Int, height: Int, slot: Rect): Rect {
  if (width <= 0 || height <= 0) return Rect.Zero
  val scale = min(slot.width / width, slot.height / height)
  // Float multiplication can slightly exceed a fitting edge; keep the image inside its slot.
  val horizontalInset = max(0f, (slot.width - width * scale) / 2)
  val verticalInset = max(0f, (slot.height - height * scale) / 2)
  return Rect(slot.left + horizontalInset, slot.top + verticalInset,
    slot.right - horizontalInset, slot.bottom - verticalInset)
}

internal fun albumAnimatedEnvelope(
  bounds: Rect,
  pivot: Offset,
  theme: AlbumTheme,
  description: Boolean = false,
  static: Boolean = false,
): Rect {
  val margin = if (description) 12f else 24f
  val motion = theme.breathing
  val moves = !static && (!description || motion.descriptionMotion != AlbumDescriptionMotion.Static)
  val scales = moves && !(description && theme.id == 6)
  val scale = if (scales) max(motion.maxScale, if (motion.entryBounce && !description) 1.008f else 1f) else 1f
  val float = if (moves) max(motion.floatPixels, if (motion.entryBounce && !description) 2f else 0f) else 0f
  val entry = if (static) 0f else motion.entryFloatPixels
  val scaled = Rect(
    pivot.x + (bounds.left - pivot.x) * scale,
    pivot.y + (bounds.top - pivot.y) * scale,
    pivot.x + (bounds.right - pivot.x) * scale,
    pivot.y + (bounds.bottom - pivot.y) * scale,
  )
  return Rect(min(bounds.left, scaled.left) - margin, min(bounds.top, scaled.top - float) - margin,
    max(bounds.right, scaled.right) + margin, max(bounds.bottom + entry, scaled.bottom) + margin)
}

internal fun albumBoundsContain(container: Rect, content: Rect): Boolean =
  content.left >= container.left && content.top >= container.top &&
    content.right <= container.right && content.bottom <= container.bottom

internal fun albumBoundsSeparated(first: Rect, second: Rect, gap: Float = 24f): Boolean =
  first.right + gap <= second.left || second.right + gap <= first.left ||
    first.bottom + gap <= second.top || second.bottom + gap <= first.top

internal fun albumTextEnvelopesFit(groups: List<List<Rect>>, safe: Rect, photoBounds: Rect? = null): Boolean =
  groups.all { group ->
    group.all { albumBoundsContain(safe, it) && (photoBounds == null || albumBoundsSeparated(photoBounds, it)) } &&
      group.indices.all { a -> (a + 1 until group.size).all { b -> albumBoundsSeparated(group[a], group[b]) } }
  }

internal fun albumOverlayAllowed(
  hint: TvCompositionHint?,
  imageWidth: Int,
  imageHeight: Int,
  declaredWidth: Int,
  declaredHeight: Int,
  envelopes: List<Rect>,
): Boolean {
  if (hint == null || hint.textRegions.isEmpty() || hint.textRegions.size > 3 || hint.protectedRegions.size > 8 ||
    imageWidth <= 0 || imageHeight <= 0 || declaredWidth <= 0 || declaredHeight <= 0) return false
  if (abs(imageWidth.toDouble() / imageHeight / (declaredWidth.toDouble() / declaredHeight) - 1) > .02) return false
  fun valid(region: TvSafeArea): Boolean = listOf(region.x, region.y, region.w, region.h).all { it.isFinite() } &&
    region.x >= 0 && region.y >= 0 && region.w > 0 && region.h > 0 && region.x + region.w <= 1 && region.y + region.h <= 1
  if (!(hint.textRegions + hint.protectedRegions).all(::valid)) return false
  val image = albumContainedImageBounds(imageWidth, imageHeight, albumCanvasBounds)
  fun mapped(region: TvSafeArea) = Rect(image.left + region.x * image.width, image.top + region.y * image.height,
    image.left + (region.x + region.w) * image.width, image.top + (region.y + region.h) * image.height)
  fun contracted(region: Rect) = Rect(
    image.center.x + (region.left - image.center.x) * .97f,
    image.center.y + (region.top - image.center.y) * .97f,
    image.center.x + (region.right - image.center.x) * .97f,
    image.center.y + (region.bottom - image.center.y) * .97f,
  )
  val available = hint.textRegions.map { region ->
    val end = mapped(region)
    val start = contracted(end)
    Rect(max(start.left, end.left), max(start.top, end.top), min(start.right, end.right), min(start.bottom, end.bottom))
  }
  val protected = hint.protectedRegions.map { region ->
    val end = mapped(region)
    val start = contracted(end)
    Rect(min(start.left, end.left), min(start.top, end.top), max(start.right, end.right), max(start.bottom, end.bottom))
  }
  return envelopes.all { envelope ->
    albumBoundsContain(albumScreenSafeBounds, envelope) && available.any { albumBoundsContain(it, envelope) } &&
      protected.all { albumBoundsSeparated(it, envelope) }
  }
}

internal fun albumReadableSpec(spec: AlbumTextSpec, minimumPixels: Float, actualScale: Float): AlbumTextSpec {
  val size = max(spec.fontSize, minimumPixels / actualScale.coerceAtLeast(.01f))
  return spec.copy(fontSize = size, lineHeight = ceil(spec.lineHeight * size / spec.fontSize))
}

internal fun albumLandscapeTextOffset(
  hint: TvCompositionHint?, imageWidth: Int, imageHeight: Int, declaredWidth: Int, declaredHeight: Int,
  envelopes: List<Rect>,
): Offset? {
  if (imageWidth <= imageHeight || envelopes.isEmpty()) return null
  val top = envelopes.minOf { it.top }
  val bottom = envelopes.maxOf { it.bottom }
  return listOf(Offset(0f, albumScreenSafeBounds.bottom - bottom), Offset(0f, albumScreenSafeBounds.top - top))
    .firstOrNull { offset -> albumTextAvoidsSubjects(hint, imageWidth, imageHeight, declaredWidth, declaredHeight,
      envelopes.map { it.translate(offset) }) }
}

internal fun albumTextAvoidsSubjects(
  hint: TvCompositionHint?, imageWidth: Int, imageHeight: Int, declaredWidth: Int, declaredHeight: Int,
  envelopes: List<Rect>,
): Boolean {
  if (envelopes.isEmpty()) return false
  val protected = albumProtectedSubjectBounds(hint, imageWidth, imageHeight, declaredWidth, declaredHeight) ?: return false
  return envelopes.all { envelope -> albumBoundsContain(albumScreenSafeBounds, envelope) &&
    protected.all { albumBoundsSeparated(it, envelope) } }
}

internal fun albumProtectedSubjectBounds(
  hint: TvCompositionHint?, imageWidth: Int, imageHeight: Int, declaredWidth: Int, declaredHeight: Int,
): List<Rect>? {
  if (hint == null || imageWidth <= 0 || imageHeight <= 0 || declaredWidth <= 0 || declaredHeight <= 0 ||
    hint.protectedRegions.size > 8 || hint.textRegions.size > 3 ||
    (hint.protectedRegions.isEmpty() && hint.textRegions.isEmpty())) return null
  if (abs(imageWidth.toDouble() / imageHeight / (declaredWidth.toDouble() / declaredHeight) - 1) > .02) return null
  if ((hint.textRegions + hint.protectedRegions).any { region ->
      !listOf(region.x, region.y, region.w, region.h).all { it.isFinite() } ||
        region.x < 0 || region.y < 0 || region.w <= 0 || region.h <= 0 || region.x + region.w > 1 || region.y + region.h > 1
    }) return null
  val image = albumContainedImageBounds(imageWidth, imageHeight, albumCanvasBounds)
  return hint.protectedRegions.map { region ->
    val end = Rect(image.left + region.x * image.width, image.top + region.y * image.height,
      image.left + (region.x + region.w) * image.width, image.top + (region.y + region.h) * image.height)
    val start = Rect(image.center.x + (end.left - image.center.x) * .97f, image.center.y + (end.top - image.center.y) * .97f,
      image.center.x + (end.right - image.center.x) * .97f, image.center.y + (end.bottom - image.center.y) * .97f)
    Rect(min(start.left, end.left), min(start.top, end.top), max(start.right, end.right), max(start.bottom, end.bottom))
  }
}

internal fun albumUsesLandscapeCanvas(mode: AlbumPlaybackMode, width: Int, height: Int, compact: Boolean): Boolean =
  mode == AlbumPlaybackMode.SlowPan && width > height && height > 0 && !compact

internal fun albumPosterTextPlan(copy: AlbumCopy, theme: AlbumTheme): AlbumTextPlan {
  val original = albumTextPlan(copy, theme.id)
  if (original.kind == AlbumTextLayout.Reading) return original
  if (original.vertical) return original.copy(kind = AlbumTextLayout.Information)
  val titleCount = albumGraphemeCount(copy.title)
  val titleSize = when {
    titleCount >= 17 -> 56f
    titleCount <= 6 -> theme.titleSize
    titleCount <= 12 -> min(theme.titleSize, 72f)
    else -> min(theme.titleSize, 64f)
  }
  return AlbumTextPlan(AlbumTextLayout.Information,
    AlbumTextSpec(titleSize, if (titleCount >= 17) 76f else ceil(titleSize * theme.titleLineHeightFactor),
      if (titleCount == 0) 0 else if (titleCount <= 6) 1 else 2, if (titleCount >= 17) 12 else 8, titleSize * theme.titleTracking),
    AlbumTextSpec(theme.descriptionSize, ceil(theme.descriptionSize * theme.descriptionLineHeightFactor), 2, 18,
      theme.descriptionSize * theme.descriptionTracking))
}

private data class AlbumThemeAnchors(val title: Rect, val description: Rect, val metadata: Rect, val align: TextAlign = TextAlign.Left)
private fun albumThemeAnchors(id: Int): AlbumThemeAnchors {
  fun rect(x: Float, y: Float, w: Float, h: Float) = Rect(x * 19.2f, y * 10.8f, (x + w) * 19.2f, (y + h) * 10.8f)
  return when (id) {
    2 -> AlbumThemeAnchors(rect(5f, 16f, 43f, 27f), rect(5f, 47f, 43f, 5f), rect(5f, 5f, 49f, 4f))
    3 -> AlbumThemeAnchors(rect(7f, 12f, 7f, 58f), rect(20f, 28f, 4f, 36f), rect(5f, 86f, 50f, 5f))
    4 -> AlbumThemeAnchors(rect(60f, 36f, 35f, 28f), rect(61f, 69f, 34f, 6f), rect(59f, 86f, 36f, 5f))
    5 -> AlbumThemeAnchors(rect(14f, 75f, 72f, 10f), rect(20f, 87f, 60f, 5f), rect(5f, 5f, 55f, 4f), TextAlign.Center)
    6 -> AlbumThemeAnchors(rect(5f, 24f, 56f, 13f), rect(5f, 40f, 50f, 6f), rect(5f, 5f, 57f, 4f))
    7 -> AlbumThemeAnchors(rect(5f, 11f, 40f, 14f), rect(5f, 30f, 50f, 6f), rect(5f, 86f, 53f, 5f))
    8 -> AlbumThemeAnchors(rect(6f, 79f, 51f, 9f), rect(6f, 89f, 51f, 5f), rect(61f, 89f, 34f, 5f))
    9 -> AlbumThemeAnchors(rect(62f, 31f, 33f, 12f), rect(62f, 48f, 33f, 6f), rect(65f, 63f, 30f, 5f))
    else -> AlbumThemeAnchors(rect(5f, 61f, 46f, 22f), rect(5f, 84f, 46f, 5f), rect(5f, 5f, 50f, 4f))
  }
}

internal fun buildAlbumMeasuredLayout(
  item: TvPlaylistItem,
  theme: AlbumTheme,
  mode: AlbumPlaybackMode,
  imageWidth: Int,
  imageHeight: Int,
  measurer: TextMeasurer,
  intervalMillis: Long,
  compact: Boolean = false,
  actualScale: Float = 1f,
  allowOverlay: Boolean = true,
): AlbumMeasuredLayout {
  val copy = item.playbackCopy()
  if (item.silent) {
    return AlbumMeasuredLayout(albumCanvasBounds, null, null, null, null, null, emptyList(), emptyList(),
      albumReadingSequence(copy, userIntervalMillis = intervalMillis), AlbumTextLayout.Information, false, null, copy)
  }
  val requested = albumTextPlan(copy, theme.id)
  val darkInk = theme.id in listOf(2, 6, 8)
  val titleShadow = Shadow(Color.Black.copy(alpha = if (darkInk) .08f else .18f), Offset(0f, 1f), 3f)
  val descriptionShadow = Shadow(Color.Black.copy(alpha = if (darkInk) .06f else .12f), Offset(0f, 1f), 2f)
  val metadataColor = Color(theme.descriptionColor)
  val readingSpec = if (compact) albumReadableSpec(albumReadingSpec, 16f, actualScale) else albumReadingSpec
  val themedMetadata = albumMetadataSpec.copy(fontSize = if (theme.id <= 7) 23f else 22f)
  val metadataSpec = if (compact) albumReadableSpec(themedMetadata, 12f, actualScale) else themedMetadata
  val date = item.playbackDate
  val place = item.playbackPlace
  val metadataText = listOf(date, place).filter { it.isNotEmpty() }.joinToString("\n")
  val descriptionFont = if (theme.id == 3) AlbumFont.Serif else AlbumFont.Sans

  fun measure(display: String, spec: AlbumTextSpec, width: Float, font: AlbumFont, color: Color,
    weight: Int = 400, align: TextAlign = TextAlign.Left, shadow: Shadow? = null): TextLayoutResult = measurer.measure(
    text = AnnotatedString(display), style = albumTextStyle(spec, font, color, weight, align, shadow),
    overflow = TextOverflow.Clip, softWrap = false, maxLines = Int.MAX_VALUE,
    constraints = Constraints(minWidth = floor(width).toInt().coerceAtLeast(1), maxWidth = floor(width).toInt().coerceAtLeast(1)),
    density = Density(1f, 1f),
  )
  fun fits(layout: TextLayoutResult, spec: AlbumTextSpec, width: Float, height: Float): Boolean =
    !layout.hasVisualOverflow && layout.lineCount <= spec.maxLines &&
      (0 until layout.lineCount).all { layout.getLineRight(it) - layout.getLineLeft(it) <= width } &&
      max(layout.size.height.toFloat(), layout.lineCount * spec.lineHeight) <= height
  fun block(source: String, spec: AlbumTextSpec, width: Float, height: Float, x: Float, y: Float,
    title: Boolean = false, align: TextAlign = TextAlign.Left, literal: Boolean = false, static: Boolean = false,
    metadata: Boolean = false): AlbumMeasuredText? {
    if (source.isEmpty()) return null
    val options = if (literal) listOf(source) else albumLineCandidates(source, spec.maxLines, spec.maxGraphemesPerLine,
      preferredLines = if (title) spec.maxLines else min(spec.maxLines, ceil(albumGraphemeCount(source) / 18f).toInt())).map { it.joinToString("\n") }
    for (display in options) {
      val layout = measure(display, spec, width, if (title) theme.titleFont else if (metadata) AlbumFont.Sans else descriptionFont,
        if (title) Color(theme.titleColor) else if (metadata) metadataColor else Color(theme.descriptionColor),
        if (title) theme.titleWeight else 400, align, if (static) null else if (title) titleShadow else descriptionShadow)
      if (!fits(layout, spec, width, height)) continue
      val left = (0 until layout.lineCount).minOfOrNull { layout.getLineLeft(it) } ?: 0f
      val right = (0 until layout.lineCount).maxOfOrNull { layout.getLineRight(it) } ?: 0f
      val bounds = Rect(x + left, y, x + right, y + max(layout.size.height.toFloat(), layout.lineCount * spec.lineHeight))
      val pivot = Offset(when (align) { TextAlign.Center -> x + width / 2; TextAlign.Right -> x + width; else -> x }, bounds.center.y)
      return AlbumMeasuredText(layout, Offset(x, y), albumAnimatedEnvelope(bounds, pivot, theme, !title, static), source, pivot)
    }
    return null
  }
  fun moved(text: AlbumMeasuredText?, x: Float = 0f, y: Float = 0f): AlbumMeasuredText? = text?.let {
    it.copy(position = it.position + Offset(x, y), envelope = it.envelope.translate(Offset(x, y)), pivot = it.pivot + Offset(x, y))
  }
  fun paged(text: String, fixedMetadata: AlbumMeasuredText? = null): Pair<List<AlbumTextPage>, List<AlbumMeasuredText>> {
    val area = albumInformationPanelBounds
    val width = area.width - 48f
    val height = min(area.height - 96f, fixedMetadata?.let { it.envelope.top - 24f - 12f - (area.top + 36f) } ?: Float.MAX_VALUE)
    val pages = albumPaginate(text, width, height) { value, _ ->
      val layout = measure(value, readingSpec, width, descriptionFont, Color(theme.descriptionColor))
      AlbumTextMeasurement((0 until layout.lineCount).maxOfOrNull { layout.getLineRight(it) - layout.getLineLeft(it) } ?: 0f,
        max(layout.size.height.toFloat(), layout.lineCount * readingSpec.lineHeight), layout.lineCount, layout.hasVisualOverflow)
    }
    val measured = pages.map { page ->
      requireNotNull(block(page.displayText, readingSpec, width, height, area.left + 24f, area.top + 36f, literal = true, static = true))
        .copy(sourceText = page.sourceText)
    }
    return pages to measured
  }
  fun arranged(plan: AlbumTextPlan, information: Boolean, bottomBand: Boolean = false, inlineBand: Boolean = false): AlbumMeasuredLayout? {
    val anchors = albumThemeAnchors(theme.id)
    val panel = if (bottomBand) albumMultiTextBounds else albumInformationPanelBounds
    val photoBounds = if (information) {
      if (bottomBand) albumMultiPhotoBounds else albumInformationPhotoBounds
    } else albumCanvasBounds
    val titleSpec = if (compact) albumReadableSpec(plan.title, 28f, actualScale) else plan.title
    val descriptionSpec = if (compact) albumReadableSpec(plan.description, 16f, actualScale) else plan.description
    val bandHeight = if (max(albumGraphemeCount(copy.scene), albumGraphemeCount(copy.closing)) > 18) 344f else 296f
    val vertical = plan.vertical && !bottomBand && !compact
    val titleX = if (information) panel.left + 24f else anchors.title.left + 24f
    val titleY = if (information) panel.top + 36f else if (theme.id == 8) 1080f - bandHeight + 36f else anchors.title.top + 24f
    val titleWidth = if (vertical && information) 120f else if (inlineBand) 670f else if (bottomBand) 1200f else if (information) panel.width - 48f else max(76f, anchors.title.width - 48f)
    val align = if (bottomBand && theme.id == 5) TextAlign.Center else if (information) TextAlign.Left else anchors.align
    var title = block(copy.title, titleSpec, titleWidth, 700f, titleX, titleY, title = true, align = align)
    if (copy.title.isNotEmpty() && title == null) return null
    val descriptionX = if (inlineBand) (title?.envelope?.right ?: titleX) + 36f else if (vertical && information) titleX + 200f else if (information) titleX else anchors.description.left + 12f
    val descriptionY = if (inlineBand) titleY + (titleSpec.lineHeight - descriptionSpec.lineHeight) / 2 else if (vertical) { if (information) titleY + 90f else anchors.description.top + 12f } else
      (title?.envelope?.bottom ?: titleY - 36f) + 40f
    val descriptionWidth = if (inlineBand) 1452f - descriptionX else if (vertical && information) 64f else if (bottomBand) titleWidth else if (information) panel.width - 48f else max(30f, anchors.description.width - 24f)
    var scene = block(copy.scene, descriptionSpec, descriptionWidth, 700f, descriptionX, descriptionY, align = align)
    var closing = block(copy.closing, descriptionSpec, descriptionWidth, 700f, descriptionX, descriptionY, align = align)
    if ((copy.scene.isNotEmpty() && scene == null) || (copy.closing.isNotEmpty() && closing == null)) return null
    var descriptionBottom = max(scene?.envelope?.bottom ?: titleY, closing?.envelope?.bottom ?: titleY)
    if (vertical) descriptionBottom = max(descriptionBottom, title?.envelope?.bottom ?: titleY)
    val bottomLimit = if (information) panel.bottom - 110f else albumScreenSafeBounds.bottom
    if (!information && descriptionBottom > bottomLimit) {
      val shift = bottomLimit - descriptionBottom
      title = moved(title, y = shift); scene = moved(scene, y = shift); closing = moved(closing, y = shift)
      descriptionBottom += shift
    }
    val metaX = if (bottomBand) 1512f else if (information) panel.left + 24f else anchors.metadata.left + 12f
    val metaY = if (bottomBand) panel.top + 48f else if (information) max(panel.top + 24f, descriptionBottom + 36f) else {
      val sameColumn = theme.id == 4 || theme.id == 9
      if (sameColumn) max(anchors.metadata.top + 12f, descriptionBottom + 36f) else anchors.metadata.top + 12f
    }
    val metaWidth = if (bottomBand) 288f else if (information) panel.width - 48f else anchors.metadata.width - 24f
    var metadata = block(metadataText, metadataSpec, metaWidth, 90f, metaX, metaY, literal = true, static = true, metadata = true)
    var extraMetadata = ""
    if (metadataText.isNotEmpty() && metadata == null) {
      if (!information || bottomBand) return null
      metadata = block(date, metadataSpec, metaWidth, 90f, metaX, metaY, literal = true, static = true, metadata = true)
      extraMetadata = if (date.isNotEmpty() && metadata == null) metadataText else place
    }
    if (extraMetadata.isNotEmpty() && metadata != null) {
      metadata = moved(metadata, y = panel.bottom - metadata.envelope.bottom)
      if (metadata!!.envelope.top - 24f - 12f - (panel.top + 36f) < readingSpec.lineHeight) {
        metadata = null
        extraMetadata = metadataText
      }
    }
    if (!information && metadata != null && metadata.envelope.bottom > albumScreenSafeBounds.bottom) {
      metadata = moved(metadata, y = albumScreenSafeBounds.bottom - metadata.envelope.bottom)
    }
    val activeGroups = listOf(listOfNotNull(title, scene, metadata), listOfNotNull(title, closing, metadata))
    val envelopes = activeGroups.flatten().map { it.envelope }.distinct()
    val safe = if (information) panel else albumScreenSafeBounds
    if (!albumTextEnvelopesFit(activeGroups.map { group -> group.map { it.envelope } }, safe,
        if (information) photoBounds else null)) return null
    val directOverlay = !information && albumOverlayAllowed(item.compositionHint, imageWidth, imageHeight, item.mediaWidth, item.mediaHeight, envelopes)
    if (!information && !directOverlay &&
      !(albumUsesLandscapeCanvas(mode, imageWidth, imageHeight, compact) &&
        albumTextAvoidsSubjects(item.compositionHint, imageWidth, imageHeight, item.mediaWidth, item.mediaHeight, envelopes))) return null
    val textBackdrop = information || !directOverlay || !allowOverlay || theme.id == 8
    val (metadataPageSources, metadataPages) = paged(extraMetadata, metadata)
    return AlbumMeasuredLayout(
      photoBounds,
      if (information) panel else if (theme.id == 8) Rect(0f, 1080f - bandHeight, 1920f, 1080f) else null,
      title, scene, closing, metadata, emptyList(), metadataPages,
      albumReadingSequence(copy, metadataPages = metadataPageSources, userIntervalMillis = intervalMillis),
      if (information) AlbumTextLayout.Information else AlbumTextLayout.Themed, vertical,
      null, copy, poster = textBackdrop, landscape = !information && textBackdrop,
    )
  }
  if (!compact && item.compositionHint != null && mode != AlbumPlaybackMode.Gallery && mode != AlbumPlaybackMode.Split && requested.kind == AlbumTextLayout.Themed) {
    arranged(requested, false)?.let { return it }
  }
  if (requested.kind != AlbumTextLayout.Reading) {
    val information = albumPosterTextPlan(copy, theme)
    if (albumUsesLandscapeCanvas(mode, imageWidth, imageHeight, compact) && albumGraphemeCount(copy.title) <= 12) {
      val size = min(information.title.fontSize, theme.titleSize)
      val landscapePlan = information.copy(title = information.title.copy(fontSize = size, lineHeight = ceil(size * theme.titleLineHeightFactor)))
      val candidates = listOfNotNull(arranged(landscapePlan, true, bottomBand = true),
        arranged(landscapePlan, true, bottomBand = true, inlineBand = true))
      for (wide in candidates) {
        val blocks = listOfNotNull(wide.title, wide.scene, wide.closing, wide.metadata)
        val offset = albumLandscapeTextOffset(item.compositionHint, imageWidth, imageHeight, item.mediaWidth, item.mediaHeight,
          blocks.map { it.envelope })
        if (offset != null) {
          val shifted = blocks.map { it.envelope.translate(offset) }
          return wide.copy(photoBounds = albumCanvasBounds,
            panelBounds = Rect(0f, shifted.minOf { it.top }, 1920f, shifted.maxOf { it.bottom }),
            title = moved(wide.title, y = offset.y), scene = moved(wide.scene, y = offset.y),
            closing = moved(wide.closing, y = offset.y), metadata = moved(wide.metadata, y = offset.y), landscape = true)
        }
      }
      candidates.firstOrNull()?.let { return it }
    }
    if (!compact && (mode == AlbumPlaybackMode.Gallery || mode == AlbumPlaybackMode.Split) && albumGraphemeCount(copy.title) <= 12) {
      arranged(information, true, bottomBand = true)?.let { return it }
      arranged(information, true, bottomBand = true, inlineBand = true)?.let { return it }
    }
    arranged(information, true)?.let { return it }
  }
  val (pageSources, readingPages) = paged(copy.readingText)
  val (metadataPageSources, metadataPages) = paged(metadataText)
  return AlbumMeasuredLayout(albumInformationPhotoBounds, albumInformationPanelBounds, null, null, null, null,
    readingPages, metadataPages, albumReadingSequence(copy, pageSources, metadataPageSources, intervalMillis),
    AlbumTextLayout.Reading, false, null, copy, poster = true)
}
