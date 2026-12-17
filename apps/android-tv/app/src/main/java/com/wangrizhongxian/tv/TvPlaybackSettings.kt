package com.wangrizhongxian.tv

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.ImageLoader

private val settingLabels = listOf("播放频率", "画面模式", "文字风格", "减少动态", "切换间隔", "间隔单位")

internal fun playbackIntervalFromInput(value: String, minutes: Boolean): Long? {
  val amount = value.takeIf { it.isNotEmpty() && it.all(Char::isDigit) }?.toLongOrNull() ?: return null
  val maximum = if (minutes) 1_440L else 86_400L
  return amount.takeIf { it in 1..maximum }?.times(if (minutes) 60_000L else 1_000L)
}

internal fun adjustedPlaybackInterval(current: Long, direction: Int, minutes: Boolean): Long {
  val unit = if (minutes) 60_000L else 1_000L
  return (current + direction.toLong() * unit).coerceIn(unit, 86_400_000L)
}
private enum class SettingsAction(val label: String) {
  Save("保存设置"), Back("返回"), Refresh("刷新相册"), Update("检查更新"),
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun TvPlaybackSettingsScreen(
  album: TvAlbum?,
  imageLoader: ImageLoader,
  onBack: () -> Unit,
  onCheckUpdate: () -> Unit,
  onOpenScan: () -> Unit,
  preferences: TvPlaybackPreferences,
  onSave: (TvPlaybackPreferences) -> Unit,
  saving: Boolean,
  saveMessage: String,
  selectedIndex: Int,
  setSelectedIndex: (Int) -> Unit,
) {
  val focus = remember { FocusRequester() }
  val firstAction = settingLabels.size
  val targets = remember { List(firstAction + SettingsAction.entries.size) { BringIntoViewRequester() } }
  val current = selectedIndex.coerceIn(targets.indices)
  var draft by remember(preferences) { mutableStateOf(preferences) }
  var intervalMinutes by remember(preferences) { mutableStateOf(preferences.intervalMillis % 60_000L == 0L) }
  var editingInterval by remember { mutableStateOf(false) }
  var showSaveResult by remember { mutableStateOf(false) }
  var pendingExit by remember { mutableStateOf<SettingsAction?>(null) }
  val enabled = !saving && pendingExit == null
  val status = when {
    saving -> "正在保存…"
    showSaveResult -> saveMessage
    draft != preferences -> "尚未保存"
    else -> ""
  }

  fun changeValue(index: Int, direction: Int) {
    if (!enabled) return
    setSelectedIndex(index)
    showSaveResult = false
    draft = when (index) {
      0 -> {
        val frequencies = TvPlaybackFrequency.entries
        draft.copy(frequency = frequencies[(draft.frequency.ordinal + direction).mod(frequencies.size)])
      }
      1 -> {
        val modes = AlbumPlaybackMode.entries
        draft.copy(mode = modes[(draft.mode.ordinal + direction).mod(modes.size)])
      }
      2 -> draft.copy(themeId = (draft.themeId + direction).mod(albumThemes.size + 1))
      3 -> draft.copy(reducedMotion = !draft.reducedMotion)
      4 -> draft.copy(intervalMillis = adjustedPlaybackInterval(draft.intervalMillis, direction, intervalMinutes))
      5 -> {
        intervalMinutes = !intervalMinutes
        val unit = if (intervalMinutes) 60_000L else 1_000L
        draft.copy(intervalMillis = ((draft.intervalMillis + unit - 1) / unit * unit).coerceAtMost(86_400_000L))
      }
      else -> draft
    }
  }

  fun leave(action: SettingsAction) {
    if (saving) return
    if (action == SettingsAction.Refresh) onOpenScan() else onBack()
  }

  fun activate(action: SettingsAction) {
    if (!enabled) return
    when (action) {
      SettingsAction.Save -> {
        showSaveResult = true
        onSave(draft)
      }
      SettingsAction.Back, SettingsAction.Refresh -> {
        if (draft == preferences) leave(action) else pendingExit = action
      }
      SettingsAction.Update -> onCheckUpdate()
    }
  }

  BackHandler {
    if (pendingExit != null) pendingExit = null else activate(SettingsAction.Back)
  }
  LaunchedEffect(Unit) { focus.requestFocusWhenReady() }

  TvShell(backgroundImage = album?.coverUrl, imageLoader = imageLoader) {
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
      val compact = maxHeight < 440.dp || maxWidth < 540.dp
      val columns = if (maxWidth < 500.dp) 2 else 4
      val spacing = if (compact) 5.dp else 10.dp
      val inset = if (compact) 10.dp else 22.dp
      val shape = RoundedCornerShape(7.dp)
      val editing = current < firstAction
      val mode = when (draft.mode) {
        AlbumPlaybackMode.Auto -> "自动"
        AlbumPlaybackMode.SlowPan -> "慢推拉"
        AlbumPlaybackMode.Gallery -> "空间画廊"
        AlbumPlaybackMode.Split -> "动态分屏"
        AlbumPlaybackMode.StaticPoster -> "静态海报"
        AlbumPlaybackMode.StaticOriginal -> "原图静态"
      }
      val frequency = when (draft.frequency) {
        TvPlaybackFrequency.Daily -> "每日一张"
        TvPlaybackFrequency.Loop -> "顺序循环"
        TvPlaybackFrequency.Random -> "随机播放"
        TvPlaybackFrequency.Fixed -> "固定当前"
      }
      val values = listOf(
        frequency,
        mode,
        albumThemes.firstOrNull { it.id == draft.themeId }?.name ?: "自动",
        if (draft.reducedMotion) "开启" else "关闭",
        "${draft.intervalMillis / if (intervalMinutes) 60_000 else 1_000}",
        if (intervalMinutes) "分钟" else "秒",
      )
      LaunchedEffect(current, draft, maxHeight, columns) { targets[current].bringIntoView() }
      Column(
        Modifier
          .padding(inset)
          .widthIn(max = 680.dp)
          .fillMaxWidth()
          .background(panel, shape)
          .border(1.dp, stroke, shape)
          .focusRequester(focus)
          .onPreviewKeyEvent { event ->
            if (!enabled) return@onPreviewKeyEvent true
            when (event.key) {
              Key.DirectionUp, Key.DirectionDown -> {
                if (shouldHandleTvFocusMove(event.type)) {
                  val down = event.key == Key.DirectionDown
                  val next = when {
                    editing -> current + if (down) 1 else -1
                    down -> current + columns
                    current < firstAction + columns -> firstAction - 1
                    else -> current - columns
                  }
                  if (next in targets.indices) setSelectedIndex(next)
                }
                true
              }
              Key.DirectionLeft, Key.DirectionRight -> {
                if (shouldHandleTvFocusMove(event.type)) {
                  val direction = if (event.key == Key.DirectionLeft) -1 else 1
                  if (editing) changeValue(current, direction)
                  else setSelectedIndex((current + direction).coerceIn(firstAction, targets.lastIndex))
                }
                true
              }
              Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                if (shouldHandleTvActivation(event.type)) {
                  if (current == 4) editingInterval = true
                  else if (editing) changeValue(current, 1)
                  else activate(SettingsAction.entries[current - firstAction])
                }
                true
              }
              Key.Back -> {
                if (shouldHandleTvActivation(event.type)) activate(SettingsAction.Back)
                true
              }
              else -> false
            }
          }
          .focusable()
          .padding(inset),
        verticalArrangement = Arrangement.spacedBy(spacing),
      ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
          BasicText("播放设置", style = TextStyle(color = warmText, fontSize = 20.sp, fontWeight = FontWeight.SemiBold))
          BasicText(
            status,
            modifier = Modifier.weight(1f),
            style = TextStyle(color = accent, fontSize = 14.sp, textAlign = TextAlign.End),
          )
        }
        BasicText(
          if (editing) "上下选择 · 左右调整 · 间隔按确定输入" else "方向键选择 · 确定执行",
          style = TextStyle(color = mutedText, fontSize = 13.sp),
        )
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(spacing)) {
          values.forEachIndexed { index, value ->
            PlaybackValueRow(
              label = settingLabels[index],
              value = value,
              active = current == index,
              compact = compact,
              enabled = enabled,
              modifier = Modifier.bringIntoViewRequester(targets[index]),
              change = { changeValue(index, it) },
              activate = if (index == 4) ({
                setSelectedIndex(index)
                editingInterval = true
              }) else null,
            )
          }
          BasicText(
            when (draft.frequency) {
              TvPlaybackFrequency.Daily -> "每日按当日计划播放一张，切换间隔不生效。"
              TvPlaybackFrequency.Fixed -> "保持当前照片，切换间隔不生效。"
              else -> "切换间隔支持 1 秒到 24 小时，可输入任意整数秒或分钟。"
            },
            style = TextStyle(color = mutedText, fontSize = 13.sp),
          )
          SettingsAction.entries.chunked(columns).forEach { actions ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(spacing)) {
              actions.forEach { action ->
                val index = firstAction + action.ordinal
                PlaybackActionButton(
                  label = action.label,
                  active = current == index,
                  primary = action == SettingsAction.Save,
                  enabled = enabled,
                  modifier = Modifier.weight(1f).bringIntoViewRequester(targets[index]),
                ) {
                  setSelectedIndex(index)
                  activate(action)
                }
              }
            }
          }
        }
      }
    }
  }
  if (editingInterval) PlaybackIntervalDialog(
    intervalMillis = draft.intervalMillis,
    minutes = intervalMinutes,
    onCancel = { editingInterval = false },
    onApply = {
      draft = draft.copy(intervalMillis = it)
      showSaveResult = false
      editingInterval = false
    },
  )
  pendingExit?.let { action ->
    DiscardPlaybackChanges(
      refresh = action == SettingsAction.Refresh,
      onCancel = { pendingExit = null },
      onDiscard = {
        pendingExit = null
        leave(action)
      },
    )
  }
}

@Composable
private fun PlaybackValueRow(
  label: String,
  value: String,
  active: Boolean,
  compact: Boolean,
  enabled: Boolean,
  modifier: Modifier,
  change: (Int) -> Unit,
  activate: (() -> Unit)? = null,
) {
  val shape = RoundedCornerShape(5.dp)
  Row(
    modifier
      .fillMaxWidth()
      .heightIn(min = if (compact) 48.dp else 56.dp)
      .background(if (active) accent.copy(alpha = .18f) else panelSoft, shape)
      .border(if (active) 2.dp else 1.dp, if (active) accent else stroke, shape)
      .semantics { selected = active }
      .focusProperties { canFocus = false }
      .clickable(enabled = enabled, role = Role.Button) { activate?.invoke() ?: change(1) }
      .padding(start = if (compact) 10.dp else 18.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    val textSize = if (compact) 15.sp else 17.sp
    BasicText(label, Modifier.weight(1f), style = TextStyle(color = if (active) warmText else mutedText, fontSize = textSize))
    PlaybackValueArrow("‹", "$label，上一项", enabled) { change(-1) }
    BasicText(
      value,
      Modifier.width(if (compact) 80.dp else 116.dp),
      style = TextStyle(color = warmText, fontSize = textSize, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center),
    )
    PlaybackValueArrow("›", "$label，下一项", enabled) { change(1) }
  }
}

@Composable
private fun PlaybackValueArrow(symbol: String, description: String, enabled: Boolean, onClick: () -> Unit) {
  Box(
    Modifier.width(48.dp).heightIn(min = 48.dp)
      .semantics { contentDescription = description }
      .focusProperties { canFocus = false }
      .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
    contentAlignment = Alignment.Center,
  ) {
    BasicText(symbol, style = TextStyle(color = if (enabled) accent else softText, fontSize = 26.sp))
  }
}

@Composable
private fun PlaybackIntervalDialog(
  intervalMillis: Long,
  minutes: Boolean,
  onCancel: () -> Unit,
  onApply: (Long) -> Unit,
) {
  val digitCount = if (minutes) 4 else 5
  var digits by remember { mutableStateOf((intervalMillis / if (minutes) 60_000L else 1_000L).toString().padStart(digitCount, '0')) }
  var selectedDigit by remember { mutableStateOf(digitCount - 1) }
  val value = playbackIntervalFromInput(digits, minutes)
  val focus = remember { FocusRequester() }
  fun setDigit(number: Int) {
    if (selectedDigit !in digits.indices) return
    digits = digits.toCharArray().also { it[selectedDigit] = ('0'.code + number.mod(10)).toChar() }.concatToString()
  }
  fun adjust(direction: Int) {
    if (selectedDigit in digits.indices) setDigit(digits[selectedDigit].digitToInt() + direction)
  }
  Dialog(onDismissRequest = onCancel, properties = DialogProperties(dismissOnClickOutside = false)) {
    LaunchedEffect(Unit) { focus.requestFocusWhenReady() }
    Column(
      Modifier.widthIn(max = 420.dp).fillMaxWidth()
        .background(deepBg, RoundedCornerShape(7.dp))
        .border(1.dp, stroke, RoundedCornerShape(7.dp))
        .focusRequester(focus)
        .onPreviewKeyEvent { event ->
          val number = event.nativeKeyEvent.keyCode - android.view.KeyEvent.KEYCODE_0
          when {
            number in 0..9 -> {
              if (shouldHandleTvActivation(event.type) && selectedDigit in digits.indices) {
                setDigit(number)
                selectedDigit = (selectedDigit + 1).coerceAtMost(digits.lastIndex)
              }
              true
            }
            event.key == Key.DirectionLeft || event.key == Key.DirectionRight -> {
              if (shouldHandleTvFocusMove(event.type)) {
                selectedDigit = (selectedDigit + if (event.key == Key.DirectionLeft) -1 else 1).coerceIn(0, digitCount + 1)
              }
              true
            }
            event.key == Key.DirectionUp || event.key == Key.DirectionDown -> {
              if (shouldHandleTvFocusMove(event.type)) adjust(if (event.key == Key.DirectionUp) 1 else -1)
              true
            }
            event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.NumPadEnter -> {
              if (shouldHandleTvActivation(event.type)) when (selectedDigit) {
                digitCount -> value?.let(onApply)
                digitCount + 1 -> onCancel()
                else -> adjust(1)
              }
              true
            }
            event.key == Key.Back -> {
              if (shouldHandleTvActivation(event.type)) onCancel()
              true
            }
            else -> false
          }
        }
        .focusable()
        .verticalScroll(rememberScrollState()).padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      BasicText("输入间隔（${if (minutes) "分钟" else "秒"}）",
        style = TextStyle(color = warmText, fontSize = 19.sp, fontWeight = FontWeight.SemiBold))
      BasicText("左右选位 · 上下改数字 · 确定加一\n触摸数字选位，使用 − / ＋ 调整",
        style = TextStyle(color = mutedText, fontSize = 13.sp))
      Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        digits.forEachIndexed { index, digit ->
          PlaybackActionButton(digit.toString(), selectedDigit == index, Modifier.weight(1f)) { selectedDigit = index }
        }
      }
      Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PlaybackActionButton("−", false, Modifier.weight(1f), enabled = selectedDigit in digits.indices) { adjust(-1) }
        PlaybackActionButton("＋", false, Modifier.weight(1f), enabled = selectedDigit in digits.indices) { adjust(1) }
      }
      BasicText(
        if (value == null) "请输入 1–${if (minutes) "1440 分钟" else "86400 秒"}"
        else "间隔 ${digits.toLong()} ${if (minutes) "分钟" else "秒"}",
        style = TextStyle(color = if (value == null) accent else mutedText, fontSize = 14.sp),
      )
      Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PlaybackActionButton("应用", selectedDigit == digitCount, Modifier.weight(1f), primary = true, enabled = value != null) {
          value?.let(onApply)
        }
        PlaybackActionButton("取消", selectedDigit == digitCount + 1, Modifier.weight(1f), onClick = onCancel)
      }
    }
  }
}

@Composable
private fun PlaybackActionButton(
  label: String,
  active: Boolean,
  modifier: Modifier,
  primary: Boolean = false,
  enabled: Boolean = true,
  onClick: () -> Unit,
) {
  val shape = RoundedCornerShape(5.dp)
  val fill = when {
    active -> accent
    primary -> accent.copy(alpha = .16f)
    else -> panelSoft
  }
  Box(
    modifier
      .heightIn(min = 48.dp)
      .background(fill, shape)
      .border(1.dp, if (primary || active) accent else stroke, shape)
      .semantics { selected = active }
      .focusProperties { canFocus = false }
      .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
      .padding(6.dp),
    contentAlignment = Alignment.Center,
  ) {
    val color = when {
      active -> deepBg
      !enabled -> softText
      primary -> accent
      else -> warmText
    }
    BasicText(label, style = TextStyle(color = color, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, textAlign = TextAlign.Center))
  }
}

@Composable
private fun DiscardPlaybackChanges(refresh: Boolean, onCancel: () -> Unit, onDiscard: () -> Unit) {
  Dialog(onDismissRequest = onCancel, properties = DialogProperties(dismissOnClickOutside = false)) {
    val focus = remember { FocusRequester() }
    var discard by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(7.dp)
    LaunchedEffect(Unit) { focus.requestFocus() }
    Column(
      Modifier
        .widthIn(max = 420.dp)
        .fillMaxWidth()
        .background(deepBg, shape)
        .border(1.dp, stroke, shape)
        .focusRequester(focus)
        .onPreviewKeyEvent { event ->
          when (event.key) {
            Key.DirectionLeft, Key.DirectionRight -> {
              if (shouldHandleTvFocusMove(event.type)) discard = event.key == Key.DirectionRight
              true
            }
            Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
              if (shouldHandleTvActivation(event.type)) {
                if (discard) onDiscard() else onCancel()
              }
              true
            }
            else -> false
          }
        }
        .focusable()
        .verticalScroll(rememberScrollState())
        .padding(18.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      BasicText("设置尚未保存", style = TextStyle(color = warmText, fontSize = 19.sp, fontWeight = FontWeight.SemiBold))
      BasicText(
        if (refresh) "刷新将放弃本次修改并返回相册列表。" else "返回将放弃本次修改。",
        style = TextStyle(color = mutedText, fontSize = 15.sp),
      )
      Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PlaybackActionButton("继续调整", !discard, Modifier.weight(1f), onClick = onCancel)
        PlaybackActionButton(if (refresh) "放弃并刷新" else "放弃并返回", discard, Modifier.weight(1f), onClick = onDiscard)
      }
    }
  }
}
