package com.wangrizhongxian.tv

import androidx.compose.ui.geometry.Rect
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

internal data class AlbumReferenceImageMotion(val zoom: Float, val focusX: Float, val focusY: Float)

internal data class AlbumReferenceCard(
  val photoIndex: Int,
  val x: Float,
  val y: Float,
  val z: Float,
  val angle: Float,
  val alpha: Float,
)

internal data class AlbumReferencePane(
  val photoIndex: Int,
  val bounds: Rect,
  val motion: AlbumReferenceImageMotion,
  val alpha: Float,
)

internal enum class AlbumSplitLayout { MainLeft, MainRight, MainTop, MainBottom, ColumnsLeft, ColumnsRight }

internal data class AlbumSplitComposition(
  val layout: AlbumSplitLayout = AlbumSplitLayout.MainLeft,
  val mainFraction: Double = 1045.0 / 1728.0,
  val secondaryStart: Double = .52,
  val secondaryEnd: Double = .62,
  val swapNeighbors: Boolean = false,
  val pairFirst: Boolean = false,
)

internal fun albumSplitCompositions(seed: Int, durationMillis: Long): List<AlbumSplitComposition> {
  val random = Random(seed)
  val count = ((durationMillis.coerceAtLeast(1) - 1) / 18_000 + 1).toInt()
  val bag = mutableListOf<AlbumSplitLayout>()
  var previous: AlbumSplitLayout? = null
  return List(count) {
    if (bag.isEmpty()) {
      bag.addAll(AlbumSplitLayout.entries.shuffled(random))
      if (bag.first() == previous) { val first = bag[0]; bag[0] = bag[1]; bag[1] = first }
    }
    val layout = bag.removeAt(0)
    previous = layout
    val mainFraction = when (layout) {
      AlbumSplitLayout.ColumnsLeft, AlbumSplitLayout.ColumnsRight -> random.nextDouble(.36, .44)
      AlbumSplitLayout.MainTop, AlbumSplitLayout.MainBottom -> random.nextDouble(.50, .60)
      else -> random.nextDouble(.54, .64)
    }
    val start = random.nextDouble(.42, .56)
    AlbumSplitComposition(layout, mainFraction, start, start + random.nextDouble(.06, .12),
      random.nextBoolean(), random.nextBoolean())
  }
}

private fun albumReferenceSeconds(elapsedMillis: Long): Double =
  (elapsedMillis.coerceAtLeast(0L) % 18_000L) / 1000.0

private fun albumReferenceEase(value: Double): Double {
  val x = value.coerceIn(0.0, 1.0)
  return x * x * x * (x * (x * 6.0 - 15.0) + 10.0)
}

internal fun albumReferenceSlowMotion(
  elapsedMillis: Long,
  reducedMotion: Boolean = false,
): AlbumReferenceImageMotion {
  val breathe = if (reducedMotion) 0.0 else (1.0 - cos(2.0 * PI * albumReferenceSeconds(elapsedMillis) / 18.0)) / 2.0
  return AlbumReferenceImageMotion((1.0 + .065 * breathe).toFloat(), (.48 + .07 * breathe).toFloat(), .46f)
}

internal fun albumReferenceGalleryProgress(elapsedMillis: Long): Pair<Int, Float> {
  val time = albumReferenceSeconds(elapsedMillis)
  return (time / 6.0).toInt() to albumReferenceEase((time % 6.0 - 4.5) / 1.5).toFloat()
}

private val albumReferenceGallerySlots = listOf(
  AlbumReferenceCard(0, 960f, 509f, 0f, 0f, 1f),
  AlbumReferenceCard(1, 1630f, 509f, 530f, -1.05f, .70f),
  AlbumReferenceCard(2, 290f, 509f, 530f, 1.05f, .70f),
)

internal fun albumReferenceGalleryCards(
  elapsedMillis: Long,
  reducedMotion: Boolean = false,
): List<AlbumReferenceCard> {
  val elapsed = if (reducedMotion) 0L else elapsedMillis
  val time = albumReferenceSeconds(elapsed)
  val (index, progress) = albumReferenceGalleryProgress(elapsed)
  val turn = sin(PI * progress).toFloat()
  return List(3) { photoIndex ->
    val role = (photoIndex - index + 3) % 3
    val from = albumReferenceGallerySlots[role]
    val to = albumReferenceGallerySlots[(role + 2) % 3]
    AlbumReferenceCard(
      photoIndex,
      from.x + (to.x - from.x) * progress,
      // The physical photo keeps its float phase when its slot changes every six seconds.
      (509.0 + sin(time * PI / 9.0 + photoIndex * .7) * 3.0).toFloat(),
      from.z + (to.z - from.z) * progress + if (role == 2) 650f * turn else 0f,
      from.angle + (to.angle - from.angle) * progress + when (role) {
        0 -> .30f * turn
        1 -> -.30f * turn
        else -> 0f
      },
      from.alpha + (to.alpha - from.alpha) * progress - if (role == 2) .22f * turn else 0f,
    )
  }
}

internal fun albumReferenceSplitPanes(
  elapsedMillis: Long,
  reducedMotion: Boolean = false,
  composition: AlbumSplitComposition = AlbumSplitComposition(),
): List<AlbumReferencePane> {
  val time = if (reducedMotion) 6.0 else albumReferenceSeconds(elapsedMillis)
  var open = 0.0
  var ratio = composition.secondaryStart
  when {
    time < 3.0 -> Unit
    time < 6.0 -> open = albumReferenceEase((time - 3.0) / 3.0)
    time < 10.0 -> { open = 1.0; ratio += (composition.secondaryEnd - ratio) * albumReferenceEase((time - 6.0) / 4.0) }
    time < 13.0 -> { open = 1.0; ratio = composition.secondaryEnd + (1.0 - composition.secondaryEnd) * albumReferenceEase((time - 10.0) / 3.0) }
    time < 15.5 -> { open = 1.0; ratio = 1.0 }
    else -> { open = 1.0 - albumReferenceEase((time - 15.5) / 2.5); ratio = 1.0 }
  }
  if (composition.pairFirst) ratio = when {
    time < 6.0 -> 1.0
    time < 9.0 -> 1.0 + (composition.secondaryStart - 1.0) * albumReferenceEase((time - 6.0) / 3.0)
    time < 13.0 -> composition.secondaryStart + (composition.secondaryEnd - composition.secondaryStart) * albumReferenceEase((time - 9.0) / 4.0)
    time < 15.5 -> composition.secondaryEnd + (1.0 - composition.secondaryEnd) * albumReferenceEase((time - 13.0) / 2.5)
    else -> 1.0
  }
  val vertical = composition.layout == AlbumSplitLayout.MainTop || composition.layout == AlbumSplitLayout.MainBottom
  val atEnd = composition.layout in listOf(AlbumSplitLayout.MainRight, AlbumSplitLayout.MainBottom, AlbumSplitLayout.ColumnsRight)
  val columns = composition.layout == AlbumSplitLayout.ColumnsLeft || composition.layout == AlbumSplitLayout.ColumnsRight
  val span = if (vertical) 612.0 else 1728.0
  val crossSpan = if (vertical) 1728.0 else 612.0
  val mainSize = span + (span * composition.mainFraction - span) * open
  val gap = 20.0 * open
  val sideSize = span - mainSize - gap
  val sideStart = mainSize + gap
  val secondarySpan = if (columns) sideSize else crossSpan
  val secondaryGap = min(secondarySpan * (1.0 - ratio),
    20.0 * (1.0 - albumReferenceEase((ratio - composition.secondaryEnd) / (1.0 - composition.secondaryEnd))))
  val firstSize = ratio * secondarySpan
  val lastSize = secondarySpan - firstSize - secondaryGap
  return buildList {
    fun pane(slot: Int, start: Double, crossStart: Double, length: Double, crossLength: Double, alpha: Double = 1.0) {
      val photoIndex = if (slot > 0 && composition.swapNeighbors) 3 - slot else slot
      val offset = if (atEnd) span - start - length else start
      val x = 96.0 + if (vertical) crossStart else offset
      val y = 174.0 + if (vertical) offset else crossStart
      val width = if (vertical) crossLength else length
      val height = if (vertical) length else crossLength
      if (width < 2.0 || height < 2.0 || alpha < .002) return
      add(AlbumReferencePane(
        photoIndex,
        Rect(x.toFloat(), y.toFloat(), (x + width).toFloat(), (y + height).toFloat()),
        AlbumReferenceImageMotion(1f,
          when (photoIndex) { 0 -> .49f; 1 -> .66f; else -> .74f },
          when (photoIndex) { 0 -> .40f; 1 -> .50f; else -> .64f }),
        alpha.toFloat(),
      ))
    }
    pane(0, 0.0, 0.0, mainSize, crossSpan)
    if (open > .001) {
      val opacity = min(1.0, open * 2.0)
      val lastOpacity = opacity * albumReferenceEase((lastSize - 16.0) / 96.0)
      if (columns) {
        pane(1, sideStart, 0.0, firstSize, crossSpan, opacity)
        pane(2, sideStart + firstSize + secondaryGap, 0.0, lastSize, crossSpan, lastOpacity)
      } else {
        pane(1, sideStart, 0.0, sideSize, firstSize, opacity)
        pane(2, sideStart, firstSize + secondaryGap, sideSize, lastSize, lastOpacity)
      }
    }
  }
}

internal fun albumReferenceCoverBounds(
  width: Int,
  height: Int,
  target: Rect,
  motion: AlbumReferenceImageMotion,
): Rect {
  if (width <= 0 || height <= 0 || target.width <= 0f || target.height <= 0f ||
    !target.width.isFinite() || !target.height.isFinite() || !target.left.isFinite() || !target.top.isFinite() ||
    motion.zoom <= 0f || !motion.zoom.isFinite() || !motion.focusX.isFinite() || !motion.focusY.isFinite()) return Rect.Zero
  val scale = max(target.width.toDouble() / width, target.height.toDouble() / height) * motion.zoom
  val imageWidth = width * scale
  val imageHeight = height * scale
  val left = target.left - (imageWidth - target.width) * motion.focusX
  val top = target.top - (imageHeight - target.height) * motion.focusY
  val result = Rect(left.toFloat(), top.toFloat(), (left + imageWidth).toFloat(), (top + imageHeight).toFloat())
  return if (result.left.isFinite() && result.top.isFinite() && result.right.isFinite() && result.bottom.isFinite()) result else Rect.Zero
}
