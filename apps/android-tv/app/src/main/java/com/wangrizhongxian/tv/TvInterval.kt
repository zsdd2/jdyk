package com.wangrizhongxian.tv

private const val SECOND = 1_000L
private const val MINUTE = 60 * SECOND
private const val HOUR = 60 * MINUTE
private const val DAY = 24 * HOUR

internal val intervalRows: List<List<Long>> = listOf(
  listOf(3, 5, 10, 30).map { it * SECOND },
  listOf(30, 60, 120).map { it * MINUTE },
  listOf(4, 8, 24).map { it * HOUR },
)
private val presets = intervalRows.flatten()

internal fun intervalLabel(millis: Long): String {
  // The minute row deliberately includes 60 and 120 minutes.
  if (millis in intervalRows[1]) return "${millis / MINUTE} 分钟"
  val (hours, minutes, seconds) = IntervalTime.from(millis)
  return when {
    hours == 0 && minutes == 0 -> "$seconds 秒"
    hours == 0 && seconds == 0 -> "$minutes 分钟"
    minutes == 0 && seconds == 0 -> "$hours 小时"
    else -> buildString {
      if (hours > 0) append("${hours}小时")
      if (minutes > 0) append("${minutes}分")
      if (seconds > 0) append("${seconds}秒")
    }
  }
}

internal fun adjacentInterval(millis: Long, direction: Int): Long = when {
  direction > 0 -> presets.firstOrNull { it > millis } ?: millis
  direction < 0 -> presets.lastOrNull { it < millis } ?: millis
  else -> millis
}

internal data class IntervalCursor(val row: Int, val column: Int) {
  val millis: Long? get() = intervalRows.getOrNull(row)?.getOrNull(column)

  fun move(dx: Int, dy: Int): IntervalCursor {
    val nextRow = (row + dy).coerceIn(0, intervalRows.size)
    val width = intervalRows.getOrNull(row)?.size ?: 1
    val nextWidth = intervalRows.getOrNull(nextRow)?.size ?: 1
    // Carry the button's relative center across rows of different widths.
    val aligned = ((column + 0.5) * nextWidth / width).toInt()
    return IntervalCursor(nextRow, (aligned + dx).coerceIn(0, nextWidth - 1))
  }

  companion object {
    fun at(millis: Long): IntervalCursor {
      intervalRows.forEachIndexed { row, values ->
        val column = values.indexOf(millis)
        if (column >= 0) return IntervalCursor(row, column)
      }
      return IntervalCursor(intervalRows.size, 0)
    }
  }
}

internal data class IntervalTime(val hours: Int, val minutes: Int, val seconds: Int) {
  val millis: Long?
    get() {
      if (hours !in 0..24 || minutes !in 0..59 || seconds !in 0..59) return null
      return (hours * HOUR + minutes * MINUTE + seconds * SECOND).takeIf { it in SECOND..DAY }
    }

  fun adjust(field: Int, direction: Int): IntervalTime {
    if (hours == 24 && field in 1..2 && direction != 0) {
      val unit = if (field == 1) MINUTE else SECOND
      return from(if (direction > 0) unit else DAY - unit)
    }
    return when (field) {
      0 -> replace(field, (hours + direction).mod(25))
      1 -> replace(field, (minutes + direction).mod(60))
      2 -> replace(field, (seconds + direction).mod(60))
      else -> this
    }
  }

  fun replace(field: Int, value: Int): IntervalTime = when {
    field == 0 && value == 24 -> IntervalTime(24, 0, 0)
    field == 0 && value in 0..23 -> copy(hours = value)
    hours == 24 || value !in 0..59 -> this
    field == 1 -> copy(minutes = value)
    field == 2 -> copy(seconds = value)
    else -> this
  }

  companion object {
    fun from(millis: Long): IntervalTime {
      val value = millis.coerceIn(0L, DAY)
      return IntervalTime((value / HOUR).toInt(), (value % HOUR / MINUTE).toInt(), (value % MINUTE / SECOND).toInt())
    }
  }
}
