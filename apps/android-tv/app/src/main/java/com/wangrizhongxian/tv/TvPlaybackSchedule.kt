package com.wangrizhongxian.tv

import org.json.JSONArray
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.random.Random

internal enum class TvPlaybackFrequency {
  Loop, Random, Daily, Fixed;

  val timed: Boolean get() = this == Loop || this == Random
}

data class TvDailySlot(val date: String, val slot: Int)

private val calendarDate = Regex("""\d{4}-\d{2}-\d{2}""")
private fun shanghaiFormat() = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
  timeZone = TimeZone.getTimeZone("Asia/Shanghai")
  isLenient = false
}

internal fun shanghaiPlaybackDate(now: Long = System.currentTimeMillis()): String = shanghaiFormat().format(Date(now))

internal fun parsePlaybackDate(value: Any?): String? =
  (value as? String)?.takeIf { calendarDate.matches(it) && runCatching { shanghaiFormat().parse(it) }.isSuccess }

internal fun parseDailySchedule(json: JSONArray?): List<TvDailySlot> {
  if (json == null) return emptyList()
  return (0 until json.length()).mapNotNull { index ->
    val entry = json.optJSONObject(index) ?: return@mapNotNull null
    val date = parsePlaybackDate(entry.opt("date")) ?: return@mapNotNull null
    val slot = entry.optInt("slot", -1).takeIf { it >= 0 } ?: return@mapNotNull null
    TvDailySlot(date, slot)
  }
}

internal fun TvPlaylistItem.slotOn(date: String): Int? =
  dailySchedule.filter { it.date == date }.minOfOrNull { it.slot }
    ?: if (dailyDate == date) dailyIndex ?: 0 else null

internal val TvPlaylistItem.posterKey: String get() = posterImageUrl.substringBefore('?')
internal val TvPlaylistItem.hasPoster: Boolean get() = posterReady != false && posterImageUrl.isNotBlank()

// The poster path contains its content digest. A renewed access token alone must
// never restart a failed download loop, but a newly generated poster can be tried.
internal fun TvPlaylistItem.playable(mode: AlbumPlaybackMode, failed: Set<String>): Boolean =
  if (mode == AlbumPlaybackMode.StaticPoster) hasPoster && posterKey !in failed else photoId !in failed

internal fun playbackQueueIndices(items: List<TvPlaylistItem>, mode: AlbumPlaybackMode, failed: Set<String>): List<Int> =
  if (mode == AlbumPlaybackMode.StaticPoster) items.indices.filter { items[it].playable(mode, failed) }
  else items.indices.toList()

internal fun playbackPageLabel(index: Int, count: Int): String =
  "${if (index in 0 until count) index + 1 else 0} / $count"

internal fun playbackStartIndex(
  items: List<TvPlaylistItem>,
  preferences: TvPlaybackPreferences,
  date: String,
  preferredId: String? = null,
  failed: Set<String> = emptySet(),
): Int {
  val candidates = items.indices.filter { items[it].playable(preferences.mode, failed) }
  if (preferences.frequency == TvPlaybackFrequency.Daily) {
    val today = candidates.mapNotNull { index -> items[index].slotOn(date)?.let { index to it } }
    today.minByOrNull { it.second }?.let { return it.first }
    // Older servers do not provide slots. Keep the same choice across restarts
    // and device time zones, even if the API returns the album in another order.
    if (candidates.isNotEmpty() && items.none { it.dailyDate != null || it.dailySchedule.isNotEmpty() }) {
      val day = shanghaiFormat().parse(date)!!.time / 86_400_000L
      return candidates.sortedBy { items[it].photoId }[day.mod(candidates.size)]
    }
  }
  return candidates.firstOrNull { items[it].photoId == preferredId }
    ?: candidates.firstOrNull()
    ?: items.indexOfFirst { it.photoId == preferredId }.coerceAtLeast(0)
}

internal fun playbackStepIndex(
  items: List<TvPlaylistItem>,
  current: Int,
  preferences: TvPlaybackPreferences,
  failed: Set<String>,
  manual: Boolean = false,
  previous: Boolean = false,
  random: Random = Random.Default,
): Int? {
  if (current !in items.indices || (!manual && !preferences.frequency.timed)) return null
  val direction = if (previous) -1 else 1
  val choices = (1 until items.size).asSequence()
    .map { (current + direction * it).mod(items.size) }
    .filter { items[it].photoId != items[current].photoId && items[it].playable(preferences.mode, failed) }
  return if (!manual && preferences.frequency == TvPlaybackFrequency.Random) {
    choices.distinctBy { items[it].photoId }.toList().randomOrNull(random)
  } else choices.firstOrNull()
}
