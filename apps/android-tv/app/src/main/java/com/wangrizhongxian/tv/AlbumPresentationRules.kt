package com.wangrizhongxian.tv

import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min

internal data class AlbumCopy(
  val title: String = "",
  val scene: String = "",
  val closing: String = "",
  val unstructuredText: String? = null,
) {
  val readingText: String
    get() = unstructuredText ?: listOf(scene, title, closing).filter { it.isNotEmpty() }.joinToString("\n\n")
}

internal fun TvPlaylistItem.playbackCopy(): AlbumCopy {
  // In legacy copy the scene precedes the title. A curated line always follows it.
  posterCopy?.let { return AlbumCopy(title = it.title, closing = it.line) }
  return albumCopy(aiComment, narrationVariants.map {
    AlbumCopy(it.handwrittenThought, it.sceneDescription, it.lyricalClosure)
  }, fallbackText = captionText)
}

internal fun albumCopy(
  savedText: String,
  variants: List<AlbumCopy>,
  structured: AlbumCopy? = null,
  fallbackText: String = "",
): AlbumCopy {
  if (savedText.isNotBlank()) {
    variants.firstOrNull { listOf(it.scene, it.title, it.closing).joinToString("\n") == savedText }
      ?.let { return it }
    if (structured != null && listOf(structured.scene, structured.title, structured.closing).joinToString("\n") == savedText) {
      return structured
    }
    val lines = savedText.split("\n")
    if (lines.size == 3) return AlbumCopy(title = lines[1], scene = lines[0], closing = lines[2])
    return AlbumCopy(unstructuredText = savedText)
  }
  return structured ?: variants.firstOrNull() ?: AlbumCopy(unstructuredText = fallbackText.takeIf { it.isNotEmpty() })
}

internal enum class AlbumPlaybackMode {
  Auto, SlowPan, Gallery, Split, StaticPoster, StaticOriginal;

  val isStatic: Boolean get() = this == StaticPoster || this == StaticOriginal
}

internal fun albumPlaybackMode(
  requested: AlbumPlaybackMode,
  visitOrdinal: Long,
  readyPhotoCount: Int,
  wideEnough: Boolean = true,
): AlbumPlaybackMode {
  if (requested.isStatic) return requested
  val mode = if (requested == AlbumPlaybackMode.Auto) {
    when (((visitOrdinal % 5) + 5) % 5) {
      2L -> AlbumPlaybackMode.Gallery
      4L -> AlbumPlaybackMode.Split
      else -> AlbumPlaybackMode.SlowPan
    }
  } else requested
  return if (readyPhotoCount < 3 || !wideEnough) AlbumPlaybackMode.SlowPan else mode
}

internal enum class AlbumFont { Serif, Sans, Handwriting }
internal enum class AlbumDescriptionMotion { Static, Delayed, Grouped }

internal data class AlbumBreathing(
  val cycleMillis: Long,
  val maxScale: Float,
  val floatPixels: Float,
  val minAlpha: Float,
  val descriptionMotion: AlbumDescriptionMotion = AlbumDescriptionMotion.Static,
  val descriptionDelayMillis: Long = 0,
  val entryMillis: Long = 550,
  val entryFloatPixels: Float = 6f,
  val entryBounce: Boolean = false,
)

internal data class AlbumBreathingFrame(val scale: Float, val translationY: Float, val alpha: Float)

internal fun albumBreathingFrame(
  theme: AlbumTheme,
  elapsedMillis: Long,
  description: Boolean = false,
  reducedMotion: Boolean = false,
): AlbumBreathingFrame {
  val motion = theme.breathing
  if (reducedMotion || (description && motion.descriptionMotion == AlbumDescriptionMotion.Static)) {
    return AlbumBreathingFrame(1f, 0f, 1f)
  }
  val elapsed = (elapsedMillis - if (description) motion.descriptionDelayMillis else 0).coerceAtLeast(0)
  val peak = ((1 - cos(2 * PI * (elapsed % motion.cycleMillis) / motion.cycleMillis)) / 2).toFloat()
  val subtleDescription = description && theme.id == 6
  val scale = if (subtleDescription) 1f else motion.maxScale
  val alpha = if (subtleDescription) .99f else motion.minAlpha
  return AlbumBreathingFrame(1f + (scale - 1f) * peak, -motion.floatPixels * peak, 1f - (1f - alpha) * peak)
}

internal data class AlbumTheme(
  val id: Int,
  val name: String,
  val titleFont: AlbumFont,
  val titleSize: Float,
  val descriptionSize: Float,
  val titleLineHeightFactor: Float,
  val descriptionLineHeightFactor: Float,
  val breathing: AlbumBreathing,
  val titleColor: Long,
  val descriptionColor: Long,
  val accentColor: Long,
  val titleWeight: Int = 400,
  val titleTracking: Float = .015f,
  val descriptionTracking: Float = .02f,
)

internal val albumThemes = listOf(
  AlbumTheme(1, "温柔宋体", AlbumFont.Serif, 68f, 28f, 1.36f, 1.55f, AlbumBreathing(5000, 1.012f, 2f, .97f), 0xFFFFF4DF, 0xFFF2EADD, 0xFFB89A68, 500),
  AlbumTheme(2, "海风留白", AlbumFont.Sans, 76f, 28f, 1.38f, 1.55f, AlbumBreathing(5000, 1.008f, 2f, .97f), 0xFF29465C, 0xFF304858, 0xFF769EB0, 300, .035f, .035f),
  AlbumTheme(3, "山野诗集", AlbumFont.Serif, 76f, 30f, 1.2f, 1.4f, AlbumBreathing(5600, 1f, 1f, .97f, AlbumDescriptionMotion.Delayed, 200), 0xFFFFF8E7, 0xFFF4EFE4, 0xFFA7B2A2, titleTracking = .055f, descriptionTracking = .1f),
  AlbumTheme(4, "童年手记", AlbumFont.Handwriting, 72f, 28f, 1.30f, 1.55f, AlbumBreathing(4800, 1.010f, 2f, .98f, entryFloatPixels = 8f, entryBounce = true), 0xFFFFF5D9, 0xFFFFF3DF, 0xFFF3BD39, titleTracking = .01f, descriptionTracking = .025f),
  AlbumTheme(5, "电影回忆", AlbumFont.Serif, 64f, 27f, 1.32f, 1.55f, AlbumBreathing(6000, 1f, 0f, .94f, entryMillis = 700, entryFloatPixels = 0f), 0xFFFFF2D9, 0xFFE8D9C1, 0xFFA77946, 500, descriptionTracking = .035f),
  AlbumTheme(6, "晨光日常", AlbumFont.Serif, 72f, 28f, 1.35f, 1.55f, AlbumBreathing(5000, 1.008f, 1f, .98f, AlbumDescriptionMotion.Delayed, 250), 0xFF302D28, 0xFF403C36, 0xFFC7B18D, titleTracking = .01f, descriptionTracking = .025f),
  AlbumTheme(7, "旅行杂志", AlbumFont.Sans, 76f, 29f, 1.20f, 1.5f, AlbumBreathing(6000, 1.012f, 0f, .98f), 0xFFFFF6E6, 0xFFF5EDE1, 0xFFDB9566, 700, titleTracking = 0f),
  AlbumTheme(8, "花间柔雾", AlbumFont.Serif, 60f, 27f, 1.28f, 1.5f, AlbumBreathing(5500, 1f, 2f, 1f, AlbumDescriptionMotion.Grouped), 0xFF302F29, 0xFF403C34, 0xFFA6AD8B),
  AlbumTheme(9, "黑白珍藏", AlbumFont.Serif, 68f, 28f, 1.30f, 1.55f, AlbumBreathing(6000, 1.010f, 0f, .96f, entryMillis = 700, entryFloatPixels = 0f), 0xFFFAF7F0, 0xFFDAD7D0, 0xFFB74D3A, 500, .025f, .025f),
)

internal fun albumReferencePortraitTheme(theme: AlbumTheme): AlbumTheme {
  val darkInk = theme.id in listOf(2, 6, 8)
  return theme.copy(titleFont = AlbumFont.Serif, titleWeight = 400, titleTracking = 0f, descriptionTracking = 0f,
    titleColor = if (darkInk) 0xFF3A4035 else 0xFFFFF4DD,
    descriptionColor = if (darkInk) 0xFF72776C else 0xFFEEE5D3,
    breathing = AlbumBreathing(6000, 1.008f, 2f, .97f))
}

internal fun albumThemeCandidates(photoId: String, requestedThemeId: Int): List<AlbumTheme> {
  albumThemes.firstOrNull { it.id == requestedThemeId }?.let { return listOf(it) }
  val count = albumThemes.size
  val start = ((photoId.hashCode() % count) + count) % count
  return List(count) { albumThemes[(start + it) % count] }
}

internal enum class AlbumTextLayout { Themed, Information, Reading }

internal data class AlbumTextSpec(
  val fontSize: Float,
  val lineHeight: Float,
  val maxLines: Int,
  val maxGraphemesPerLine: Int,
  val letterSpacing: Float = 0f,
)

internal data class AlbumTextPlan(
  val kind: AlbumTextLayout,
  val title: AlbumTextSpec,
  val description: AlbumTextSpec,
  val vertical: Boolean = false,
)

internal val albumReadingSpec = AlbumTextSpec(36f, 56f, 6, 18)
internal val albumMetadataSpec = AlbumTextSpec(22f, 32f, 2, Int.MAX_VALUE, .5f)

internal fun albumTextPlan(copy: AlbumCopy, themeId: Int): AlbumTextPlan {
  val theme = albumThemes.firstOrNull { it.id == themeId } ?: albumThemes.first()
  val titleCount = albumGraphemeCount(copy.title)
  val descriptionCount = max(albumGraphemeCount(copy.scene), albumGraphemeCount(copy.closing))
  if (!copy.unstructuredText.isNullOrEmpty() || titleCount >= 25 || descriptionCount >= 37) {
    return AlbumTextPlan(AlbumTextLayout.Reading, albumReadingSpec, albumReadingSpec)
  }
  fun information(): AlbumTextPlan {
    val kind = if (listOf(copy.title, copy.scene, copy.closing).any { it.lines().size > 2 }) AlbumTextLayout.Reading else AlbumTextLayout.Information
    return if (kind == AlbumTextLayout.Reading) AlbumTextPlan(kind, albumReadingSpec, albumReadingSpec)
    else AlbumTextPlan(kind, AlbumTextSpec(56f, 76f, if (titleCount == 0) 0 else 2, 12, 1f), AlbumTextSpec(28f, 44f, if (descriptionCount == 0) 0 else 2, 18))
  }
  if (titleCount >= 17) return information()
  if (theme.id == 3) {
    val vertical = listOf(copy.title, copy.scene, copy.closing).all { text ->
      val clusters = albumGraphemes(text)
      clusters.size in 4..6 && clusters.all { isAlbumHan(it.codePointAt(0)) }
    }
    return if (vertical) AlbumTextPlan(AlbumTextLayout.Themed, AlbumTextSpec(76f, 92f, 6, 1, 76f * theme.titleTracking), AlbumTextSpec(30f, 44f, 6, 1, 30f * theme.descriptionTracking), vertical = true)
    else information()
  }
  if ((theme.id == 4 && titleCount > 12) || (theme.id == 5 && descriptionCount > 18) ||
    (theme.id == 7 && titleCount > 7) || (theme.id == 8 && titleCount > 12)) return information()
  val titleSize = min(theme.titleSize, when {
    titleCount <= 6 -> 76f
    titleCount <= 12 -> 72f
    else -> 64f
  })
  val titleLines = when {
    titleCount == 0 -> 0
    theme.id == 2 && titleCount >= 4 -> 2
    theme.id == 5 && titleCount <= 14 -> 1
    theme.id == 6 && titleCount <= 7 -> 1
    theme.id == 7 || theme.id == 8 -> 1
    titleCount <= 6 -> 1
    else -> 2
  }
  val titleCapacity = when (theme.id) {
    4 -> 6
    5 -> if (titleLines == 1) 14 else 8
    6 -> if (titleLines == 1) 7 else 8
    7 -> 7
    8 -> 12
    else -> if (titleLines == 1) 6 else 8
  }
  val descriptionSize = if (descriptionCount > 18) min(theme.descriptionSize, 28f) else theme.descriptionSize
  val descriptionLines = when {
    descriptionCount == 0 -> 0
    theme.id == 5 -> 1
    else -> 2
  }
  val titleSpec = AlbumTextSpec(titleSize, ceil(titleSize * theme.titleLineHeightFactor), titleLines, titleCapacity, titleSize * theme.titleTracking)
  val descriptionSpec = AlbumTextSpec(descriptionSize, ceil(descriptionSize * theme.descriptionLineHeightFactor), descriptionLines, 18, descriptionSize * theme.descriptionTracking)
  if ((titleCount > 0 && albumLineCandidates(copy.title, titleLines, titleCapacity).isEmpty()) ||
    listOf(copy.scene, copy.closing).filter { it.isNotEmpty() }.any { albumLineCandidates(it, descriptionLines, 18).isEmpty() }) return information()
  return AlbumTextPlan(AlbumTextLayout.Themed, titleSpec, descriptionSpec)
}

private fun isAlbumHan(cp: Int): Boolean = cp in 0x3400..0x4DBF || cp in 0x4E00..0x9FFF ||
  cp in 0xF900..0xFAFF || cp in 0x20000..0x323AF

private const val albumOpeningPunctuation = "（([｛{《〈「『【〔〖〘〚‘“"
private const val albumClosingPunctuation = "）)]｝}》〉」』】〕〗〙〛’”，。！？；：、,.!?;:%％…"

private fun albumLegalBreak(clusters: List<String>, end: Int): Boolean = end == clusters.size ||
  (clusters[end - 1].last() !in albumOpeningPunctuation && clusters[end].first() !in albumClosingPunctuation)

private fun albumBreakPenalty(clusters: List<String>, end: Int): Int {
  if (end == clusters.size) return 0
  val previous = clusters[end - 1].lastOrNull() ?: return 0
  val next = clusters[end].firstOrNull() ?: return 0
  return when {
    previous in "，。！？；：、,.!?;:" || previous.isWhitespace() || next.isWhitespace() -> 0
    previous.isLetterOrDigit() && previous.code < 128 && next.isLetterOrDigit() && next.code < 128 -> 100
    else -> 4
  }
}

internal fun albumLineCandidates(
  text: String,
  maxLines: Int,
  maxGraphemesPerLine: Int,
  preferredLines: Int = maxLines,
): List<List<String>> {
  if (text.isEmpty()) return listOf(emptyList())
  if (maxLines <= 0 || maxGraphemesPerLine <= 0) return emptyList()
  val clusters = albumGraphemes(text)
  if (clusters.size.toLong() > maxLines.toLong() * (maxGraphemesPerLine.toLong() + 1)) return emptyList()
  val candidates = mutableListOf<Pair<Int, List<String>>>()
  fun split(start: Int, lines: List<String>, score: Int) {
    if (start == clusters.size) {
      val counts = lines.map { albumGraphemeCount(it) }
      val balance = (counts.maxOrNull() ?: 0) - (counts.minOrNull() ?: 0)
      candidates.add((score + kotlin.math.abs(lines.size - preferredLines) * 20 + balance + if (counts.lastOrNull() == 1 && lines.size > 1) 50 else 0) to lines)
      return
    }
    if (lines.size >= maxLines || candidates.size >= 256) return
    val hardBreak = (start until clusters.size).firstOrNull { clusters[it] == "\n" || clusters[it] == "\r" || clusters[it] == "\r\n" }
    val cap = min(start + min(maxGraphemesPerLine, clusters.size - start), hardBreak ?: clusters.size)
    if (cap == start) {
      split(start + 1, lines + "", score)
      return
    }
    for (end in cap downTo start + 1) {
      if (end != hardBreak && !albumLegalBreak(clusters, end)) continue
      val next = if (end == hardBreak) end + 1 else end
      val line = clusters.subList(start, end).joinToString("")
      if (next == clusters.size && end == hardBreak) {
        if (lines.size + 2 <= maxLines) split(next, lines + line + "", score)
      } else split(next, lines + line, score + if (end == hardBreak) 0 else albumBreakPenalty(clusters, end))
    }
  }
  split(0, emptyList(), 0)
  return candidates.sortedBy { it.first }.map { it.second }.distinct().take(64)
}

internal data class AlbumTextMeasurement(val width: Float, val height: Float, val lineCount: Int, val overflow: Boolean = false)

internal data class AlbumTextPage(val sourceText: String, val displayText: String, val graphemeCount: Int)

internal fun albumPaginate(
  text: String,
  maxWidth: Float,
  maxHeight: Float,
  measure: (String, AlbumTextSpec) -> AlbumTextMeasurement,
): List<AlbumTextPage> {
  if (text.isEmpty()) return emptyList()
  require(maxWidth > 0 && maxHeight >= albumReadingSpec.lineHeight) { "No readable text line fits the information area" }
  val clusters = albumGraphemes(text)
  val pages = mutableListOf<AlbumTextPage>()
  var start = 0
  var pageStart = 0
  var lines = mutableListOf<String>()
  fun fits(value: String, count: Int): Boolean {
    val measured = measure(value, albumReadingSpec)
    return !measured.overflow && measured.width <= maxWidth && measured.lineCount <= count &&
      max(measured.height, count * albumReadingSpec.lineHeight) <= maxHeight
  }
  fun finishPage(end: Int) {
    val original = clusters.subList(pageStart, end).joinToString("")
    pages.add(AlbumTextPage(original, lines.joinToString("\n"), albumGraphemeCount(original)))
    pageStart = end
    lines = mutableListOf()
  }
  while (start < clusters.size) {
    val hardBreak = (start until min(clusters.size, start + 19)).firstOrNull { clusters[it] == "\n" || clusters[it] == "\r" || clusters[it] == "\r\n" }
    val cap = min(clusters.size, min(start + 18, hardBreak ?: clusters.size))
    val ends = if (cap == start) listOf(start) else (start + 1..cap).reversed()
    val legal = ends.filter { it == start || it == hardBreak || albumLegalBreak(clusters, it) }
      .sortedBy { end -> (cap - end) * 4 + if (end == start || end == hardBreak) 0 else albumBreakPenalty(clusters, end) }
    // Preserve unusual punctuation runs even when no kinsoku-compliant line can fit.
    val end = legal.firstOrNull { fits(clusters.subList(start, it).joinToString(""), 1) }
      ?: ends.firstOrNull { it !in legal && fits(clusters.subList(start, it).joinToString(""), 1) }
    require(end != null) { "A grapheme does not fit at the readable font size" }
    val line = clusters.subList(start, end).joinToString("")
    if (lines.isNotEmpty() && (lines.size == 6 || !fits((lines + line).joinToString("\n"), lines.size + 1))) {
      finishPage(start)
      continue
    }
    lines.add(line)
    start = if (end == hardBreak) end + 1 else end
  }
  if (lines.isNotEmpty()) finishPage(start)
  return pages
}

internal enum class AlbumReadingKind { First, Closing, Reading, Metadata }
internal data class AlbumReadingSegment(val kind: AlbumReadingKind, val text: String, val durationMillis: Long, val pageIndex: Int = 0)
internal data class AlbumReadingSequence(val segments: List<AlbumReadingSegment>, val totalMillis: Long) {
  fun segmentIndexAt(elapsedMillis: Long): Int {
    var time = 0L
    segments.forEachIndexed { index, segment ->
      time += segment.durationMillis
      if (elapsedMillis < time + if (index < segments.lastIndex) 350 else 0) return index
      time += 350
    }
    return segments.lastIndex.coerceAtLeast(0)
  }
}

internal fun albumReadingSequence(
  copy: AlbumCopy,
  pages: List<AlbumTextPage> = emptyList(),
  metadataPages: List<AlbumTextPage> = emptyList(),
  userIntervalMillis: Long = 14_000,
): AlbumReadingSequence {
  fun readingMillis(count: Int, minimumSeconds: Int): Long = max(minimumSeconds.toLong(), (count.toLong() + 3) / 4) * 1000
  val segments = mutableListOf<AlbumReadingSegment>()
  if (pages.isNotEmpty()) {
    pages.forEachIndexed { index, page -> segments.add(AlbumReadingSegment(AlbumReadingKind.Reading, page.displayText, readingMillis(page.graphemeCount, 8), index)) }
  } else {
    val first = copy.scene.ifEmpty { copy.closing }
    if (copy.title.isNotEmpty() || first.isNotEmpty() || metadataPages.isEmpty()) {
      segments.add(AlbumReadingSegment(AlbumReadingKind.First, first, readingMillis(albumGraphemeCount(copy.title) + albumGraphemeCount(first), 6)))
    }
    if (copy.scene.isNotEmpty() && copy.closing.isNotEmpty()) {
      segments.add(AlbumReadingSegment(AlbumReadingKind.Closing, copy.closing, readingMillis(albumGraphemeCount(copy.closing), 4)))
    }
  }
  metadataPages.forEachIndexed { index, page -> segments.add(AlbumReadingSegment(AlbumReadingKind.Metadata, page.displayText, readingMillis(page.graphemeCount, 8), index)) }
  val minimum = segments.sumOf { it.durationMillis } + (segments.size - 1).coerceAtLeast(0) * 350L
  val duration = ((max(14_000L, max(userIntervalMillis, minimum)) + 999) / 1000) * 1000
  segments[0] = segments[0].copy(durationMillis = segments[0].durationMillis + duration - minimum)
  return AlbumReadingSequence(segments, duration)
}

internal fun albumGraphemeCount(text: String): Int = albumGraphemes(text).size

internal fun albumGraphemes(text: String): List<String> {
  if (text.isEmpty()) return emptyList()
  val points = mutableListOf<Int>()
  val offsets = mutableListOf<Int>()
  var offset = 0
  while (offset < text.length) {
    offsets.add(offset)
    val cp = text.codePointAt(offset)
    points.add(cp)
    offset += Character.charCount(cp)
  }
  offsets.add(text.length)
  val properties = points.map { albumGraphemeProperty(it) }
  val result = mutableListOf<String>()
  var clusterStart = 0
  var regionalRun = if (properties[0] == AlbumGraphemeProperty.RI) 1 else 0
  for (index in 1 until points.size) {
    val previous = properties[index - 1]
    val current = properties[index]
    val join = when {
      previous == AlbumGraphemeProperty.CR && current == AlbumGraphemeProperty.LF -> true
      previous in albumGraphemeControls || current in albumGraphemeControls -> false
      previous == AlbumGraphemeProperty.L && current in albumHangulAfterL -> true
      previous in albumHangulBeforeV && current in albumHangulAfterV -> true
      previous in albumHangulBeforeT && current == AlbumGraphemeProperty.T -> true
      current == AlbumGraphemeProperty.Extend || current == AlbumGraphemeProperty.ZWJ || current == AlbumGraphemeProperty.Spacing -> true
      previous == AlbumGraphemeProperty.Prepend -> true
      points[index] inAlbumRanges albumIndicConsonant -> {
        var before = index - 1
        var hasLinker = false
        while (before >= 0 && (points[before] inAlbumRanges albumIndicLinker || albumIsIndicExtend(points[before], properties[before]))) {
          hasLinker = hasLinker || points[before] inAlbumRanges albumIndicLinker
          before--
        }
        hasLinker && before >= 0 && points[before] inAlbumRanges albumIndicConsonant
      }
      previous == AlbumGraphemeProperty.ZWJ && points[index] inAlbumRanges albumPictographic -> {
        var before = index - 2
        while (before >= 0 && properties[before] == AlbumGraphemeProperty.Extend) before--
        before >= 0 && points[before] inAlbumRanges albumPictographic
      }
      previous == AlbumGraphemeProperty.RI && current == AlbumGraphemeProperty.RI -> regionalRun % 2 == 1
      else -> false
    }
    if (!join) {
      result.add(text.substring(offsets[clusterStart], offsets[index]))
      clusterStart = index
    }
    regionalRun = if (current == AlbumGraphemeProperty.RI) regionalRun + 1 else 0
  }
  result.add(text.substring(offsets[clusterStart], offsets.last()))
  return result
}

private enum class AlbumGraphemeProperty { Other, CR, LF, Control, Extend, ZWJ, RI, Prepend, Spacing, L, V, T, LV, LVT }
private val albumGraphemeControls = setOf(AlbumGraphemeProperty.CR, AlbumGraphemeProperty.LF, AlbumGraphemeProperty.Control)
private val albumHangulAfterL = setOf(AlbumGraphemeProperty.L, AlbumGraphemeProperty.V, AlbumGraphemeProperty.LV, AlbumGraphemeProperty.LVT)
private val albumHangulBeforeV = setOf(AlbumGraphemeProperty.LV, AlbumGraphemeProperty.V)
private val albumHangulAfterV = setOf(AlbumGraphemeProperty.V, AlbumGraphemeProperty.T)
private val albumHangulBeforeT = setOf(AlbumGraphemeProperty.LVT, AlbumGraphemeProperty.T)

private fun albumIsIndicExtend(cp: Int, property: AlbumGraphemeProperty): Boolean =
  cp == 0x200D || (property == AlbumGraphemeProperty.Extend && cp != 0x200C && !(cp inAlbumRanges albumIndicLinker))

private fun albumGraphemeProperty(cp: Int): AlbumGraphemeProperty = when {
  cp == 0xD -> AlbumGraphemeProperty.CR
  cp == 0xA -> AlbumGraphemeProperty.LF
  cp == 0x200D -> AlbumGraphemeProperty.ZWJ
  cp in 0x1F1E6..0x1F1FF -> AlbumGraphemeProperty.RI
  cp in 0x1100..0x115F || cp in 0xA960..0xA97C -> AlbumGraphemeProperty.L
  cp in 0x1160..0x11A7 || cp in 0xD7B0..0xD7C6 || cp == 0x16D63 || cp in 0x16D67..0x16D6A -> AlbumGraphemeProperty.V
  cp in 0x11A8..0x11FF || cp in 0xD7CB..0xD7FB -> AlbumGraphemeProperty.T
  cp in 0xAC00..0xD7A3 -> if ((cp - 0xAC00) % 28 == 0) AlbumGraphemeProperty.LV else AlbumGraphemeProperty.LVT
  cp inAlbumRanges albumExtend -> AlbumGraphemeProperty.Extend
  cp inAlbumRanges albumSpacingMark -> AlbumGraphemeProperty.Spacing
  cp inAlbumRanges albumPrepend -> AlbumGraphemeProperty.Prepend
  cp inAlbumRanges albumControl -> AlbumGraphemeProperty.Control
  else -> AlbumGraphemeProperty.Other
}

private infix fun Int.inAlbumRanges(ranges: IntArray): Boolean {
  var low = 0
  var high = ranges.size / 2 - 1
  while (low <= high) {
    val middle = (low + high) ushr 1
    when {
      this < ranges[middle * 2] -> high = middle - 1
      this > ranges[middle * 2 + 1] -> low = middle + 1
      else -> return true
    }
  }
  return false
}

private fun albumUnicodeRanges(encoded: String): IntArray = encoded.split(',').flatMap { range ->
  val ends = range.split('-')
  listOf(ends[0].toInt(16), ends.last().toInt(16))
}.toIntArray()

// Unicode 17.0 UAX #29 properties: only segmentation ranges, independent of Android's ICU version.
// Source: unicode.org/Public/17.0.0/ucd/{auxiliary/GraphemeBreakProperty,DerivedCoreProperties}.txt
// and emoji/emoji-data.txt. Unicode data license: unicode.org/license.txt.
/*
 * UNICODE LICENSE V3 — Copyright © 1991-2026 Unicode, Inc.
 * Permission is hereby granted, free of charge, to any person obtaining a copy of data files and
 * any associated documentation (the "Data Files") or software and any associated documentation
 * (the "Software") to deal in the Data Files or Software without restriction, including without
 * limitation the rights to use, copy, modify, merge, publish, distribute, and/or sell copies of
 * the Data Files or Software, and to permit persons to whom the Data Files or Software are
 * furnished to do so, provided that either (a) this copyright and permission notice appear with
 * all copies of the Data Files or Software, or (b) this copyright and permission notice appear
 * in associated Documentation.
 * THE DATA FILES AND SOFTWARE ARE PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A
 * PARTICULAR PURPOSE AND NONINFRINGEMENT OF THIRD PARTY RIGHTS.
 * IN NO EVENT SHALL THE COPYRIGHT HOLDER OR HOLDERS INCLUDED IN THIS NOTICE BE LIABLE FOR ANY
 * CLAIM, OR ANY SPECIAL INDIRECT OR CONSEQUENTIAL DAMAGES, OR ANY DAMAGES WHATSOEVER RESULTING
 * FROM LOSS OF USE, DATA OR PROFITS, WHETHER IN AN ACTION OF CONTRACT, NEGLIGENCE OR OTHER
 * TORTIOUS ACTION, ARISING OUT OF OR IN CONNECTION WITH THE USE OR PERFORMANCE OF THE DATA FILES
 * OR SOFTWARE.
 * Except as contained in this notice, the name of a copyright holder shall not be used in
 * advertising or otherwise to promote the sale, use or other dealings in these Data Files or
 * Software without prior written authorization of the copyright holder.
 */
private val albumExtend = albumUnicodeRanges(
  "300-36f,483-489,591-5bd,5bf,5c1-5c2,5c4-5c5,5c7,610-61a,64b-65f,670,6d6-6dc,6df-6e4,6e7-6e8,6ea-6ed,711,730-74a," +
  "7a6-7b0,7eb-7f3,7fd,816-819,81b-823,825-827,829-82d,859-85b,897-89f,8ca-8e1,8e3-902,93a,93c,941-948,94d,951-957," +
  "962-963,981,9bc,9be,9c1-9c4,9cd,9d7,9e2-9e3,9fe,a01-a02,a3c,a41-a42,a47-a48,a4b-a4d,a51,a70-a71,a75,a81-a82,abc," +
  "ac1-ac5,ac7-ac8,acd,ae2-ae3,afa-aff,b01,b3c,b3e-b3f,b41-b44,b4d,b55-b57,b62-b63,b82,bbe,bc0,bcd,bd7,c00,c04,c3c," +
  "c3e-c40,c46-c48,c4a-c4d,c55-c56,c62-c63,c81,cbc,cbf-cc0,cc2,cc6-cc8,cca-ccd,cd5-cd6,ce2-ce3,d00-d01,d3b-d3c,d3e," +
  "d41-d44,d4d,d57,d62-d63,d81,dca,dcf,dd2-dd4,dd6,ddf,e31,e34-e3a,e47-e4e,eb1,eb4-ebc,ec8-ece,f18-f19,f35,f37,f39," +
  "f71-f7e,f80-f84,f86-f87,f8d-f97,f99-fbc,fc6,102d-1030,1032-1037,1039-103a,103d-103e,1058-1059,105e-1060,1071-1074," +
  "1082,1085-1086,108d,109d,135d-135f,1712-1715,1732-1734,1752-1753,1772-1773,17b4-17b5,17b7-17bd,17c6,17c9-17d3,17dd," +
  "180b-180d,180f,1885-1886,18a9,1920-1922,1927-1928,1932,1939-193b,1a17-1a18,1a1b,1a56,1a58-1a5e,1a60,1a62,1a65-1a6c," +
  "1a73-1a7c,1a7f,1ab0-1add,1ae0-1aeb,1b00-1b03,1b34-1b3d,1b42-1b44,1b6b-1b73,1b80-1b81,1ba2-1ba5,1ba8-1bad,1be6," +
  "1be8-1be9,1bed,1bef-1bf3,1c2c-1c33,1c36-1c37,1cd0-1cd2,1cd4-1ce0,1ce2-1ce8,1ced,1cf4,1cf8-1cf9,1dc0-1dff,200c," +
  "20d0-20f0,2cef-2cf1,2d7f,2de0-2dff,302a-302f,3099-309a,a66f-a672,a674-a67d,a69e-a69f,a6f0-a6f1,a802,a806,a80b," +
  "a825-a826,a82c,a8c4-a8c5,a8e0-a8f1,a8ff,a926-a92d,a947-a951,a953,a980-a982,a9b3,a9b6-a9b9,a9bc-a9bd,a9c0,a9e5," +
  "aa29-aa2e,aa31-aa32,aa35-aa36,aa43,aa4c,aa7c,aab0,aab2-aab4,aab7-aab8,aabe-aabf,aac1,aaec-aaed,aaf6,abe5,abe8,abed," +
  "fb1e,fe00-fe0f,fe20-fe2f,ff9e-ff9f,101fd,102e0,10376-1037a,10a01-10a03,10a05-10a06,10a0c-10a0f,10a38-10a3a,10a3f," +
  "10ae5-10ae6,10d24-10d27,10d69-10d6d,10eab-10eac,10efa-10eff,10f46-10f50,10f82-10f85,11001,11038-11046,11070," +
  "11073-11074,1107f-11081,110b3-110b6,110b9-110ba,110c2,11100-11102,11127-1112b,1112d-11134,11173,11180-11181," +
  "111b6-111be,111c0,111c9-111cc,111cf,1122f-11231,11234-11237,1123e,11241,112df,112e3-112ea,11300-11301,1133b-1133c," +
  "1133e,11340,1134d,11357,11366-1136c,11370-11374,113b8,113bb-113c0,113c2,113c5,113c7-113c9,113ce-113d0,113d2," +
  "113e1-113e2,11438-1143f,11442-11444,11446,1145e,114b0,114b3-114b8,114ba,114bd,114bf-114c0,114c2-114c3,115af," +
  "115b2-115b5,115bc-115bd,115bf-115c0,115dc-115dd,11633-1163a,1163d,1163f-11640,116ab,116ad,116b0-116b7,1171d,1171f," +
  "11722-11725,11727-1172b,1182f-11837,11839-1183a,11930,1193b-1193e,11943,119d4-119d7,119da-119db,119e0,11a01-11a0a," +
  "11a33-11a38,11a3b-11a3e,11a47,11a51-11a56,11a59-11a5b,11a8a-11a96,11a98-11a99,11b60,11b62-11b64,11b66,11c30-11c36," +
  "11c38-11c3d,11c3f,11c92-11ca7,11caa-11cb0,11cb2-11cb3,11cb5-11cb6,11d31-11d36,11d3a,11d3c-11d3d,11d3f-11d45,11d47," +
  "11d90-11d91,11d95,11d97,11ef3-11ef4,11f00-11f01,11f36-11f3a,11f40-11f42,11f5a,13440,13447-13455,1611e-16129," +
  "1612d-1612f,16af0-16af4,16b30-16b36,16f4f,16f8f-16f92,16fe4,16ff0-16ff1,1bc9d-1bc9e,1cf00-1cf2d,1cf30-1cf46," +
  "1d165-1d169,1d16d-1d172,1d17b-1d182,1d185-1d18b,1d1aa-1d1ad,1d242-1d244,1da00-1da36,1da3b-1da6c,1da75,1da84," +
  "1da9b-1da9f,1daa1-1daaf,1e000-1e006,1e008-1e018,1e01b-1e021,1e023-1e024,1e026-1e02a,1e08f,1e130-1e136,1e2ae," +
  "1e2ec-1e2ef,1e4ec-1e4ef,1e5ee-1e5ef,1e6e3,1e6e6,1e6ee-1e6ef,1e6f5,1e8d0-1e8d6,1e944-1e94a,1f3fb-1f3ff,e0020-e007f," +
  "e0100-e01ef",
)
private val albumSpacingMark = albumUnicodeRanges(
  "903,93b,93e-940,949-94c,94e-94f,982-983,9bf-9c0,9c7-9c8,9cb-9cc,a03,a3e-a40,a83,abe-ac0,ac9,acb-acc,b02-b03,b40," +
  "b47-b48,b4b-b4c,bbf,bc1-bc2,bc6-bc8,bca-bcc,c01-c03,c41-c44,c82-c83,cbe,cc1,cc3-cc4,cf3,d02-d03,d3f-d40,d46-d48," +
  "d4a-d4c,d82-d83,dd0-dd1,dd8-dde,df2-df3,e33,eb3,f3e-f3f,f7f,1031,103b-103c,1056-1057,1084,17b6,17be-17c5,17c7-17c8," +
  "1923-1926,1929-192b,1930-1931,1933-1938,1a19-1a1a,1a55,1a57,1a6d-1a72,1b04,1b3e-1b41,1b82,1ba1,1ba6-1ba7,1be7," +
  "1bea-1bec,1bee,1c24-1c2b,1c34-1c35,1ce1,1cf7,a823-a824,a827,a880-a881,a8b4-a8c3,a952,a983,a9b4-a9b5,a9ba-a9bb," +
  "a9be-a9bf,aa2f-aa30,aa33-aa34,aa4d,aaeb,aaee-aaef,aaf5,abe3-abe4,abe6-abe7,abe9-abea,abec,11000,11002,11082," +
  "110b0-110b2,110b7-110b8,1112c,11145-11146,11182,111b3-111b5,111bf,111ce,1122c-1122e,11232-11233,112e0-112e2," +
  "11302-11303,1133f,11341-11344,11347-11348,1134b-1134c,11362-11363,113b9-113ba,113ca,113cc-113cd,11435-11437," +
  "11440-11441,11445,114b1-114b2,114b9,114bb-114bc,114be,114c1,115b0-115b1,115b8-115bb,115be,11630-11632,1163b-1163c," +
  "1163e,116ac,116ae-116af,1171e,11726,1182c-1182e,11838,11931-11935,11937-11938,11940,11942,119d1-119d3,119dc-119df," +
  "119e4,11a39,11a57-11a58,11a97,11b61,11b65,11b67,11c2f,11c3e,11ca9,11cb1,11cb4,11d8a-11d8e,11d93-11d94,11d96," +
  "11ef5-11ef6,11f03,11f34-11f35,11f3e-11f3f,1612a-1612c,16f51-16f87",
)
private val albumPrepend = albumUnicodeRanges(
  "600-605,6dd,70f,890-891,8e2,d4e,110bd,110cd,111c2-111c3,113d1,1193f,11941,11a84-11a89,11d46,11f02",
)
private val albumControl = albumUnicodeRanges(
  "0-9,b-c,e-1f,7f-9f,ad,61c,180e,200b,200e-200f,2028-202e,2060-206f,feff,fff0-fffb,13430-1343f,1bca0-1bca3,1d173-1d17a," +
  "e0000-e001f,e0080-e00ff,e01f0-e0fff",
)
private val albumPictographic = albumUnicodeRanges(
  "a9,ae,203c,2049,2122,2139,2194-2199,21a9-21aa,231a-231b,2328,23cf,23e9-23f3,23f8-23fa,24c2,25aa-25ab,25b6,25c0," +
  "25fb-25fe,2600-2604,260e,2611,2614-2615,2618,261d,2620,2622-2623,2626,262a,262e-262f,2638-263a,2640,2642,2648-2653," +
  "265f-2660,2663,2665-2666,2668,267b,267e-267f,2692-2697,2699,269b-269c,26a0-26a1,26a7,26aa-26ab,26b0-26b1,26bd-26be," +
  "26c4-26c5,26c8,26ce-26cf,26d1,26d3-26d4,26e9-26ea,26f0-26f5,26f7-26fa,26fd,2702,2705,2708-270d,270f,2712,2714,2716," +
  "271d,2721,2728,2733-2734,2744,2747,274c,274e,2753-2755,2757,2763-2764,2795-2797,27a1,27b0,27bf,2934-2935,2b05-2b07," +
  "2b1b-2b1c,2b50,2b55,3030,303d,3297,3299,1f004,1f02c-1f02f,1f094-1f09f,1f0af-1f0b0,1f0c0,1f0cf-1f0d0,1f0f6-1f0ff," +
  "1f170-1f171,1f17e-1f17f,1f18e,1f191-1f19a,1f1ae-1f1e5,1f201-1f20f,1f21a,1f22f,1f232-1f23a,1f23c-1f23f,1f249-1f25f," +
  "1f266-1f321,1f324-1f393,1f396-1f397,1f399-1f39b,1f39e-1f3f0,1f3f3-1f3f5,1f3f7-1f3fa,1f400-1f4fd,1f4ff-1f53d," +
  "1f549-1f54e,1f550-1f567,1f56f-1f570,1f573-1f57a,1f587,1f58a-1f58d,1f590,1f595-1f596,1f5a4-1f5a5,1f5a8,1f5b1-1f5b2," +
  "1f5bc,1f5c2-1f5c4,1f5d1-1f5d3,1f5dc-1f5de,1f5e1,1f5e3,1f5e8,1f5ef,1f5f3,1f5fa-1f64f,1f680-1f6c5,1f6cb-1f6d2," +
  "1f6d5-1f6e5,1f6e9,1f6eb-1f6f0,1f6f3-1f6ff,1f7da-1f7ff,1f80c-1f80f,1f848-1f84f,1f85a-1f85f,1f888-1f88f,1f8ae-1f8af," +
  "1f8bc-1f8bf,1f8c2-1f8cf,1f8d9-1f8ff,1f90c-1f93a,1f93c-1f945,1f947-1f9ff,1fa58-1fa5f,1fa6e-1faff,1fc00-1fffd",
)
private val albumIndicConsonant = albumUnicodeRanges(
  "915-939,958-95f,978-97f,995-9a8,9aa-9b0,9b2,9b6-9b9,9dc-9dd,9df,9f0-9f1,a95-aa8,aaa-ab0,ab2-ab3,ab5-ab9,af9,b15-b28," +
  "b2a-b30,b32-b33,b35-b39,b5c-b5d,b5f,b71,c15-c28,c2a-c39,c58-c5a,d15-d3a,1000-102a,103f,1050-1055,105a-105d,1061," +
  "1065-1066,106e-1070,1075-1081,108e,1780-17b3,1a20-1a54,1b0b-1b0c,1b13-1b33,1b45-1b4c,1b83-1ba0,1bae-1baf,1bbb-1bbd," +
  "a989-a98b,a98f-a9b2,a9e0-a9e4,a9e7-a9ef,a9fa-a9fe,aa60-aa6f,aa71-aa73,aa7a,aa7e-aa7f,aae0-aaea,abc0-abda,10a00," +
  "10a10-10a13,10a15-10a17,10a19-10a35,11103-11126,11144,11147,11380-11389,1138b,1138e,11390-113b5,11900-11906,11909," +
  "1190c-11913,11915-11916,11918-1192f,11a00,11a0b-11a32,11a50,11a5c-11a83,11f04-11f10,11f12-11f33",
)
private val albumIndicLinker = albumUnicodeRanges(
  "94d,9cd,acd,b4d,c4d,d4d,1039,17d2,1a60,1b44,1bab,a9c0,aaf6,10a3f,11133,113d0,1193e,11a47,11a99,11f42",
)
