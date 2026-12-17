package com.wangrizhongxian.tv

import android.view.KeyEvent as AndroidKey
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

private val units = listOf("小时", "分钟", "秒")

@Composable
internal fun PlaybackIntervalDialog(intervalMillis: Long, onCancel: () -> Unit, onApply: (Long) -> Unit) {
  val initial = remember(intervalMillis) { IntervalCursor.at(intervalMillis) }
  var cursor by remember { mutableStateOf(initial) }
  var custom by remember { mutableStateOf(false) }
  var time by remember { mutableStateOf(IntervalTime.from(intervalMillis)) }
  var field by remember { mutableStateOf(if (intervalMillis % 60_000L != 0L) 2 else if (time.minutes != 0) 1 else 0) }
  var firstDigit by remember { mutableStateOf<Int?>(null) }
  val focus = remember { FocusRequester() }

  fun back() {
    if (!custom) return onCancel()
    custom = false
    firstDigit = null
    time = IntervalTime.from(intervalMillis)
  }

  fun adjust(index: Int, direction: Int) {
    firstDigit = null
    field = index
    time = time.adjust(index, direction)
  }

  fun typeDigit(digit: Int) {
    val previous = firstDigit
    val value = (previous ?: 0) * 10 + digit
    val limit = if (field == 0) 24 else 59
    if (value > limit) {
      firstDigit = null
      return
    }
    if (field != 0 && time.hours == 24 && value != 0) time = IntervalTime(0, 0, 0)
    time = time.replace(field, value)
    firstDigit = if (previous == null && digit <= limit / 10) digit else null
    if (firstDigit == null) field = (field + 1).coerceAtMost(2)
  }

  Dialog(
    onDismissRequest = ::back,
    properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false),
  ) {
    LaunchedEffect(Unit) { focus.requestFocusWhenReady() }
    BoxWithConstraints(Modifier.widthIn(max = 580.dp).fillMaxWidth().padding(10.dp)) {
      val compact = maxHeight < 360.dp || maxWidth < 480.dp
      val gap = if (compact) 6.dp else 10.dp
      val shape = RoundedCornerShape(14.dp)
      Column(
        Modifier.fillMaxWidth().background(deepBg, shape).border(1.dp, stroke, shape)
          .focusRequester(focus)
          .onPreviewKeyEvent { event ->
            val key = event.key
            val code = event.nativeKeyEvent.keyCode
            val digit = when (code) {
              in AndroidKey.KEYCODE_0..AndroidKey.KEYCODE_9 -> code - AndroidKey.KEYCODE_0
              in AndroidKey.KEYCODE_NUMPAD_0..AndroidKey.KEYCODE_NUMPAD_9 -> code - AndroidKey.KEYCODE_NUMPAD_0
              else -> null
            }
            when {
              key == Key.Back -> if (shouldHandleTvActivation(event.type)) back()
              key == Key.DirectionCenter || key == Key.Enter || key == Key.NumPadEnter -> {
                if (shouldHandleTvActivation(event.type)) {
                  val preset = cursor.millis
                  when {
                    custom -> time.millis?.let(onApply)
                    preset != null -> onApply(preset)
                    else -> custom = true
                  }
                }
              }
              custom && digit != null -> if (shouldHandleTvActivation(event.type)) typeDigit(digit)
              key == Key.DirectionUp || key == Key.DirectionDown ||
                key == Key.DirectionLeft || key == Key.DirectionRight -> {
                if (shouldHandleTvFocusMove(event.type)) {
                  val horizontal = key == Key.DirectionLeft || key == Key.DirectionRight
                  val direction = if (key == Key.DirectionLeft || key == Key.DirectionUp) -1 else 1
                  firstDigit = null
                  when {
                    !custom -> cursor = if (horizontal) cursor.move(direction, 0) else cursor.move(0, direction)
                    horizontal -> field = (field + direction).coerceIn(0, 2)
                    else -> adjust(field, -direction)
                  }
                }
              }
              else -> return@onPreviewKeyEvent false
            }
            true
          }
          .focusable().padding(if (compact) 12.dp else 22.dp),
        verticalArrangement = Arrangement.spacedBy(gap),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
          BasicText(
            if (custom) "自定义时长" else "切换间隔", Modifier.weight(1f),
            style = TextStyle(color = warmText, fontSize = 21.sp, fontWeight = FontWeight.SemiBold),
          )
          BasicText(
            if (custom) "1 秒至 24 小时" else "当前　${intervalLabel(intervalMillis)}",
            style = TextStyle(color = accent, fontSize = 15.sp),
          )
        }
        if (!custom) {
          intervalRows.forEachIndexed { row, values ->
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(gap), Alignment.CenterVertically) {
              BasicText(units[2 - row], Modifier.width(48.dp), style = TextStyle(color = mutedText, fontSize = 15.sp))
              values.forEachIndexed { column, millis ->
                val item = IntervalCursor(row, column)
                PlaybackActionButton(
                  intervalLabel(millis).substringBefore(' '), cursor == item,
                  Modifier.weight(1f).semantics { contentDescription = intervalLabel(millis) },
                  primary = initial == item,
                ) { onApply(millis) }
              }
            }
          }
          PlaybackActionButton("自定义时长　›", cursor.millis == null, Modifier.fillMaxWidth(), primary = initial.millis == null) {
            cursor = IntervalCursor(intervalRows.size, 0)
            custom = true
          }
        } else {
          Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
            listOf(time.hours, time.minutes, time.seconds).forEachIndexed { index, value ->
              TimeField(units[index], value, field == index, Modifier.weight(1f)) { adjust(index, it) }
            }
          }
          val value = time.millis
          PlaybackActionButton(
            value?.let { "选用 ${intervalLabel(it)}" } ?: "时长至少为 1 秒",
            false, Modifier.fillMaxWidth(), enabled = value != null,
          ) { value?.let(onApply) }
        }
        BasicText(
          if (custom) "左右换栏 · 上下调整 · 确定选用 · 返回上一级" else "方向键选择 · 确定选用 · 返回取消",
          style = TextStyle(color = mutedText, fontSize = if (compact) 12.sp else 14.sp),
        )
      }
    }
  }
}

@Composable
private fun TimeField(unit: String, value: Int, active: Boolean, modifier: Modifier, adjust: (Int) -> Unit) {
  val color = if (active) deepBg else warmText
  val shape = RoundedCornerShape(7.dp)
  Column(
    modifier.background(if (active) accent else panelSoft, shape)
      .border(1.dp, if (active) accent else stroke, shape).semantics { selected = active },
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    StepArrow("增加$unit", true, color) { adjust(1) }
    BasicText(value.toString().padStart(2, '0'), style = TextStyle(color = color, fontSize = 30.sp, fontWeight = FontWeight.Medium))
    BasicText(unit, style = TextStyle(color = color, fontSize = 16.sp))
    StepArrow("减少$unit", false, color) { adjust(-1) }
  }
}

@Composable
private fun StepArrow(label: String, up: Boolean, color: Color, click: () -> Unit) {
  Box(
    Modifier.fillMaxWidth().height(40.dp).focusProperties { canFocus = false }
      .semantics { contentDescription = label }.clickable(role = Role.Button, onClick = click),
    contentAlignment = Alignment.Center,
  ) {
    Canvas(Modifier.size(16.dp, 8.dp)) {
      val y = if (up) size.height else 0f
      val tip = Offset(size.width / 2, size.height - y)
      drawLine(color, Offset(0f, y), tip, 2.dp.toPx())
      drawLine(color, tip, Offset(size.width, y), 2.dp.toPx())
    }
  }
}
