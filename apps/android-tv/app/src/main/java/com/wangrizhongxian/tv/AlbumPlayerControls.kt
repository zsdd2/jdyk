package com.wangrizhongxian.tv

import android.view.KeyEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

internal enum class AlbumControl(val title: String, val compactTitle: String = title, val mode: AlbumPlaybackMode? = null) {
  Previous("上一张"), Toggle("暂停"), Next("下一张"),
  SlowPan("慢推拉", mode = AlbumPlaybackMode.SlowPan),
  Gallery("空间画廊", "画廊", AlbumPlaybackMode.Gallery),
  Split("动态分屏", "分屏", AlbumPlaybackMode.Split),
  Poster("自动播放", "自动", AlbumPlaybackMode.Auto),
  StaticPoster("静态海报", "静态海报", AlbumPlaybackMode.StaticPoster),
  StaticOriginal("原图静态", "原图静态", AlbumPlaybackMode.StaticOriginal),
  Menu("菜单"), Modes("播放模式"), Settings("播放设置"), Queue("照片队列"), Exit("返回相册"), Retry("重试"),
}

internal class AlbumPlayerControls(@Suppress("UNUSED_PARAMETER") hasPosters: Boolean) {
  private fun barItems() = listOf(
    AlbumControl.Previous, AlbumControl.Toggle, AlbumControl.Next,
    AlbumControl.StaticPoster, AlbumControl.StaticOriginal,
    AlbumControl.SlowPan, AlbumControl.Gallery, AlbumControl.Split,
    AlbumControl.Poster, AlbumControl.Menu,
  )
  var bar by mutableStateOf(barItems())
    private set
  val menu = listOf(AlbumControl.Toggle, AlbumControl.Settings, AlbumControl.Queue, AlbumControl.Modes, AlbumControl.Exit)
  private var barOpen by mutableStateOf(false)
  var menuOpen by mutableStateOf(false)
    private set
  var barIndex by mutableIntStateOf(0)
    private set
  var menuIndex by mutableIntStateOf(0)
    private set
  var interaction by mutableIntStateOf(0)
    private set
  val barVisible get() = barOpen && !menuOpen
  val visible get() = barOpen || menuOpen

  // Availability changes affect rendering fallback, never the user's selected mode or focus.
  @Suppress("UNUSED_PARAMETER")
  fun updatePosters(hasPosters: Boolean) = Unit

  fun showBar(playbackMode: AlbumPlaybackMode) {
    menuOpen = false
    barOpen = true
    barIndex = bar.indexOfFirst { it.mode == playbackMode }.takeIf { it >= 0 } ?: bar.indexOf(AlbumControl.SlowPan)
    interaction++
  }

  fun showMenu() {
    menuIndex = 0
    menuOpen = true
  }

  fun dismiss() {
    if (menuOpen) menuOpen = false else barOpen = false
  }

  fun close() {
    menuOpen = false
    barOpen = false
  }

  fun select(control: AlbumControl) {
    if (barVisible) {
      val index = bar.indexOf(control)
      if (index >= 0) barIndex = index
      interaction++
    }
  }

  // Consume both edges before Compose moves focus or invokes a touch button a second time.
  fun handleKey(code: Int, released: Boolean, failed: Boolean, activate: (AlbumControl) -> Unit): Boolean {
    when (code) {
      KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE -> if (released) {
        if (visible) dismiss() else activate(AlbumControl.Exit)
      }
      KeyEvent.KEYCODE_MENU -> if (released) {
        if (menuOpen) dismiss() else showMenu()
      }
      KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> if (released) activate(AlbumControl.Toggle)
      KeyEvent.KEYCODE_MEDIA_PREVIOUS -> if (released) activate(AlbumControl.Previous)
      KeyEvent.KEYCODE_MEDIA_NEXT -> if (released) activate(AlbumControl.Next)
      KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> if (released) {
        activate(when {
          menuOpen -> menu[menuIndex]
          barOpen -> bar[barIndex]
          failed -> AlbumControl.Retry
          else -> AlbumControl.Toggle
        })
      }
      KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> if (released && !menuOpen) {
        val left = code == KeyEvent.KEYCODE_DPAD_LEFT
        if (barOpen) {
          barIndex = (barIndex + if (left) -1 else 1).coerceIn(bar.indices)
          interaction++
        } else activate(if (left) AlbumControl.Previous else AlbumControl.Next)
      }
      KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> if (released) {
        val up = code == KeyEvent.KEYCODE_DPAD_UP
        when {
          menuOpen -> menuIndex = (menuIndex + if (up) -1 else 1).coerceIn(menu.indices)
          up -> activate(AlbumControl.Queue)
          barOpen -> showMenu()
          else -> activate(AlbumControl.Modes)
        }
      }
      else -> return false
    }
    return true
  }
}
