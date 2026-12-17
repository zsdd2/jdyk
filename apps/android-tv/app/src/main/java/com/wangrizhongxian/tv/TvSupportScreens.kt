package com.wangrizhongxian.tv

import android.os.Build
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

private fun backendHost(serverUrl: String): String {
  val url = serverUrl.trim().toHttpUrlOrNull() ?: return "无法识别后台地址"
  val host = if (':' in url.host) "[${url.host}]" else url.host
  return "$host:${url.port}"
}

@Composable
internal fun TvConnectingScreen(serverUrl: String, onBack: () -> Unit) {
  SupportPanel("正在连接后台", listOf("取消" to onBack)) { compact ->
    SupportRow("后台主机", backendHost(serverUrl), compact)
    val progress = rememberInfiniteTransition(label = "连接后台").animateFloat(
      initialValue = 0f,
      targetValue = 1f,
      animationSpec = infiniteRepeatable(tween(950), RepeatMode.Reverse),
      label = "等待响应",
    )
    Box(Modifier.fillMaxWidth().height(3.dp).background(stroke)) {
      Box(Modifier.fillMaxWidth(0.25f).height(3.dp).graphicsLayer {
        translationX = size.width * 3f * progress.value
      }.background(accent))
    }
  }
}

@Composable
internal fun TvRecoveryScreen(
  title: String,
  detail: String,
  backLabel: String,
  onBack: () -> Unit,
  onRetry: () -> Unit,
) {
  SupportPanel(title, listOf("重试" to onRetry, backLabel to onBack)) { compact ->
    BasicText(
      text = detail,
      style = TextStyle(color = mutedText, fontSize = if (compact) 15.sp else 18.sp, lineHeight = if (compact) 22.sp else 28.sp),
    )
  }
}

@Composable
internal fun TvSystemInfoScreen(
  serverUrl: String,
  onBack: () -> Unit,
  onHelp: () -> Unit,
  onCheckUpdate: () -> Unit,
) {
  SupportPanel(
    title = "系统信息",
    actions = listOf("检查更新" to onCheckUpdate, "使用帮助" to onHelp, "返回" to onBack),
    maxPanelWidth = 620.dp,
  ) { compact ->
    SupportRow("应用版本", "v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})", compact)
    SupportRow("设备型号", Build.MODEL.orEmpty().ifBlank { "未知型号" }, compact)
    SupportRow("系统版本", "Android ${Build.VERSION.RELEASE}", compact)
    SupportRow("后台主机", backendHost(serverUrl), compact)
  }
}

private val albumHelp = listOf(
  "方向键" to "上下左右选择相册",
  "确定" to "直接播放所选相册",
  "上键" to "在首行进入上方操作区",
  "菜单键" to "在相册和上方操作区之间切换",
)

private val playbackHelp = listOf(
  "左 / 右" to "上一张 / 下一张",
  "确定" to "暂停或继续，播放失败时重试",
  "上键" to "打开照片队列",
  "下键" to "选择播放模式",
  "菜单键" to "打开更多操作",
  "返回" to "先收起菜单或控制栏，再回到相册",
)

@Composable
internal fun TvHelpScreen(onBack: () -> Unit) {
  SupportPanel("使用帮助", listOf("返回" to onBack), maxPanelWidth = 860.dp) { compact ->
    BoxWithConstraints(Modifier.fillMaxWidth()) {
      if (maxWidth >= 560.dp) {
        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
          HelpSection("选择相册", albumHelp, compact, Modifier.weight(1f))
          HelpSection("播放照片", playbackHelp, compact, Modifier.weight(1.15f))
        }
      } else {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
          HelpSection("选择相册", albumHelp, compact)
          HelpSection("播放照片", playbackHelp, compact)
        }
      }
    }
  }
}

@Composable
private fun HelpSection(
  title: String,
  entries: List<Pair<String, String>>,
  compact: Boolean,
  modifier: Modifier = Modifier,
) {
  Column(modifier, verticalArrangement = Arrangement.spacedBy(if (compact) 5.dp else 10.dp)) {
    BasicText(
      text = title,
      modifier = Modifier.semantics { heading() },
      style = TextStyle(color = accent, fontSize = if (compact) 16.sp else 19.sp, fontWeight = FontWeight.SemiBold),
    )
    entries.forEach { (key, value) -> SupportRow(key, value, compact, keyLabel = true) }
  }
}

@Composable
private fun SupportRow(label: String, value: String, compact: Boolean, keyLabel: Boolean = false) {
  val style = TextStyle(color = warmText, fontSize = if (compact) 14.sp else 17.sp)
  Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    BasicText(
      text = label,
      modifier = if (keyLabel) {
        Modifier.width(if (compact) 58.dp else 72.dp).background(panelSoft, RoundedCornerShape(6.dp)).padding(vertical = 3.dp)
      } else {
        Modifier.width(if (compact) 80.dp else 106.dp)
      },
      style = style.copy(color = if (keyLabel) warmText else mutedText, textAlign = if (keyLabel) TextAlign.Center else TextAlign.Start),
    )
    BasicText(text = value, modifier = Modifier.weight(1f).padding(start = 10.dp), style = style)
  }
}

@Composable
private fun SupportPanel(
  title: String,
  actions: List<Pair<String, () -> Unit>>,
  maxPanelWidth: Dp = 500.dp,
  content: @Composable (compact: Boolean) -> Unit,
) {
  val first = remember { FocusRequester() }
  val scroll = rememberScrollState()
  val scope = rememberCoroutineScope()
  LaunchedEffect(Unit) { first.requestFocusWhenReady() }

  TvShell {
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
      val compact = maxHeight < 440.dp || maxWidth < 640.dp
      val shape = RoundedCornerShape(16.dp)
      Column(
        modifier = Modifier
          .padding(if (compact) 10.dp else 24.dp)
          .widthIn(max = maxPanelWidth)
          .fillMaxWidth()
          .background(panel, shape)
          .border(1.dp, stroke, shape)
          .padding(if (compact) 12.dp else 28.dp)
          .onPreviewKeyEvent { event ->
            val direction = when (event.key) {
              Key.DirectionUp -> -1
              Key.DirectionDown -> 1
              else -> return@onPreviewKeyEvent false
            }
            if (event.type == KeyEventType.KeyDown) {
              scope.launch { scroll.scrollBy(direction * scroll.viewportSize * 0.75f) }
            }
            true
          },
        verticalArrangement = Arrangement.spacedBy(if (compact) 10.dp else 20.dp),
      ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
          BasicText(
            text = title,
            modifier = Modifier.weight(1f).semantics { heading() },
            style = TextStyle(color = warmText, fontSize = if (compact) 21.sp else 26.sp, fontWeight = FontWeight.SemiBold),
          )
          if (scroll.canScrollForward || scroll.canScrollBackward) {
            BasicText("上下键滚动", style = TextStyle(color = mutedText, fontSize = 14.sp))
          }
        }
        Column(
          modifier = Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(scroll),
          verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 14.dp),
        ) { content(compact) }
        Row(
          modifier = Modifier.align(Alignment.CenterHorizontally).widthIn(max = 196.dp * actions.size).fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 14.dp),
        ) {
          actions.forEachIndexed { index, (label, onClick) ->
            val modifier = Modifier.weight(1f)
            SupportButton(label, onClick, compact, if (index == 0) modifier.focusRequester(first) else modifier)
          }
        }
      }
    }
  }
}

@Composable
private fun SupportButton(label: String, onClick: () -> Unit, compact: Boolean, modifier: Modifier) {
  var focused by remember { mutableStateOf(false) }
  val shape = RoundedCornerShape(10.dp)
  Box(
    modifier = modifier
      .heightIn(min = 48.dp)
      .onFocusChanged { focused = it.isFocused }
      .focusProperties { canFocus = true }
      .clip(shape)
      .background(if (focused) accent else panelSoft)
      .border(if (focused) 2.dp else 1.dp, if (focused) warmText else stroke, shape)
      .clickable(role = Role.Button, onClick = onClick)
      .padding(horizontal = 4.dp, vertical = 8.dp),
    contentAlignment = Alignment.Center,
  ) {
    BasicText(
      text = label,
      style = TextStyle(
        color = if (focused) deepBg else warmText,
        fontSize = if (compact) 15.sp else 17.sp,
        fontWeight = FontWeight.SemiBold,
        textAlign = TextAlign.Center,
      ),
    )
  }
}
