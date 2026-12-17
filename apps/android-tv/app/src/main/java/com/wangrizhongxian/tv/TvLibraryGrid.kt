package com.wangrizhongxian.tv

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.ImageLoader
import coil3.compose.AsyncImage

internal fun moveLibraryCursor(index: Int, count: Int, columns: Int, key: Key): Int {
  if (count <= 0) return 0
  val next = when (key) {
    Key.DirectionLeft -> index - 1
    Key.DirectionRight -> index + 1
    Key.DirectionUp -> index - columns
    Key.DirectionDown -> if (index / columns < (count - 1) / columns) index + columns else index
    else -> index
  }
  return next.coerceIn(0, count - 1)
}

internal fun TvPlaylistItem.queuePreviewUrl(staticPosters: Boolean, authorized: Boolean): String = when {
  !authorized -> ""
  staticPosters -> posterImageUrl
  else -> displayImageUrl
}

private data class LibraryTile(
  val image: String,
  val title: String,
  val note: String,
  val imageScale: ContentScale = ContentScale.Crop,
)
private data class LibraryAction(val title: String, val run: () -> Unit)

@Composable
internal fun TvAlbumSelectionScreen(
  albums: List<TvAlbum>, imageLoader: ImageLoader, selectedIndex: Int,
  setSelectedIndex: (Int) -> Unit, onSelectAlbum: (Int) -> Unit,
  onRefresh: () -> Unit, onHelp: () -> Unit, onOpenSystem: () -> Unit,
  onLogout: () -> Unit, offline: Boolean,
) {
  TvLibraryGrid(
    title = if (offline) "播放相册 · 离线" else "播放相册",
    imageLoader = imageLoader, count = albums.size, selectedIndex = selectedIndex,
    setSelectedIndex = setSelectedIndex, onSelect = onSelectAlbum,
    actions = listOf(
      LibraryAction("刷新", onRefresh), LibraryAction("帮助", onHelp),
      LibraryAction("系统信息", onOpenSystem), LibraryAction("退出登录", onLogout),
    ),
    tile = { i ->
      val album = albums[i]
      LibraryTile(album.coverUrl.ifBlank { album.items.firstOrNull()?.displayImageUrl.orEmpty() },
        album.title, "${album.photoCount} 张")
    },
  )
}

@Composable
internal fun TvQueueScreen(
  imageLoader: ImageLoader, items: List<TvPlaylistItem>, selectedIndex: Int, playingIndex: Int, staticPosters: Boolean,
  offline: Boolean, previewsAuthorized: Boolean,
  onBack: () -> Unit, setSelectedIndex: (Int) -> Unit, onConfirm: (Int) -> Unit,
) {
  TvLibraryGrid(
    title = "播放队列", imageLoader = imageLoader, count = items.size,
    selectedIndex = selectedIndex, setSelectedIndex = setSelectedIndex,
    onSelect = onConfirm, playingIndex = playingIndex,
    emptyHint = if (staticPosters) "暂无可播放海报" else "",
    playbackOffline = offline,
    actions = buildList {
      if (playingIndex in items.indices) add(LibraryAction("定位当前") { setSelectedIndex(playingIndex) })
      add(LibraryAction("返回播放", onBack))
    },
    tile = { i ->
      val item = items[i]
      val title = listOf(item.captionTitle, item.capturePlace, item.playbackDate).firstOrNull { it.isNotBlank() }
      LibraryTile(
        image = item.queuePreviewUrl(staticPosters, previewsAuthorized),
        title = title.orEmpty(),
        note = if (i == playingIndex) "播放中" else "第 ${i + 1} 张",
        imageScale = if (staticPosters) ContentScale.Fit else ContentScale.Crop,
      )
    },
  )
}

@Composable
private fun TvLibraryGrid(
  title: String, imageLoader: ImageLoader, count: Int, selectedIndex: Int, setSelectedIndex: (Int) -> Unit,
  onSelect: (Int) -> Unit, actions: List<LibraryAction>, playingIndex: Int? = null, emptyHint: String = "",
  playbackOffline: Boolean? = null,
  tile: (Int) -> LibraryTile,
) {
  val focus = remember { FocusRequester() }
  var action by remember { mutableIntStateOf(-1) }
  BackHandler(enabled = action >= 0) { action = -1 }
  val current = selectedIndex.coerceIn(0, (count - 1).coerceAtLeast(0))
  LaunchedEffect(Unit) { focus.requestFocusWhenReady() }
  val backdrop = if (count > 0) tile(playingIndex?.takeIf { it in 0 until count } ?: current).image else null
  TvShell(backgroundImage = backdrop, imageLoader = imageLoader, playbackOffline = playbackOffline) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
      val compact = maxHeight < 450.dp || maxWidth < 720.dp
      val columns = when {
        maxWidth < 580.dp -> 2
        maxWidth < 920.dp -> 3
        playingIndex != null && maxWidth >= 1160.dp -> 5
        else -> 4
      }
      val rows = if (maxHeight < 340.dp) 1 else if (playingIndex != null && maxHeight >= 680.dp) 3 else 2
      val capacity = columns * rows
      val start = current / capacity * capacity
      val gap = if (compact) 8.dp else 16.dp
      fun select(index: Int) {
        action = -1
        if (count > 0) setSelectedIndex(index.coerceIn(0, count - 1))
      }
      fun runAction(index: Int) {
        action = -1
        actions.getOrNull(index)?.run?.invoke()
      }
      Column(
        Modifier.fillMaxSize().focusRequester(focus)
          .onPreviewKeyEvent { event ->
            when (event.key) {
              Key.DirectionLeft, Key.DirectionRight, Key.DirectionUp, Key.DirectionDown -> {
                if (shouldHandleTvFocusMove(event.type)) {
                  when {
                    action >= 0 -> when (event.key) {
                      Key.DirectionLeft -> action = (action - 1).coerceAtLeast(0)
                      Key.DirectionRight -> action = (action + 1).coerceAtMost(actions.lastIndex)
                      Key.DirectionDown -> action = -1
                    }
                    event.key == Key.DirectionUp && current < columns -> action = 0
                    else -> select(moveLibraryCursor(current, count, columns, event.key))
                  }
                }
                true
              }
              Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                if (shouldHandleTvActivation(event.type)) {
                  if (action >= 0) runAction(action) else if (count > 0) onSelect(current)
                }
                true
              }
              Key.Menu -> {
                if (shouldHandleTvActivation(event.type)) action = if (action < 0) 0 else -1
                true
              }
              Key.PageUp, Key.PageDown -> {
                if (shouldHandleTvFocusMove(event.type)) select(current + if (event.key == Key.PageDown) capacity else -capacity)
                true
              }
              else -> false
            }
          }.focusable()
          .padding(horizontal = if (compact) 18.dp else 38.dp, vertical = if (compact) 10.dp else 24.dp),
        verticalArrangement = Arrangement.spacedBy(gap),
      ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap), verticalAlignment = Alignment.CenterVertically) {
          BasicText(title, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = TextStyle(color = warmText, fontSize = if (compact) 20.sp else 26.sp, fontWeight = FontWeight.SemiBold))
          actions.forEachIndexed { index, item ->
            GridAction(item.title, action == index, compact) { runAction(index) }
          }
        }
        repeat(rows) { row ->
          Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
            repeat(columns) { col ->
              val index = start + row * columns + col
              val slot = Modifier.weight(1f).fillMaxHeight()
              if (index < count) {
                GridTile(slot, imageLoader, tile(index), action < 0 && current == index, compact, playbackOffline) {
                  select(index)
                  onSelect(index)
                }
              } else Spacer(slot)
            }
          }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(gap)) {
          val hint = when {
            action >= 0 -> "左右选择   确定执行   ↓ 返回列表"
            count == 0 && emptyHint.isNotBlank() -> emptyHint
            compact -> "方向键选择   确定播放"
            else -> "方向键选择     确定播放     菜单键打开操作"
          }
          BasicText(hint, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = TextStyle(color = mutedText, fontSize = if (compact) 13.sp else 16.sp))
          if (playingIndex == null && count > 0) {
            BasicText(tile(current).title, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis,
              style = TextStyle(color = warmText, fontSize = if (compact) 14.sp else 17.sp))
          }
          if (start > 0) GridAction("上一页", false, compact) { select(start - capacity) }
          BasicText(playbackPageLabel(current, count), style = TextStyle(color = warmText, fontSize = 16.sp))
          if (start + capacity < count) GridAction("下一页", false, compact) { select(start + capacity) }
        }
      }
    }
  }
}

@Composable
private fun GridAction(label: String, active: Boolean, compact: Boolean, onClick: () -> Unit) {
  val shape = RoundedCornerShape(10.dp)
  Box(Modifier.clip(shape).background(if (active) accent else panel).border(1.dp, if (active) accent else stroke, shape)
    .clickable(onClick = onClick).padding(horizontal = if (compact) 10.dp else 16.dp, vertical = 9.dp)) {
    BasicText(label, style = TextStyle(color = if (active) deepBg else warmText, fontSize = if (compact) 14.sp else 16.sp))
  }
}

@Composable
private fun GridTile(
  modifier: Modifier, imageLoader: ImageLoader, item: LibraryTile, selected: Boolean,
  compact: Boolean, playbackOffline: Boolean?, onClick: () -> Unit,
) {
  val shape = RoundedCornerShape(14.dp)
  Box(modifier.clip(shape).background(panel).border(if (selected) 4.dp else 1.dp, if (selected) accent else stroke, shape)
    .clickable(onClick = onClick)) {
    if (item.image.isNotBlank()) {
      val context = LocalContext.current
      val model = remember(context, item.image, playbackOffline) {
        if (playbackOffline == null) item.image else playbackThumbnailRequest(context, item.image, playbackOffline)
      }
      AsyncImage(model = model, imageLoader = imageLoader, contentDescription = null,
        contentScale = item.imageScale, modifier = Modifier.fillMaxSize())
    }
    Row(
      Modifier.fillMaxWidth().align(Alignment.BottomCenter)
        .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.9f))))
        .padding(start = 12.dp, end = 12.dp, top = 24.dp, bottom = if (compact) 9.dp else 14.dp),
      horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
      BasicText(item.title, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
        style = TextStyle(color = warmText, fontSize = if (compact) 15.sp else 19.sp, fontWeight = FontWeight.SemiBold))
      BasicText(item.note, style = TextStyle(color = if (selected) accent else warmText, fontSize = if (compact) 13.sp else 15.sp))
    }
  }
}
