package com.wangrizhongxian.tv

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val controlGold = Color(0xFFFFDB91)
private val controlText = Color(0xFFFFF3DF)
private val controlPanel = Color(0xF2151917)

@Composable
internal fun AlbumControlButton(
  label: String,
  focused: Boolean,
  compact: Boolean,
  modifier: Modifier,
  active: Boolean = false,
  enabled: Boolean = true,
  onClick: () -> Unit,
) {
  val shape = RoundedCornerShape(10.dp)
  val fill = when {
    focused -> controlGold
    active -> Color(0xFF465747)
    else -> Color(0xFF2A312C)
  }
  val ink = if (focused) Color(0xFF151917) else controlText
  Box(
    modifier.heightIn(min = if (compact) 48.dp else 56.dp)
      .background(fill, shape)
      .border(2.dp, if (active) controlGold else Color.Transparent, shape)
      .focusProperties { canFocus = false }
      .semantics { selected = active }
      .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
    contentAlignment = Alignment.Center,
  ) {
    BasicText(label, Modifier.padding(vertical = 8.dp),
      style = TextStyle(color = ink, fontSize = if (compact) 16.sp else 19.sp,
        fontWeight = if (focused || active) FontWeight.SemiBold else FontWeight.Normal, textAlign = TextAlign.Center))
    if (active) Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 5.dp)
      .size(20.dp, 3.dp).background(ink, RoundedCornerShape(2.dp)))
  }
}

// Each row/column has equal-sized targets. A short screen can still reveal the last one.
@Composable
private fun followControl(scroll: ScrollState, index: Int, lastIndex: Int) {
  val range = scroll.maxValue
  LaunchedEffect(index, range) {
    if (range in 1 until Int.MAX_VALUE) scroll.scrollTo(range * index / lastIndex.coerceAtLeast(1))
  }
}

@Composable
internal fun AlbumControlBar(
  controls: AlbumPlayerControls,
  playbackMode: AlbumPlaybackMode,
  paused: Boolean,
  compact: Boolean,
  touchEnabled: Boolean,
  saving: Boolean,
  feedback: String,
  modifier: Modifier,
  activate: (AlbumControl) -> Unit,
) {
  val hintStyle = TextStyle(color = Color(0xFFE0DDCF), fontSize = if (compact) 14.sp else 16.sp)
  val scroll = rememberScrollState()
  followControl(scroll, controls.barIndex, controls.bar.lastIndex)
  Column(modifier.fillMaxWidth().background(controlPanel, RoundedCornerShape(16.dp))
    .pointerInput(Unit) { detectTapGestures { } }.padding(if (compact) 10.dp else 16.dp),
    verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 12.dp)) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
      val modeTitle = if (playbackMode == AlbumPlaybackMode.Auto && AlbumControl.Poster !in controls.bar) "自动播放模式" else "播放模式"
      BasicText(if (paused) "$modeTitle · 已暂停" else modeTitle,
        style = hintStyle.copy(color = controlGold, fontWeight = FontWeight.SemiBold))
      Spacer(Modifier.width(12.dp))
      BasicText(if (compact) "↑ 队列   ↓ 菜单与设置   返回收起" else "左右选择   确定应用   ↑ 照片队列   ↓ 菜单与设置   返回收起",
        Modifier.weight(1f), style = hintStyle.copy(textAlign = TextAlign.End))
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
      val gap = if (compact) 5.dp else 10.dp
      val width = ((maxWidth - gap * controls.bar.lastIndex) / controls.bar.size)
        .coerceAtLeast(if (compact) 64.dp else 96.dp)
      Row(Modifier.horizontalScroll(scroll), horizontalArrangement = Arrangement.spacedBy(gap)) {
        controls.bar.forEachIndexed { index, control ->
          val label = when {
            control == AlbumControl.Toggle && paused -> "继续"
            compact -> control.compactTitle
            else -> control.title
          }
          AlbumControlButton(label, index == controls.barIndex, compact, Modifier.width(width),
            active = control.mode == playbackMode, enabled = touchEnabled && (!saving || control.mode == null)) {
            activate(control)
          }
        }
      }
    }
    if (feedback.isNotBlank()) BasicText(feedback, style = hintStyle)
  }
}

@Composable
internal fun AlbumControlMenu(
  controls: AlbumPlayerControls,
  paused: Boolean,
  compact: Boolean,
  touchEnabled: Boolean,
  modifier: Modifier,
  activate: (AlbumControl) -> Unit,
) {
  val scroll = rememberScrollState()
  followControl(scroll, controls.menuIndex, controls.menu.lastIndex)
  Column(modifier.width(if (compact) 236.dp else 300.dp)
    .background(controlPanel, RoundedCornerShape(16.dp))
    .pointerInput(Unit) { detectTapGestures { } }.padding(if (compact) 10.dp else 16.dp)
    .verticalScroll(scroll), verticalArrangement = Arrangement.spacedBy(if (compact) 5.dp else 8.dp)) {
    BasicText("播放菜单", Modifier.padding(start = 6.dp, bottom = 4.dp),
      style = TextStyle(color = controlGold, fontSize = if (compact) 16.sp else 18.sp, fontWeight = FontWeight.SemiBold))
    controls.menu.forEachIndexed { index, control ->
      val title = if (control == AlbumControl.Toggle) {
        if (paused) "继续播放" else "暂停播放"
      } else control.title
      AlbumControlButton(title, index == controls.menuIndex, compact, Modifier.fillMaxWidth(), enabled = touchEnabled) {
        activate(control)
      }
    }
  }
}
