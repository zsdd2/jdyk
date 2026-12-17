package com.wangrizhongxian.tv

import android.app.Activity
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.KeyEvent as AndroidKeyEvent
import android.view.View
import androidx.activity.compose.BackHandler
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.geometry.Offset
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.tv.material3.Button
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.ImageLoader
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.svg.SvgDecoder
import kotlinx.coroutines.Job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException

internal suspend fun FocusRequester.requestFocusWhenReady() {
  withFrameNanos { }
  runCatching { requestFocus() }
}

fun shouldHandleTvFocusMove(type: KeyEventType): Boolean = type == KeyEventType.KeyDown

fun shouldHandleTvActivation(type: KeyEventType): Boolean = type == KeyEventType.KeyUp

private val Context.settingsDataStore by preferencesDataStore("wangri_zhongxian_tv")
private val serverUrlKey = stringPreferencesKey("server_url")
private val usernameKey = stringPreferencesKey("username")
private val passwordKey = stringPreferencesKey("password")
private val deviceTokenKey = stringPreferencesKey("device_token")
private val rememberPasswordKey = booleanPreferencesKey("remember_password")
private val autoLoginKey = booleanPreferencesKey("auto_login")
private val playbackModeKey = stringPreferencesKey("playback_mode")
private val playbackThemeKey = intPreferencesKey("playback_theme")
private val reducedMotionKey = booleanPreferencesKey("reduced_motion")
private val playbackIntervalKey = longPreferencesKey("playback_interval_ms")
private val playbackFrequencyKey = stringPreferencesKey("playback_frequency")
private const val defaultPlaybackInterval = 14_000L
private fun validInterval(millis: Long?) = millis?.takeIf { it in 1_000L..86_400_000L } ?: defaultPlaybackInterval

internal data class TvPlaybackPreferences(
  val mode: AlbumPlaybackMode = AlbumPlaybackMode.Auto,
  val themeId: Int = 0,
  val reducedMotion: Boolean = false,
  val intervalMillis: Long = defaultPlaybackInterval,
  val frequency: TvPlaybackFrequency = TvPlaybackFrequency.Loop,
)

internal fun readPlaybackPreferences(preferences: Preferences): TvPlaybackPreferences = TvPlaybackPreferences(
  mode = AlbumPlaybackMode.entries.firstOrNull { it.name == preferences[playbackModeKey] } ?: AlbumPlaybackMode.Auto,
  themeId = preferences[playbackThemeKey]?.takeIf { it in 0..9 } ?: 0,
  reducedMotion = preferences[reducedMotionKey] ?: false,
  intervalMillis = validInterval(preferences[playbackIntervalKey]).let {
    if (preferences[playbackFrequencyKey] == null) it.coerceAtLeast(defaultPlaybackInterval) else it
  },
  frequency = TvPlaybackFrequency.entries.firstOrNull { it.name == preferences[playbackFrequencyKey] } ?: TvPlaybackFrequency.Loop,
)

internal fun writePlaybackPreferences(preferences: MutablePreferences, settings: TvPlaybackPreferences) {
  preferences[playbackModeKey] = settings.mode.name
  preferences[playbackThemeKey] = settings.themeId.takeIf { it in 0..9 } ?: 0
  preferences[reducedMotionKey] = settings.reducedMotion
  preferences[playbackIntervalKey] = validInterval(settings.intervalMillis)
  preferences[playbackFrequencyKey] = settings.frequency.name
}

internal fun playbackVisitAfterSavingPreferences(
  currentVisit: Long,
  current: TvPlaybackPreferences,
  saved: TvPlaybackPreferences,
): Long = if (saved == current) currentVisit else currentVisit + 1

private const val fallbackServerUrl = "http://192.168.10.166:3999"

internal val accent = Color(0xFFD69A45)
internal val warmText = Color(0xFFFFF3DF)
internal val mutedText = Color(0xA6FFF3DF)
internal val softText = Color(0x73FFF3DF)
internal val panel = Color(0xCC0B1014)
internal val panelSoft = Color(0x9910181E)
internal val stroke = Color(0x2EFFF3DF)
internal val deepBg = Color(0xFF05090D)

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)

    enterImmersiveMode()
    setContent {
      MaterialTheme {
        TvMemoryApp()
      }
    }
  }

  override fun onWindowFocusChanged(hasFocus: Boolean) {
    super.onWindowFocusChanged(hasFocus)
    if (hasFocus) {
      enterImmersiveMode()
    }
  }

  private fun enterImmersiveMode() {
    @Suppress("DEPRECATION")
    window.decorView.systemUiVisibility = (
      View.SYSTEM_UI_FLAG_FULLSCREEN or
        View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
        View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
        View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
        View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
        View.SYSTEM_UI_FLAG_LAYOUT_STABLE
      )
  }
}

@Composable
private fun TvMemoryApp() {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val httpClient = remember { OkHttpClient() }
  val imageLoader = remember {
    ImageLoader.Builder(context)
      .components { add(SvgDecoder.Factory()) }
      .build()
  }

  var screen by remember { mutableStateOf(TvAppScreen.Login) }
  var helpOrigin by remember { mutableStateOf(TvAppScreen.AlbumSelection) }
  var connection by remember { mutableStateOf<Job?>(null) }
  var connectingFrom by remember { mutableStateOf(TvAppScreen.Login) }
  var retryAlbumId by remember { mutableStateOf<String?>(null) }
  var serverUrl by remember { mutableStateOf(defaultServerUrl()) }
  var username by remember { mutableStateOf("admin") }
  var password by remember { mutableStateOf("admin123") }
  var rememberPassword by remember { mutableStateOf(true) }
  var autoLoginEnabled by remember { mutableStateOf(false) }
  var deviceToken by remember { mutableStateOf("") }
  var statusText by remember { mutableStateOf("系统已就绪，等待登录") }
  var albums by remember { mutableStateOf<List<TvAlbum>>(emptyList()) }
  var playlistItems by remember { mutableStateOf<List<TvPlaylistItem>>(emptyList()) }
  var selectedAlbumIndex by remember { mutableIntStateOf(0) }
  var selectedQueueIndex by remember { mutableIntStateOf(0) }
  var currentItemIndex by remember { mutableIntStateOf(0) }
  var playbackSessionSeed by remember { mutableIntStateOf(0) }
  var visitNonce by remember { mutableLongStateOf(0L) }
  val playbackSession = remember { AlbumPlaybackSession() }
  val renderCache = remember { AlbumRenderCache() }
  var playbackPreferences by remember { mutableStateOf(TvPlaybackPreferences()) }
  var savingPlaybackPreferences by remember { mutableStateOf(false) }
  var playbackPreferencesMessage by remember { mutableStateOf("") }
  var settingsIndex by remember { mutableIntStateOf(0) }
  var playbackStatusText by remember { mutableStateOf("") }
  var playbackOffline by remember { mutableStateOf(false) }
  var playbackDay by remember { mutableStateOf(shanghaiPlaybackDate()) }
  var lastReportedDay by remember(deviceToken) { mutableStateOf<String?>(null) }
  var showLogoutDialog by remember { mutableStateOf(false) }
  var updateUiState by remember { mutableStateOf<TvUpdateUiState>(TvUpdateUiState.Idle) }
  var updateCheckedThisSession by remember { mutableStateOf(false) }
  var pendingInstallFile by remember { mutableStateOf<File?>(null) }

  val activeAlbum = albums.getOrNull(selectedAlbumIndex)
  val activePlaylist = remember(activeAlbum, playlistItems) { activeAlbum?.playbackItems() ?: playlistItems }
  val activeItem = activePlaylist.getOrNull(currentItemIndex)
  val fixed = remember { context.getSharedPreferences("fixed_photos", Context.MODE_PRIVATE) }
  fun fixedKey(albumId: String) = "${normalizeApiBase(serverUrl)}\n$username\n$albumId"

  fun startPlayback(album: TvAlbum) {
    val preferred = if (playbackPreferences.frequency == TvPlaybackFrequency.Fixed) {
      fixed.getString(fixedKey(album.albumId), null)
    } else null
    currentItemIndex = playbackStartIndex(album.items, playbackPreferences, shanghaiPlaybackDate(), preferred)
    selectedQueueIndex = currentItemIndex
    playbackStatusText = ""
    playbackSessionSeed = playbackSessionSeed.nextPlaybackSessionSeed()
    visitNonce++
    playbackSession.clear()
    renderCache.clear()
    screen = TvAppScreen.Player
  }

  fun savePlaybackPreferences(settings: TvPlaybackPreferences) {
    if (savingPlaybackPreferences) return
    savingPlaybackPreferences = true
    playbackPreferencesMessage = "正在保存…"
    scope.launch {
      try {
        val saved = context.settingsDataStore.edit { writePlaybackPreferences(it, settings) }
        val savedPreferences = readPlaybackPreferences(saved)
        if (savedPreferences.mode != playbackPreferences.mode) {
          val paused = renderCache.paused
          renderCache.clear()
          renderCache.paused = paused
        }
        val album = albums.getOrNull(selectedAlbumIndex)
        if (album != null && savedPreferences != playbackPreferences) {
          val preferredId = album.items.getOrNull(currentItemIndex)?.photoId
          currentItemIndex = playbackStartIndex(album.items, savedPreferences, shanghaiPlaybackDate(), preferredId,
            renderCache.failures(savedPreferences.mode))
          selectedQueueIndex = currentItemIndex
          if (savedPreferences.frequency == TvPlaybackFrequency.Fixed) {
            fixed.edit().putString(fixedKey(album.albumId), album.items.getOrNull(currentItemIndex)?.photoId).apply()
          }
        }
        visitNonce = playbackVisitAfterSavingPreferences(visitNonce, playbackPreferences, savedPreferences)
        playbackPreferences = savedPreferences
        playbackPreferencesMessage = "播放设置已保存"
      } catch (_: IOException) {
        playbackPreferencesMessage = "保存失败，请重试"
      } finally {
        savingPlaybackPreferences = false
      }
    }
  }

  fun checkForAppUpdate(manual: Boolean) {
    if (serverUrl.isBlank()) {
      if (manual) updateUiState = TvUpdateUiState.Error("请先配置后台地址")
      return
    }
    scope.launch {
      updateUiState = TvUpdateUiState.Checking(manual)
      val result = AppUpdateManager.fetchLatest(serverUrl, httpClient)
      result.fold(
        onSuccess = { info ->
          if (info != null) {
            updateUiState = TvUpdateUiState.Available(info)
          } else {
            updateUiState = if (manual) {
              TvUpdateUiState.Error("当前已是最新版本")
            } else {
              TvUpdateUiState.Idle
            }
          }
        },
        onFailure = { error ->
          updateUiState = if (manual) {
            TvUpdateUiState.Error(error.message ?: "更新检测失败")
          } else {
            TvUpdateUiState.Idle
          }
        },
      )
    }
  }

  fun startAppUpdateDownload(info: TvAppUpdateInfo) {
    val activity = context as? Activity
    if (activity == null) {
      updateUiState = TvUpdateUiState.Error("无法获取当前窗口")
      return
    }
    if (
      AppUpdateManager.shouldBlockDownloadForInstallPermission(Build.VERSION.SDK_INT) &&
      !AppUpdateManager.canRequestPackageInstalls(activity)
    ) {
      AppUpdateManager.openInstallPermission(activity)
      updateUiState = TvUpdateUiState.Error("请允许本应用安装未知来源应用后重试")
      return
    }

    scope.launch {
      updateUiState = TvUpdateUiState.Downloading(info, 0)
      val result = AppUpdateManager.downloadApk(context, info, httpClient) { progress ->
        scope.launch {
          if (updateUiState is TvUpdateUiState.Downloading) {
            updateUiState = TvUpdateUiState.Downloading(info, progress)
          }
        }
      }
      updateUiState = result.fold(
        onSuccess = { file -> TvUpdateUiState.ReadyToInstall(info, file) },
        onFailure = { error -> TvUpdateUiState.Error(error.message ?: "更新包下载失败") },
      )
    }
  }

  fun launchDownloadedUpdate(activity: Activity, file: File) {
    pendingInstallFile = null
    AppUpdateManager.launchInstall(activity, file).onFailure { error ->
      updateUiState = TvUpdateUiState.Error(error.message ?: "无法打开系统安装程序")
    }
  }

  fun installDownloadedUpdate(file: File) {
    val activity = context as? Activity
    if (activity == null) {
      updateUiState = TvUpdateUiState.Error("无法获取当前窗口")
      return
    }
    if (!AppUpdateManager.canRequestPackageInstalls(activity)) {
      pendingInstallFile = file
      AppUpdateManager.openInstallPermission(activity)
      return
    }
    launchDownloadedUpdate(activity, file)
  }

  val lifecycleOwner = LocalLifecycleOwner.current
  var foregroundVisible by remember(lifecycleOwner) {
    mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
  }
  DisposableEffect(lifecycleOwner, playbackSession) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_RESUME) foregroundVisible = true
      if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
        foregroundVisible = false
        playbackSession.suspendClock()
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
      playbackSession.suspendClock()
    }
  }
  DisposableEffect(screen, playbackSession) {
    if (screen != TvAppScreen.Player) playbackSession.suspendClock()
    onDispose { playbackSession.suspendClock() }
  }
  DisposableEffect(lifecycleOwner, pendingInstallFile) {
    val observer = LifecycleEventObserver { _, event ->
      if (event != Lifecycle.Event.ON_RESUME) return@LifecycleEventObserver
      val activity = context as? Activity ?: return@LifecycleEventObserver
      val file = pendingInstallFile
      if (
        AppUpdateManager.shouldLaunchPendingInstall(
          hasPendingInstall = file != null,
          canInstallPackages = AppUpdateManager.canRequestPackageInstalls(activity),
        )
      ) {
        launchDownloadedUpdate(activity, requireNotNull(file))
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }

  LaunchedEffect(screen) {
    if (screen !in setOf(TvAppScreen.Player, TvAppScreen.Queue, TvAppScreen.Settings)) {
      renderCache.clear()
      playbackSession.clear()
    }
  }

  fun expireDeviceSession(message: String) {
    playbackSession.clear()
    renderCache.clear()
    deviceToken = ""
    playbackOffline = false
    albums = emptyList()
    playlistItems = emptyList()
    currentItemIndex = 0
    selectedAlbumIndex = 0
    selectedQueueIndex = 0
    autoLoginEnabled = false
    statusText = message
    screen = TvAppScreen.Login
    scope.launch {
      context.settingsDataStore.edit { preferences ->
        preferences.remove(deviceTokenKey)
        preferences[autoLoginKey] = false
      }
    }
  }

  fun reportCurrentPlayback(item: TvPlaylistItem, skipped: Boolean = false) {
    if (playbackPreferences.frequency == TvPlaybackFrequency.Fixed) {
      fixed.edit().putString(fixedKey(item.albumId), item.photoId).apply()
    }
    if (playbackOffline) return
    lastReportedDay = shanghaiPlaybackDate()
    val reportingToken = deviceToken
    scope.launch {
      val result = reportPlayRecord(serverUrl, reportingToken, item, skipped, httpClient)
      if (deviceToken != reportingToken) return@launch
      if (isDeviceAuthorizationFailure(result.statusCode)) {
        expireDeviceSession("设备登录已失效或已停用，请重新登录")
        return@launch
      }
      playbackStatusText = result.message
    }
  }

  fun connectAndLoad(autoLogin: Boolean = false) {
    val trimmedUrl = serverUrl.trim()
    val trimmedUsername = username.trim()
    val trimmedPassword = password.trim()
    if (trimmedUrl.isBlank() || trimmedUsername.isBlank() || trimmedPassword.isBlank()) {
      statusText = "后端地址、账号和密码不能为空"
      return
    }

    if (connection?.isActive == true) return
    connectingFrom = TvAppScreen.Login
    connection = scope.launch {
      screen = TvAppScreen.Connecting
      statusText = "正在连接往日重现后台..."
      context.settingsDataStore.edit { preferences ->
        preferences[serverUrlKey] = trimmedUrl
        preferences[usernameKey] = trimmedUsername
        preferences[rememberPasswordKey] = rememberPassword
        preferences[autoLoginKey] = autoLoginEnabled
        if (rememberPassword) {
          preferences[passwordKey] = trimmedPassword
        } else {
          preferences.remove(passwordKey)
        }
      }

      val deviceUniqueId = Settings.Secure.getString(
        context.contentResolver,
        Settings.Secure.ANDROID_ID,
      ).orEmpty().ifBlank { "android_tv_unknown" }
      val loginResult = loginDevice(
        trimmedUrl,
        trimmedUsername,
        trimmedPassword,
        deviceUniqueId,
        httpClient,
      )
      if (!loginResult.ok || loginResult.deviceToken.isBlank()) {
        statusText = loginResult.message
        screen = TvAppScreen.Login
        return@launch
      }

      context.settingsDataStore.edit { preferences ->
        preferences[deviceTokenKey] = loginResult.deviceToken
      }
      deviceToken = loginResult.deviceToken

      val albumsResult = fetchAlbums(trimmedUrl, loginResult.deviceToken, httpClient)
      if (deviceToken != loginResult.deviceToken) return@launch
      if (!albumsResult.ok) {
        if (isDeviceAuthorizationFailure(albumsResult.statusCode)) {
          expireDeviceSession("设备登录已失效或已停用，请重新登录")
          return@launch
        }
        statusText = albumsResult.message
        playlistItems = emptyList()
        albums = emptyList()
        screen = TvAppScreen.Login
        return@launch
      }

      var loadedAlbums = albumsResult.albums
      playbackOffline = false
      albums = loadedAlbums
      playlistItems = loadedAlbums.flatMap { it.items }
      selectedAlbumIndex = firstPlayableAlbumIndex(loadedAlbums).takeIf { it >= 0 } ?: 0
      selectedQueueIndex = 0
      currentItemIndex = 0
      statusText = "已连接，共 ${albumsResult.albums.size} 个相册"
      if (loadedAlbums.isEmpty()) {
        screen = TvAppScreen.EmptyAlbums
      } else {
        var selectedAlbum = loadedAlbums.getOrNull(selectedAlbumIndex)
        if (selectedAlbum != null && selectedAlbum.items.isEmpty()) {
          val detailResult = fetchAlbumDetail(trimmedUrl, loginResult.deviceToken, selectedAlbum.albumId, httpClient)
          if (deviceToken != loginResult.deviceToken) return@launch
          if (isDeviceAuthorizationFailure(detailResult.statusCode)) {
            expireDeviceSession("设备登录已失效或当前相册已取消授权")
            return@launch
          }
          if (!detailResult.ok || detailResult.album == null) {
            retryAlbumId = selectedAlbum.albumId
            connectingFrom = TvAppScreen.AlbumSelection
            screen = TvAppScreen.Disconnected
            return@launch
          } else {
            loadedAlbums = loadedAlbums.map { currentAlbum ->
              if (currentAlbum.albumId == detailResult.album.albumId) detailResult.album else currentAlbum
            }
            albums = loadedAlbums
            playlistItems = loadedAlbums.flatMap { it.items }
            selectedAlbumIndex = firstPlayableAlbumIndex(loadedAlbums).takeIf { it >= 0 } ?: selectedAlbumIndex
            selectedAlbum = loadedAlbums.getOrNull(selectedAlbumIndex)
          }
        }
        if (selectedAlbum == null || selectedAlbum.items.isEmpty()) {
          screen = TvAppScreen.EmptyPlaylist
        } else {
          startPlayback(selectedAlbum)
        }
      }
      if (!updateCheckedThisSession) {
        updateCheckedThisSession = true
        checkForAppUpdate(manual = false)
      }
    }
  }

  fun logoutToLogin() {
    playbackSession.clear()
    renderCache.clear()
    scope.launch {
      context.settingsDataStore.edit { preferences ->
        preferences.remove(deviceTokenKey)
        preferences.remove(passwordKey)
        preferences[autoLoginKey] = false
      }
      deviceToken = ""
      password = ""
      autoLoginEnabled = false
      albums = emptyList()
      playlistItems = emptyList()
      selectedAlbumIndex = 0
      selectedQueueIndex = 0
      currentItemIndex = 0
      showLogoutDialog = false
      statusText = "已退出登录，请重新输入密码"
      screen = TvAppScreen.Login
    }
  }

  LaunchedEffect(Unit) {
    val storedSettings = context.settingsDataStore.data.first()
    playbackPreferences = readPlaybackPreferences(storedSettings)
    serverUrl = preferredServerUrl(
      storedServerUrl = storedSettings[serverUrlKey],
      buildDefaultServerUrl = defaultServerUrl(),
    )
    username = storedSettings[usernameKey] ?: username
    rememberPassword = storedSettings[rememberPasswordKey] ?: true
    autoLoginEnabled = storedSettings[autoLoginKey] ?: false
    password = if (rememberPassword) storedSettings[passwordKey] ?: "" else ""
    deviceToken = storedSettings[deviceTokenKey] ?: ""
    if (shouldAttemptStoredCredentialAutoLogin(serverUrl, username, password, autoLoginEnabled)) {
      connectAndLoad(autoLogin = true)
    }
  }

  // A repeated daily slot can keep the same decoded frame across midnight.
  // Report it once for the new day without restarting the image or its clock.
  LaunchedEffect(screen, playbackDay, playbackOffline, foregroundVisible) {
    if (screen == TvAppScreen.Player && foregroundVisible && !playbackOffline &&
      playbackPreferences.frequency == TvPlaybackFrequency.Daily && lastReportedDay != playbackDay &&
      activeItem != null && playbackSession.ready &&
      playbackSession.currentIdentity == AlbumSceneIdentity(activeItem.albumId, activeItem.photoId, visitNonce)) {
      reportCurrentPlayback(activeItem)
    }
  }
  LaunchedEffect(screen, deviceToken, serverUrl, foregroundVisible) {
    val refreshPlayback = screen in setOf(TvAppScreen.Player, TvAppScreen.Queue, TvAppScreen.Settings)
    if ((!refreshPlayback && screen != TvAppScreen.AlbumSelection) || deviceToken.isBlank()) return@LaunchedEffect
    val refreshingToken = deviceToken
    while (true) {
      if (playbackDay == shanghaiPlaybackDate()) {
        // Wake at Shanghai midnight even on a TV configured for another time zone.
        val untilMidnight = 86_400_000L - (System.currentTimeMillis() + 28_800_000L).mod(86_400_000L)
        delay(minOf(30_000L, untilMidnight))
      }
      val today = shanghaiPlaybackDate()
      if (today != playbackDay) {
        playbackDay = today
        if (refreshPlayback && playbackPreferences.frequency == TvPlaybackFrequency.Daily) {
          val items = albums.getOrNull(selectedAlbumIndex)?.items.orEmpty()
          val next = playbackStartIndex(items, playbackPreferences, today, items.getOrNull(currentItemIndex)?.photoId,
            renderCache.failures(playbackPreferences.mode))
          if (currentItemIndex != next) {
            currentItemIndex = next
            if (screen != TvAppScreen.Queue) selectedQueueIndex = next
            visitNonce++
          }
        }
      }
      val albumsResult = fetchAlbums(serverUrl, deviceToken, httpClient)
      if (deviceToken != refreshingToken) return@LaunchedEffect
      if (!albumsResult.ok) {
        if (isDeviceAuthorizationFailure(albumsResult.statusCode)) {
          expireDeviceSession("设备登录已失效或已停用，请重新登录")
          return@LaunchedEffect
        }
        statusText = albumsResult.message
        playbackOffline = true
        playbackStatusText = "暂时离线，使用本机缓存并自动重连"
        continue
      }

      // Selection can move while the list request is in flight.
      val selectedAlbumId = albums.getOrNull(selectedAlbumIndex)?.albumId
      var refreshedAlbums = albumsResult.albums
      if (refreshPlayback && selectedAlbumId != null) {
        if (refreshedAlbums.none { it.albumId == selectedAlbumId }) {
          playbackSession.clear()
          renderCache.clear()
          albums = refreshedAlbums
          playlistItems = emptyList()
          currentItemIndex = 0
          selectedAlbumIndex = 0
          screen = if (refreshedAlbums.isEmpty()) TvAppScreen.EmptyAlbums else TvAppScreen.AlbumSelection
          statusText = "当前相册已取消授权或不可播放"
          return@LaunchedEffect
        }
        val detail = fetchAlbumDetail(serverUrl, deviceToken, selectedAlbumId, httpClient)
        if (deviceToken != refreshingToken) return@LaunchedEffect
        if (!detail.ok || detail.album == null) {
          if (isDeviceAuthorizationFailure(detail.statusCode)) {
            expireDeviceSession("设备登录已失效或当前相册已取消授权")
            return@LaunchedEffect
          }
          if (detail.statusCode == 404) {
            playbackSession.clear()
            renderCache.clear()
            playlistItems = emptyList()
            albums = refreshedAlbums
            selectedAlbumIndex = refreshedAlbums.indexOfFirst { it.albumId == selectedAlbumId }.coerceAtLeast(0)
            currentItemIndex = 0
            screen = TvAppScreen.AlbumSelection
            return@LaunchedEffect
          }
          playbackOffline = true
          playbackStatusText = "暂时离线，使用本机缓存并自动重连"
          continue
        }
        val currentPhoto = albums.getOrNull(selectedAlbumIndex)?.items?.getOrNull(currentItemIndex)
        val currentPhotoId = currentPhoto?.photoId
        val queuedPhotoId = albums.getOrNull(selectedAlbumIndex)?.items?.getOrNull(selectedQueueIndex)?.photoId
        val authorizedPhotoIds = detail.album.items.map { it.photoId }.toSet()
        playbackSession.retainAuthorized(selectedAlbumId, authorizedPhotoIds)
        val mode = playbackPreferences.mode
        if (playbackOffline) renderCache.resetFailures()
        val nextIndex = playbackStartIndex(detail.album.items, playbackPreferences, today, currentPhotoId, renderCache.failures(mode))
        val updatedPhoto = detail.album.items.getOrNull(nextIndex)
        if (currentPhoto != null && (updatedPhoto == null || currentPhoto.photoId != updatedPhoto.photoId ||
            (playbackOffline && !playbackSession.ready) || currentPhoto.posterCopy != updatedPhoto.posterCopy ||
            ((mode == AlbumPlaybackMode.Auto || mode == AlbumPlaybackMode.StaticPoster) &&
              (currentPhoto.posterChanged(updatedPhoto) || currentPhoto.hasPoster != updatedPhoto.hasPoster)))) {
          val wasPaused = renderCache.paused
          playbackSession.clear()
          renderCache.clear(keepFailures = true)
          renderCache.paused = wasPaused
          visitNonce++
        }
        refreshedAlbums = refreshedAlbums.map { if (it.albumId == selectedAlbumId) detail.album else it }
        currentItemIndex = nextIndex
        selectedQueueIndex = if (screen == TvAppScreen.Queue) refreshedPhotoIndex(detail.album.items, queuedPhotoId) else currentItemIndex
        if (detail.album.items.isEmpty()) screen = TvAppScreen.EmptyPlaylist
        playbackStatusText = "播放列表已更新"
      }
      playbackOffline = false
      albums = refreshedAlbums
      playlistItems = refreshedAlbums.flatMap { it.items }
      selectedAlbumIndex = refreshedAlbums.indexOfFirst { it.albumId == selectedAlbumId }
        .takeIf { it >= 0 }
        ?: selectedAlbumIndex.coerceAtMost((refreshedAlbums.size - 1).coerceAtLeast(0))
      if (!refreshPlayback && refreshedAlbums.isEmpty()) screen = TvAppScreen.EmptyAlbums
      statusText = "已刷新，共 ${refreshedAlbums.size} 个相册"
    }
  }

  fun loadSavedTokenPlaylist() {
    if (deviceToken.isBlank()) {
      statusText = "请先登录"
      screen = TvAppScreen.Login
      return
    }

    if (connection?.isActive == true) return
    val loadingToken = deviceToken
    val selectedId = activeAlbum?.albumId
    connectingFrom = if (albums.isEmpty()) TvAppScreen.EmptyAlbums else TvAppScreen.AlbumSelection
    retryAlbumId = null
    playbackSession.clear()
    renderCache.clear()
    connection = scope.launch {
      screen = TvAppScreen.Connecting
      val albumsResult = fetchAlbums(serverUrl, loadingToken, httpClient)
      if (deviceToken != loadingToken) return@launch
      if (!albumsResult.ok) {
        if (isDeviceAuthorizationFailure(albumsResult.statusCode)) {
          expireDeviceSession("设备登录已失效或已停用，请重新登录")
          return@launch
        }
        statusText = albumsResult.message
        screen = TvAppScreen.Disconnected
        return@launch
      }

      albums = albumsResult.albums
      playbackOffline = false
      playlistItems = albumsResult.albums.flatMap { it.items }
      selectedAlbumIndex = albums.indexOfFirst { it.albumId == selectedId }.coerceAtLeast(0)
      selectedQueueIndex = 0
      currentItemIndex = 0
      statusText = "已刷新，共 ${albumsResult.albums.size} 个相册"
      screen = if (albumsResult.albums.isEmpty()) TvAppScreen.EmptyAlbums else TvAppScreen.AlbumSelection
      if (!updateCheckedThisSession) {
        updateCheckedThisSession = true
        checkForAppUpdate(manual = false)
      }
    }
  }

  fun openAlbumDetail(index: Int) {
    if (connection?.isActive == true) return
    val album = albums.getOrNull(index) ?: return
    playbackSession.clear()
    renderCache.clear()
    selectedAlbumIndex = index
    selectedQueueIndex = 0
    currentItemIndex = 0

    if (album.items.isNotEmpty()) {
      startPlayback(album)
      return
    }

    val loadingToken = deviceToken
    retryAlbumId = album.albumId
    connectingFrom = TvAppScreen.AlbumSelection
    connection = scope.launch {
      screen = TvAppScreen.Connecting
      val detailResult = fetchAlbumDetail(serverUrl, loadingToken, album.albumId, httpClient)
      if (deviceToken != loadingToken) return@launch
      if (!detailResult.ok || detailResult.album == null) {
        if (isDeviceAuthorizationFailure(detailResult.statusCode)) {
          expireDeviceSession("设备登录已失效或当前相册已取消授权")
          return@launch
        }
        statusText = detailResult.message
        screen = TvAppScreen.Disconnected
        return@launch
      }

      albums = albums.map { currentAlbum ->
        if (currentAlbum.albumId == detailResult.album.albumId) detailResult.album else currentAlbum
      }
      playlistItems = albums.flatMap { it.items }
      playbackOffline = false
      statusText = "已载入 ${detailResult.album.title}"
      if (detailResult.album.items.isEmpty()) {
        screen = TvAppScreen.EmptyPlaylist
      } else {
        startPlayback(detailResult.album)
      }
    }
  }

  fun movePlayback(manual: Boolean, previous: Boolean = false) {
    currentItemIndex = playbackStepIndex(activePlaylist, currentItemIndex, playbackPreferences,
      renderCache.failures(playbackPreferences.mode), manual, previous) ?: return
    visitNonce++
    selectedQueueIndex = currentItemIndex
  }

  fun openQueueAtCurrent() {
    selectedQueueIndex = currentItemIndex
    screen = TvAppScreen.Queue
  }

  fun leaveConnection() {
    connection?.cancel()
    connection = null
    screen = connectingFrom
    if (screen == TvAppScreen.Login) statusText = "已取消连接"
  }

  BackHandler(enabled = screen != TvAppScreen.Login) {
    screen = when (screen) {
      TvAppScreen.AlbumSelection -> {
        (context as? Activity)?.finish()
        TvAppScreen.AlbumSelection
      }
      TvAppScreen.Connecting -> { leaveConnection(); screen }
      TvAppScreen.Disconnected -> connectingFrom
      TvAppScreen.EmptyAlbums -> TvAppScreen.Login
      TvAppScreen.EmptyPlaylist -> TvAppScreen.AlbumSelection
      TvAppScreen.Help -> helpOrigin
      TvAppScreen.Player -> TvAppScreen.AlbumSelection
      TvAppScreen.Queue -> TvAppScreen.Player
      TvAppScreen.Settings -> TvAppScreen.Player
      TvAppScreen.SystemInfo -> if (albums.isEmpty()) TvAppScreen.Login else TvAppScreen.AlbumSelection
      TvAppScreen.Login -> TvAppScreen.Login
    }
  }

  val queueIndices = if (screen == TvAppScreen.Player || screen == TvAppScreen.Queue) {
    val mode = playbackPreferences.mode
    playbackQueueIndices(activePlaylist, mode, renderCache.failures(mode))
  } else emptyList()

  when (screen) {
    TvAppScreen.Login -> TvBackendLoginScreen(
      onConnect = { connectAndLoad() },
      autoLoginEnabled = autoLoginEnabled,
      onPasswordChange = { password = it },
      onAutoLoginChange = {
        autoLoginEnabled = it
        if (it) rememberPassword = true
      },
      onRememberPasswordChange = {
        rememberPassword = it
        if (!it) autoLoginEnabled = false
      },
      onServerUrlChange = { serverUrl = it },
      onUsernameChange = { username = it },
      password = password,
      rememberPassword = rememberPassword,
      serverUrl = serverUrl,
      statusText = statusText,
      username = username,
    )

    TvAppScreen.Connecting -> TvConnectingScreen(serverUrl = serverUrl, onBack = ::leaveConnection)

    TvAppScreen.AlbumSelection -> TvAlbumSelectionScreen(
      albums = albums,
      imageLoader = imageLoader,
      onRefresh = ::loadSavedTokenPlaylist,
      offline = playbackOffline,
      onHelp = { helpOrigin = screen; screen = TvAppScreen.Help },
      onLogout = { showLogoutDialog = true },
      onOpenSystem = { screen = TvAppScreen.SystemInfo },
      onSelectAlbum = ::openAlbumDetail,
      selectedIndex = selectedAlbumIndex,
      setSelectedIndex = { selectedAlbumIndex = it },
    )

    TvAppScreen.Player -> activeItem?.let { item ->
      TvPhotoPlayerScreen(
        autoplayEnabled = playbackPreferences.frequency.timed && activePlaylist.any {
          it.photoId != item.photoId && it.playable(playbackPreferences.mode, renderCache.failures(playbackPreferences.mode))
        },
        offline = playbackOffline,
        displayIndex = queueIndices.indexOf(currentItemIndex),
        imageLoader = imageLoader,
        item = item,
        displayCount = queueIndices.size,
        items = activePlaylist,
        onAutoNext = { movePlayback(manual = false) },
        onBack = { screen = TvAppScreen.AlbumSelection },
        onNext = { movePlayback(manual = true) },
        onOpenQueue = ::openQueueAtCurrent,
        onOpenSettings = {
          settingsIndex = 0
          screen = TvAppScreen.Settings
        },
        onSelectPlaybackMode = { mode -> savePlaybackPreferences(playbackPreferences.copy(mode = mode)) },
        onPrevious = { movePlayback(manual = true, previous = true) },
        onPhotoReady = { readyItem -> reportCurrentPlayback(readyItem) },
        playbackSession = playbackSession,
        renderCache = renderCache,
        playbackSessionSeed = playbackSessionSeed,
        visitNonce = visitNonce,
        playbackPreferences = playbackPreferences,
        savingPlaybackPreferences = savingPlaybackPreferences,
        playbackPreferencesMessage = playbackPreferencesMessage,
        foregroundVisible = foregroundVisible,
        playbackStatusText = playbackStatusText,
      )
    } ?: TvRecoveryScreen(
      title = emptyStateCopy(TvEmptyStateKind.Playlist).title,
      detail = emptyStateCopy(TvEmptyStateKind.Playlist).description,
      backLabel = "返回相册",
      onBack = { screen = TvAppScreen.AlbumSelection },
      onRetry = ::loadSavedTokenPlaylist,
    )

    TvAppScreen.Settings -> TvPlaybackSettingsScreen(
      album = activeAlbum,
      imageLoader = imageLoader,
      onBack = { screen = TvAppScreen.Player },
      onCheckUpdate = { checkForAppUpdate(manual = true) },
      onOpenScan = ::loadSavedTokenPlaylist,
      preferences = playbackPreferences,
      onSave = ::savePlaybackPreferences,
      saving = savingPlaybackPreferences,
      saveMessage = playbackPreferencesMessage,
      selectedIndex = settingsIndex,
      setSelectedIndex = { settingsIndex = it },
    )

    TvAppScreen.Queue -> {
      TvQueueScreen(
        imageLoader = imageLoader,
        items = queueIndices.map(activePlaylist::get),
        playingIndex = queueIndices.indexOf(currentItemIndex),
        staticPosters = playbackPreferences.mode == AlbumPlaybackMode.StaticPoster,
        offline = playbackOffline,
        previewsAuthorized = deviceToken.isNotBlank() && activeAlbum != null,
        onBack = { screen = TvAppScreen.Player },
        onConfirm = { index ->
          queueIndices.getOrNull(index)?.let { playlistIndex ->
            currentItemIndex = playlistIndex
            selectedQueueIndex = playlistIndex
            visitNonce++
            screen = TvAppScreen.Player
          }
        },
        selectedIndex = queueIndices.indexOf(selectedQueueIndex),
        setSelectedIndex = { index ->
          queueIndices.getOrNull(index)?.let { selectedQueueIndex = it }
        },
      )
    }

    TvAppScreen.SystemInfo -> TvSystemInfoScreen(
      onCheckUpdate = { checkForAppUpdate(manual = true) },
      onBack = { screen = if (albums.isEmpty()) TvAppScreen.Login else TvAppScreen.AlbumSelection },
      onHelp = { helpOrigin = screen; screen = TvAppScreen.Help },
      serverUrl = serverUrl,
    )

    TvAppScreen.Disconnected -> TvRecoveryScreen(
      title = if (retryAlbumId == null) "未能刷新相册" else "未能打开相册",
      detail = "请检查电视与后台的网络连接，恢复后再试。",
      backLabel = if (albums.isEmpty()) "返回" else "返回相册",
      onBack = { screen = connectingFrom },
      onRetry = {
        val retryIndex = albums.indexOfFirst { it.albumId == retryAlbumId }
        if (retryIndex >= 0) openAlbumDetail(retryIndex) else loadSavedTokenPlaylist()
      },
    )

    TvAppScreen.Help -> TvHelpScreen(
      onBack = { screen = helpOrigin },
    )

    TvAppScreen.EmptyAlbums -> TvRecoveryScreen(
      title = emptyStateCopy(TvEmptyStateKind.Albums).title,
      detail = emptyStateCopy(TvEmptyStateKind.Albums).description,
      backLabel = "返回登录",
      onBack = { screen = TvAppScreen.Login },
      onRetry = ::loadSavedTokenPlaylist,
    )

    TvAppScreen.EmptyPlaylist -> TvRecoveryScreen(
      title = emptyStateCopy(TvEmptyStateKind.Playlist).title,
      detail = emptyStateCopy(TvEmptyStateKind.Playlist).description,
      backLabel = "返回相册",
      onBack = { screen = TvAppScreen.AlbumSelection },
      onRetry = { openAlbumDetail(selectedAlbumIndex) },
    )
  }

  if (showLogoutDialog) {
    TvLogoutDialog(
      onCancel = { showLogoutDialog = false },
      onConfirm = ::logoutToLogin,
    )
  }

  if (updateUiState != TvUpdateUiState.Idle) {
    TvUpdateDialog(
      onCancel = {
        val current = updateUiState
        if ((current as? TvUpdateUiState.Available)?.info?.forceUpdate == true) {
          (context as? Activity)?.finish()
        } else {
          updateUiState = TvUpdateUiState.Idle
        }
      },
      onDismissError = { updateUiState = TvUpdateUiState.Idle },
      onDownload = ::startAppUpdateDownload,
      onInstall = ::installDownloadedUpdate,
      state = updateUiState,
    )
  }
}

@Composable
private fun TvUpdateDialog(
  onCancel: () -> Unit,
  onDismissError: () -> Unit,
  onDownload: (TvAppUpdateInfo) -> Unit,
  onInstall: (File) -> Unit,
  state: TvUpdateUiState,
) {
  when (state) {
    TvUpdateUiState.Idle -> Unit
    is TvUpdateUiState.Checking -> TvActionDialog(title = "正在检查更新") {
      BasicText("正在连接更新服务…", style = TextStyle(color = mutedText, fontSize = 16.sp))
    }
    is TvUpdateUiState.Available -> TvActionDialog(
      title = if (state.info.forceUpdate) "需要更新才能继续使用" else "发现新版本",
      onBack = onCancel,
      firstAction = TvDialogAction("立即更新") { onDownload(state.info) },
      secondAction = if (state.info.forceUpdate) {
        TvDialogAction("退出应用", danger = true, onClick = onCancel)
      } else {
        TvDialogAction("稍后再说", onClick = onCancel)
      },
    ) {
      UpdateHeader(state.info)
      if (state.info.forceUpdate) {
        BasicText("按返回键将退出应用", style = TextStyle(color = accent, fontSize = 15.sp))
      }
      if (state.info.releaseNotes.isNotBlank()) {
        BasicText(state.info.releaseNotes, style = TextStyle(color = warmText, fontSize = 16.sp, lineHeight = 24.sp))
      }
    }
    is TvUpdateUiState.Downloading -> TvActionDialog(title = "正在下载更新") {
      UpdateHeader(state.info)
      ProgressBar(state.progress)
      BasicText(
        "${state.progress.coerceIn(0, 100)}%  ·  下载完成后可选择安装",
        style = TextStyle(color = accent, fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
      )
    }
    is TvUpdateUiState.ReadyToInstall -> TvActionDialog(
      title = "更新包已下载",
      onBack = onCancel,
      firstAction = TvDialogAction("立即安装") { onInstall(state.file) },
      secondAction = TvDialogAction("稍后安装", onClick = onCancel),
    ) {
      UpdateHeader(state.info)
      BasicText("选择立即安装后，请按系统提示完成安装。", style = TextStyle(color = mutedText, fontSize = 16.sp))
    }
    is TvUpdateUiState.Error -> TvActionDialog(
      title = "更新提示",
      onBack = onDismissError,
      firstAction = TvDialogAction("知道了", onClick = onDismissError),
    ) {
      BasicText(state.message.ifBlank { "更新失败，请稍后重试" }, style = TextStyle(color = warmText, fontSize = 16.sp))
    }
  }
}

@Composable
private fun UpdateHeader(info: TvAppUpdateInfo) {
  val version = info.versionName.ifBlank { info.versionCode.toString() }
  val published = if (info.publishedAt.isBlank()) "" else "  ·  ${info.publishedAt.take(10)} 发布"
  BasicText(
    "当前 v${BuildConfig.VERSION_NAME}  →  新版 v$version$published",
    style = TextStyle(color = mutedText, fontSize = 15.sp, lineHeight = 22.sp),
  )
}

@Composable
private fun TvLogoutDialog(onCancel: () -> Unit, onConfirm: () -> Unit) {
  TvActionDialog(
    title = "退出登录？",
    onBack = onCancel,
    firstAction = TvDialogAction("取消", onClick = onCancel),
    secondAction = TvDialogAction("退出登录", danger = true, onClick = onConfirm),
  ) {
    BasicText(
      "这台电视将清除已保存的密码并关闭自动登录，下次需要重新输入密码。",
      style = TextStyle(color = warmText, fontSize = 16.sp, lineHeight = 24.sp),
    )
  }
}

private data class TvDialogAction(
  val text: String,
  val danger: Boolean = false,
  val onClick: () -> Unit,
)

@Composable
private fun TvActionDialog(
  title: String,
  onBack: (() -> Unit)? = null,
  firstAction: TvDialogAction? = null,
  secondAction: TvDialogAction? = null,
  content: @Composable ColumnScope.() -> Unit,
) {
  androidx.compose.ui.window.Dialog(
    onDismissRequest = { onBack?.invoke() },
    properties = androidx.compose.ui.window.DialogProperties(
      usePlatformDefaultWidth = false,
      dismissOnClickOutside = false,
      dismissOnBackPress = onBack != null,
    ),
  ) {
    val initialFocus = remember { FocusRequester() }
    val scroll = androidx.compose.foundation.rememberScrollState()
    val scope = rememberCoroutineScope()
    val step = with(androidx.compose.ui.platform.LocalDensity.current) { 72.dp.roundToPx() }
    LaunchedEffect(firstAction?.text) {
      if (firstAction != null) initialFocus.requestFocus()
    }
    Box(
      modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 16.dp),
      contentAlignment = Alignment.Center,
    ) {
      Column(
        modifier = Modifier
          .width(470.dp)
          .background(Color(0xF50B1014), RoundedCornerShape(18.dp))
          .border(1.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(18.dp))
          .padding(24.dp)
          .onPreviewKeyEvent { event ->
            val direction = when (event.key) {
              Key.DirectionUp -> -1
              Key.DirectionDown -> 1
              else -> return@onPreviewKeyEvent false
            }
            if (shouldHandleTvFocusMove(event.type)) {
              scope.launch { scroll.scrollTo(scroll.value + direction * step) }
            }
            true
          },
        verticalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        BasicText(title, style = TextStyle(color = warmText, fontSize = 24.sp, fontWeight = FontWeight.SemiBold))
        Column(
          modifier = Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(scroll),
          verticalArrangement = Arrangement.spacedBy(12.dp),
          content = content,
        )
        if (firstAction != null) {
          if (scroll.canScrollForward || scroll.canScrollBackward) {
            BasicText("按上下键阅读全部内容", style = TextStyle(color = mutedText, fontSize = 14.sp))
          }
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            DialogActionButton(firstAction, Modifier.weight(1f).focusRequester(initialFocus))
            if (secondAction != null) DialogActionButton(secondAction, Modifier.weight(1f))
          }
        }
      }
    }
  }
}

@Composable
private fun DialogActionButton(action: TvDialogAction, modifier: Modifier) {
  var focused by remember { mutableStateOf(false) }
  val tint = if (action.danger) Color(0xFFFF8E87) else accent
  Box(
    modifier = modifier
      .height(46.dp)
      .onFocusChanged { focused = it.isFocused }
      .background(if (focused) tint else tint.copy(alpha = 0.10f), RoundedCornerShape(10.dp))
      .border(if (focused) 2.dp else 1.dp, if (focused) Color.White else tint.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
      .clickable(onClick = action.onClick),
    contentAlignment = Alignment.Center,
  ) {
    BasicText(
      text = action.text,
      style = TextStyle(
        color = if (focused) Color(0xFF160F08) else if (action.danger) tint else warmText,
        fontSize = 17.sp,
        fontWeight = FontWeight.SemiBold,
      ),
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@Composable
private fun TvBackendLoginScreen(
  autoLoginEnabled: Boolean,
  onConnect: () -> Unit,
  onAutoLoginChange: (Boolean) -> Unit,
  onPasswordChange: (String) -> Unit,
  onRememberPasswordChange: (Boolean) -> Unit,
  onServerUrlChange: (String) -> Unit,
  onUsernameChange: (String) -> Unit,
  password: String,
  rememberPassword: Boolean,
  serverUrl: String,
  statusText: String,
  username: String,
) {
  val protocolFocus = remember { FocusRequester() }
  val serverFocus = remember { FocusRequester() }
  val usernameFocus = remember { FocusRequester() }
  val passwordFocus = remember { FocusRequester() }
  val visibilityFocus = remember { FocusRequester() }
  val connectFocus = remember { FocusRequester() }
  val rememberFocus = remember { FocusRequester() }
  val autoLoginFocus = remember { FocusRequester() }
  val address = serverUrl.trim()
  val useHttps = address.startsWith("https://", ignoreCase = true)
  val hostPort = if (useHttps || address.startsWith("http://", ignoreCase = true)) address.substringAfter("://") else address
  var passwordVisible by remember { mutableStateOf(false) }
  var validationError by remember(serverUrl, username, password) { mutableStateOf("") }
  var edited by remember(statusText) { mutableStateOf(false) }
  val loginError = when {
    edited || statusText.isBlank() || statusText == "系统已就绪，等待登录" -> ""
    statusText.startsWith("已退出登录") || statusText == "已取消连接" -> ""
    statusText.startsWith("已连接") || statusText.startsWith("已刷新") || statusText.startsWith("已载入") -> ""
    statusText == "Login failed: 401" -> "账号或密码错误，请重新输入"
    statusText == "Login failed: 403" -> "设备未获授权，请联系管理员"
    statusText.startsWith("Login failed:") -> "登录失败，请稍后重试（${statusText.substringAfterLast(' ')}）"
    statusText.startsWith("Login error:") -> "无法连接后台，请检查地址、协议和网络"
    statusText == "Backend did not return device token" -> "登录失败，请检查后台服务"
    statusText.startsWith("Album list fetch") -> "无法获取相册，请检查网络后重试"
    else -> statusText
  }
  val error = validationError.ifBlank { loginError }
  fun submit() {
    passwordVisible = false
    when {
      hostPort.trim('/', ' ').isBlank() -> {
        validationError = "请输入后台地址"
        serverFocus.requestFocus()
      }
      username.isBlank() -> {
        validationError = "请输入账号"
        usernameFocus.requestFocus()
      }
      password.isBlank() -> {
        validationError = "请输入密码"
        passwordFocus.requestFocus()
      }
      else -> onConnect()
    }
  }

  LaunchedEffect(Unit) {
    when {
      statusText.startsWith("已退出登录") || statusText == "Login failed: 401" -> passwordFocus
      else -> serverFocus
    }.requestFocusWhenReady()
  }

  TvShell {
    LoginMemoryBackdrop()
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
      val compact = maxHeight < 490.dp
      val showBrand = maxWidth >= 680.dp
      val spacious = maxWidth >= 900.dp
      val logoSize = (maxHeight * 0.23f).coerceAtMost(142.dp)
      val brandSpacing = maxWidth * 0.04f
      val cardWidth = if (showBrand) (maxWidth * 0.46f).coerceIn(368.dp, 500.dp) else 420.dp
      val gap = if (compact) 7.dp else 12.dp
      val fieldHeight = if (compact) 38.dp else 44.dp
      val labelStyle = TextStyle(color = Color(0xFFE9E8F7), fontSize = 15.sp, fontWeight = FontWeight.Medium)
      Row(
        modifier = Modifier
          .fillMaxSize()
          .padding(horizontal = maxWidth * 0.055f, vertical = maxHeight * 0.04f),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        if (showBrand) {
          Column(
            modifier = Modifier.weight(1f),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            AppLogoMark(size = logoSize)
            BasicText(
              text = "往日重现",
              style = TextStyle(
                color = Color.White,
                fontSize = if (spacious) 42.sp else 32.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = if (spacious) 7.sp else 4.sp,
                shadow = Shadow(Color.Black.copy(alpha = 0.45f), Offset(0f, 4f), 16f),
              ),
            )
            BasicText(
              text = "那些瞬间，值得反复回味",
              style = TextStyle(color = Color.White.copy(alpha = 0.9f), fontSize = if (spacious) 18.sp else 15.sp, letterSpacing = 2.sp),
            )
          }
          Spacer(modifier = Modifier.width(brandSpacing))
        }
        Column(
          modifier = Modifier
            .width(cardWidth)
            .background(
              Brush.verticalGradient(
                listOf(Color(0xCA473A33), Color(0xD1272021), Color(0xE01B171A)),
              ),
              RoundedCornerShape(24.dp),
            )
            .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(24.dp))
            .padding(horizontal = if (spacious) 30.dp else 18.dp, vertical = if (compact) 12.dp else 20.dp)
            .verticalScroll(androidx.compose.foundation.rememberScrollState()),
        ) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (!showBrand) AppLogoMark(size = 30.dp)
            BasicText(
              text = if (showBrand) "欢迎回家" else "往日重现",
              style = TextStyle(color = Color.White, fontSize = if (compact) 22.sp else 27.sp, fontWeight = FontWeight.Bold),
            )
          }
          Spacer(modifier = Modifier.height(5.dp))
          val hint = when {
            error.isNotBlank() -> error
            !edited && (statusText.startsWith("已退出登录") || statusText == "已取消连接") -> statusText
            else -> "选择地址前缀，按确认切换 HTTP 或 HTTPS"
          }
          BasicText(
            text = hint,
            style = TextStyle(color = if (error.isNotBlank()) Color(0xFFFFB9A6) else Color(0xDDE9E8F7), fontSize = 14.sp, lineHeight = 19.sp),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
          Spacer(modifier = Modifier.height(gap))
          if (!compact) {
            BasicText("后台地址", style = labelStyle)
            Spacer(modifier = Modifier.height(5.dp))
          }
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LoginAction(
              modifier = Modifier.width(92.dp).height(fieldHeight)
                .focusRequester(protocolFocus)
                .focusProperties {
                  right = serverFocus
                  down = serverFocus
                },
              text = if (useHttps) "https://" else "http://",
              onClick = {
                edited = true
                onServerUrlChange("${if (useHttps) "http" else "https"}://$hostPort")
              },
            )
            GlassLoginField(
              modifier = Modifier.weight(1f).height(fieldHeight),
              focusRequester = serverFocus,
              up = protocolFocus,
              down = usernameFocus,
              left = protocolFocus,
              keyboardType = androidx.compose.ui.text.input.KeyboardType.Uri,
              placeholder = "主机名或 IP 地址",
              onValueChange = {
                edited = true
                val input = it.trim()
                val hasProtocol = input.startsWith("https://", true) || input.startsWith("http://", true)
                onServerUrlChange(if (hasProtocol) input else "${if (useHttps) "https" else "http"}://$input")
              },
              value = hostPort,
            )
          }
          Spacer(modifier = Modifier.height(gap))
          if (!compact) {
            BasicText("账号", style = labelStyle)
            Spacer(modifier = Modifier.height(5.dp))
          }
          GlassLoginField(
            modifier = Modifier.fillMaxWidth().height(fieldHeight),
            focusRequester = usernameFocus,
            up = serverFocus,
            down = passwordFocus,
            label = if (compact) "账号" else null,
            placeholder = "请输入账号",
            onValueChange = {
              edited = true
              onUsernameChange(it)
            },
            value = username,
          )
          Spacer(modifier = Modifier.height(gap))
          if (!compact) {
            BasicText("密码", style = labelStyle)
            Spacer(modifier = Modifier.height(5.dp))
          }
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassLoginField(
              modifier = Modifier.weight(1f).height(fieldHeight),
              focusRequester = passwordFocus,
              up = usernameFocus,
              down = connectFocus,
              right = visibilityFocus,
              label = if (compact) "密码" else null,
              placeholder = "请输入密码",
              keyboardType = androidx.compose.ui.text.input.KeyboardType.Password,
              onValueChange = {
                edited = true
                onPasswordChange(it)
              },
              masked = !passwordVisible,
              value = password,
            )
            LoginAction(
              modifier = Modifier.width(66.dp).height(fieldHeight)
                .focusRequester(visibilityFocus)
                .focusProperties {
                  left = passwordFocus
                  up = usernameFocus
                  down = connectFocus
                },
              text = if (passwordVisible) "隐藏" else "查看",
              onClick = { passwordVisible = !passwordVisible },
            )
          }
          Spacer(modifier = Modifier.height(gap))
          LoginAction(
            modifier = Modifier.fillMaxWidth().height(fieldHeight + 4.dp)
              .focusRequester(connectFocus)
              .focusProperties {
                up = passwordFocus
                down = rememberFocus
              },
            primary = true,
            onClick = ::submit,
            text = "立即登录",
          )
          Spacer(modifier = Modifier.height(gap))
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            LoginAction(
              modifier = Modifier.weight(1f).height(38.dp)
                .focusRequester(rememberFocus)
                .focusProperties {
                  up = connectFocus
                  right = autoLoginFocus
                },
              onClick = { onRememberPasswordChange(!rememberPassword) },
              checked = rememberPassword,
              text = "记住密码",
            )
            LoginAction(
              modifier = Modifier.weight(1f).height(38.dp)
                .focusRequester(autoLoginFocus)
                .focusProperties {
                  up = connectFocus
                  left = rememberFocus
                },
              onClick = { onAutoLoginChange(!autoLoginEnabled) },
              checked = autoLoginEnabled,
              text = "自动登录",
            )
          }
        }
      }
    }
  }
}

@Composable
private fun TvPhotoPlayerScreen(
  autoplayEnabled: Boolean,
  offline: Boolean,
  displayIndex: Int,
  imageLoader: ImageLoader,
  item: TvPlaylistItem,
  displayCount: Int,
  items: List<TvPlaylistItem>,
  onAutoNext: () -> Unit,
  onBack: () -> Unit,
  onNext: () -> Unit,
  onOpenQueue: () -> Unit,
  onOpenSettings: () -> Unit,
  onSelectPlaybackMode: (AlbumPlaybackMode) -> Unit,
  onPrevious: () -> Unit,
  onPhotoReady: (TvPlaylistItem) -> Unit,
  playbackSession: AlbumPlaybackSession,
  renderCache: AlbumRenderCache,
  playbackSessionSeed: Int,
  visitNonce: Long,
  playbackPreferences: TvPlaybackPreferences,
  savingPlaybackPreferences: Boolean,
  playbackPreferencesMessage: String,
  foregroundVisible: Boolean,
  playbackStatusText: String,
) {
  return MemoryExhibitionPlayer(
    autoplayEnabled = autoplayEnabled,
    offline = offline,
    frequency = playbackPreferences.frequency,
    displayIndex = displayIndex,
    imageLoader = imageLoader,
    item = item,
    displayCount = displayCount,
    items = items,
    playbackSession = playbackSession,
    renderCache = renderCache,
    playbackSessionSeed = playbackSessionSeed,
    visitNonce = visitNonce,
    playbackMode = playbackPreferences.mode,
    savingPlaybackPreferences = savingPlaybackPreferences,
    playbackPreferencesMessage = playbackPreferencesMessage,
    themeId = playbackPreferences.themeId,
    reducedMotion = playbackPreferences.reducedMotion,
    intervalMillis = playbackPreferences.intervalMillis,
    foregroundVisible = foregroundVisible,
    onAutoNext = onAutoNext,
    onBack = onBack,
    onNext = onNext,
    onOpenQueue = onOpenQueue,
    onPrevious = onPrevious,
    onPhotoReady = onPhotoReady,
    playbackStatusText = playbackStatusText,
    touchEnabled = isTouchActivationEnabled(TvTouchTarget.Player),
    onOpenSettings = onOpenSettings,
    onSelectPlaybackMode = onSelectPlaybackMode,
  )

}

@Composable
internal fun TvShell(
  backgroundImage: String? = null,
  imageLoader: ImageLoader? = null,
  playbackOffline: Boolean? = null,
  content: @Composable BoxScope.() -> Unit,
) {
  Box(modifier = Modifier.fillMaxSize().background(deepBg)) {
    if (!backgroundImage.isNullOrBlank() && imageLoader != null) {
      val context = LocalContext.current
      val request = remember(context, backgroundImage, playbackOffline) {
        if (playbackOffline == null) ImageRequest.Builder(context).data(backgroundImage).build()
        else playbackThumbnailRequest(context, backgroundImage, playbackOffline)
      }
      AsyncImage(
        model = request,
        imageLoader = imageLoader,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize().graphicsLayer { scaleX = 1.08f; scaleY = 1.08f }.blur(22.dp),
      )
      Box(modifier = Modifier.fillMaxSize().background(Color(0xA605090D)))
    } else {
      Box(
        modifier = Modifier
          .fillMaxSize()
          .background(
            Brush.radialGradient(
              listOf(Color(0xFF1A1F20), deepBg, Color(0xFF020407)),
            ),
          ),
      )
    }
    Box(modifier = Modifier.fillMaxSize(), content = content)
  }
}

@Composable
private fun LoginMemoryBackdrop() {
  Image(
    painter = painterResource(id = R.drawable.login_memory_bg),
    contentDescription = null,
    contentScale = ContentScale.Crop,
    modifier = Modifier.fillMaxSize(),
  )
  Box(
    modifier = Modifier
      .fillMaxSize()
      .background(
        Brush.radialGradient(
          colors = listOf(Color.Transparent, Color(0xAA050403)),
          center = Offset(760f, 520f),
          radius = 1_180f,
        ),
      ),
  )
  Box(
    modifier = Modifier
      .fillMaxSize()
      .background(
        Brush.horizontalGradient(
          listOf(Color(0x53000000), Color.Transparent, Color(0x60000000)),
        ),
      ),
  )
  Box(
    modifier = Modifier
      .fillMaxSize()
      .background(
        Brush.verticalGradient(
          listOf(Color(0x10000000), Color.Transparent, Color(0x6E000000)),
        ),
      ),
  )
}

private fun Int.nextPlaybackSessionSeed(): Int = if (this == Int.MAX_VALUE) 1 else this + 1

@Composable
private fun AppLogoMark(size: androidx.compose.ui.unit.Dp = 170.dp) {
  Canvas(modifier = Modifier.size(size)) {
    val center = Offset(this.size.width / 2f, this.size.height / 2f)
    val petalW = this.size.width * 0.23f
    val petalH = this.size.height * 0.42f
    val colors = listOf(
      Color(0xFF3B7DFF), Color(0xFF4C6DFF), Color(0xFF7656FF), Color(0xFFA950F5),
      Color(0xFFE35CD0), Color(0xFFC85BFF), Color(0xFF7D54F7), Color(0xFF4D88FF),
    )
    colors.forEachIndexed { index, color ->
      rotate(index * 45f, pivot = center) {
        drawRoundRect(
          brush = Brush.linearGradient(
            listOf(color.copy(alpha = 0.98f), color.copy(alpha = 0.58f)),
            start = Offset(center.x, center.y - petalH * 0.68f),
            end = Offset(center.x, center.y),
          ),
          topLeft = Offset(center.x - petalW / 2f, center.y - petalH * 0.88f),
          size = androidx.compose.ui.geometry.Size(petalW, petalH),
          cornerRadius = androidx.compose.ui.geometry.CornerRadius(petalW * 0.48f, petalW * 0.48f),
        )
      }
    }
    drawCircle(Color(0xFF251D35), radius = this.size.width * 0.14f, center = center)
  }
}

@Composable
private fun LoginAction(
  modifier: Modifier,
  text: String,
  primary: Boolean = false,
  checked: Boolean? = null,
  onClick: () -> Unit,
) {
  var focused by remember { mutableStateOf(false) }
  val shape = RoundedCornerShape(10.dp)
  val background = when {
    primary -> Brush.horizontalGradient(listOf(Color(0xFF2860DF), Color(0xFF933ADF)))
    else -> androidx.compose.ui.graphics.SolidColor(
      when {
        focused -> Color(0xFF5266B8)
        checked == true -> Color(0x665B68B9)
        else -> Color.White.copy(alpha = 0.12f)
      },
    )
  }
  Row(
    modifier = modifier
      .onFocusChanged { focused = it.isFocused }
      .background(background, shape)
      .border(if (focused) 2.dp else 1.dp, if (focused) Color.White else Color.White.copy(alpha = 0.16f), shape)
      .clickable(onClick = onClick),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
  ) {
    if (checked != null) {
      Box(
        modifier = Modifier.size(16.dp).border(1.dp, Color.White.copy(alpha = 0.8f), RoundedCornerShape(4.dp)),
        contentAlignment = Alignment.Center,
      ) {
        if (checked) BasicText("✓", style = TextStyle(color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold))
      }
    }
    BasicText(
      text = text,
      style = TextStyle(color = Color.White, fontSize = if (primary) 18.sp else 15.sp, fontWeight = FontWeight.SemiBold),
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@Composable
private fun GlassLoginField(
  modifier: Modifier,
  focusRequester: FocusRequester,
  up: FocusRequester,
  down: FocusRequester,
  left: FocusRequester? = null,
  right: FocusRequester? = null,
  label: String? = null,
  placeholder: String,
  keyboardType: androidx.compose.ui.text.input.KeyboardType = androidx.compose.ui.text.input.KeyboardType.Text,
  onValueChange: (String) -> Unit,
  masked: Boolean = false,
  value: String,
) {
  var focused by remember { mutableStateOf(false) }
  var editValue by remember {
    mutableStateOf(TextFieldValue(value, selection = TextRange(value.length)))
  }
  // A pasted URL can change the protocol without changing the host shown in this field.
  val fieldValue = if (editValue.text == value) editValue else TextFieldValue(value, selection = TextRange(value.length))
  Row(
    modifier = modifier
      .onPreviewKeyEvent { event ->
        if (!shouldHandleTvFocusMove(event.type)) return@onPreviewKeyEvent false
        val cursor = fieldValue.selection
        val target = when (event.key) {
          Key.DirectionDown -> down
          Key.DirectionUp -> up
          Key.DirectionLeft -> left?.takeIf { cursor.collapsed && cursor.start == 0 }
          Key.DirectionRight -> right?.takeIf { cursor.collapsed && cursor.end == fieldValue.text.length }
          else -> null
        } ?: return@onPreviewKeyEvent false
        target.requestFocus()
        true
      }
      .background(Color.White.copy(alpha = if (focused) 0.22f else 0.12f), RoundedCornerShape(10.dp))
      .border(if (focused) 2.dp else 1.dp, if (focused) Color(0xFFB5C3FF) else Color.White.copy(alpha = 0.14f), RoundedCornerShape(10.dp))
      .padding(horizontal = 12.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    if (label != null) {
      BasicText(text = label, style = TextStyle(color = Color(0xFFDAD7E9), fontSize = 14.sp))
      Spacer(modifier = Modifier.width(12.dp))
    }
    BasicTextField(
      value = fieldValue,
      onValueChange = {
        editValue = it
        if (it.text != value) onValueChange(it.text)
      },
      singleLine = true,
      keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
        keyboardType = keyboardType,
        imeAction = androidx.compose.ui.text.input.ImeAction.Next,
      ),
      keyboardActions = androidx.compose.foundation.text.KeyboardActions(onNext = { down.requestFocus() }),
      textStyle = TextStyle(color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium),
      cursorBrush = androidx.compose.ui.graphics.SolidColor(Color.White),
      visualTransformation = if (masked) PasswordVisualTransformation() else VisualTransformation.None,
      modifier = Modifier.weight(1f)
        .focusRequester(focusRequester)
        .onFocusChanged { focused = it.isFocused },
      decorationBox = { input ->
        Box(contentAlignment = Alignment.CenterStart) {
          if (fieldValue.text.isEmpty()) {
            BasicText(
              text = placeholder,
              style = TextStyle(color = Color.White.copy(alpha = 0.68f), fontSize = 15.sp),
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
          input()
        }
      },
    )
  }
}

@Composable
private fun ProgressBar(progress: Int) {
  Box(
    modifier = Modifier
      .fillMaxWidth()
      .height(10.dp)
      .background(Color(0x6610181E), RoundedCornerShape(5.dp)),
  ) {
    Box(
      modifier = Modifier
        .fillMaxWidth((progress.coerceIn(0, 100) / 100f))
        .height(10.dp)
        .background(accent, RoundedCornerShape(5.dp)),
    )
  }
}

private enum class TvAppScreen {
  Login,
  Connecting,
  AlbumSelection,
  Player,
  Settings,
  Queue,
  SystemInfo,

  Disconnected,
  Help,
  EmptyAlbums,
  EmptyPlaylist,
}

private sealed interface TvUpdateUiState {
  data object Idle : TvUpdateUiState
  data class Checking(val manual: Boolean) : TvUpdateUiState
  data class Available(val info: TvAppUpdateInfo) : TvUpdateUiState
  data class Downloading(val info: TvAppUpdateInfo, val progress: Int) : TvUpdateUiState
  data class ReadyToInstall(val info: TvAppUpdateInfo, val file: File) : TvUpdateUiState
  data class Error(val message: String) : TvUpdateUiState
}

enum class TvEmptyStateKind {
  Albums,
  Playlist,
}

data class TvEmptyStateCopy(
  val title: String,
  val description: String,
)

fun emptyStateCopy(kind: TvEmptyStateKind): TvEmptyStateCopy =
  when (kind) {
    TvEmptyStateKind.Albums -> TvEmptyStateCopy(
      title = "暂无可用相册",
      description = "请在后台的「设备中心」为这台电视授权播放相册，再选择重试。",
    )
    TvEmptyStateKind.Playlist -> TvEmptyStateCopy(
      title = "播放列表为空",
      description = "请在后台的「播放相册」检查入选照片和播放条件，或返回选择其他相册。",
    )
  }

enum class TvTouchTarget {
  AlbumCard,
  AlbumDetail,
  EmptyState,
  LoginButton,
  LoginInput,
  Player,
  QueueCard,
  ScanDone,
}

fun isTouchActivationEnabled(target: TvTouchTarget): Boolean =
  when (target) {
    TvTouchTarget.AlbumCard,
    TvTouchTarget.AlbumDetail,
    TvTouchTarget.EmptyState,
    TvTouchTarget.LoginButton,
    TvTouchTarget.LoginInput,
    TvTouchTarget.Player,
    TvTouchTarget.QueueCard,
    TvTouchTarget.ScanDone -> true
  }

data class TvAlbum(
  val albumId: String,
  val coverUrl: String,
  val description: String,
  val items: List<TvPlaylistItem>,
  val photoCount: Int,
  val sceneCount: Int,
  val title: String,
  val updatedAt: String,
)

// A playback album may contain photos from several source albums.
internal fun TvAlbum.playbackItems(): List<TvPlaylistItem> = items.map { it.copy(albumId = albumId, albumName = title) }

data class DeviceLoginResult(
  val ok: Boolean,
  val deviceToken: String = "",
  val message: String,
)

internal data class AlbumListLoadResult(
  val ok: Boolean,
  val albums: List<TvAlbum> = emptyList(),
  val message: String,
  val statusCode: Int = 0,
)

internal data class AlbumDetailLoadResult(
  val ok: Boolean,
  val album: TvAlbum? = null,
  val message: String,
  val statusCode: Int = 0,
)

private data class PlayRecordResult(
  val ok: Boolean,
  val message: String,
  val statusCode: Int = 0,
)

data class TvPosterCopy(val style: String, val title: String, val line: String)

data class TvPlaylistItem(
  val aiComment: String,
  val aiCommentStatus: String,
  val aiLocked: Boolean,
  val aiScore: Int?,
  val aiScoreStatus: String,
  val aiTags: List<String>,
  val albumId: String,
  val albumName: String,
  val animationTemplateId: String,
  val captionStyle: String,
  val captionText: String,
  val captionTitle: String,
  val displayTemplateId: String,
  val displayImageUrl: String,
  val backgroundImageUrl: String = displayImageUrl,
  val durationMs: Long,
  val aiImageUrl: String,
  val fontStyle: String,
  val fontWeight: String,
  val layoutTemplateId: String,
  val layoutPosition: String,
  val location: String,
  val mediaHeight: Int,
  val mediaOrientation: String,
  val mediaWidth: Int,
  val narrationVariants: List<TvNarrationVariant>,
  val photoId: String,
  val safeArea: TvSafeArea,
  val takenAt: String,
  val textColor: String,
  val topMetaLocation: String,
  val topMetaTime: String,
  val topMetaWeather: String,
  val compositionHint: TvCompositionHint? = null,
  val originalImageUrl: String = displayImageUrl,
  val posterImageUrl: String = "",
  val posterText: String = "",
  val posterCopy: TvPosterCopy? = null,
  val dateLabel: String = "",
  val capturePlace: String = "",
  val dailyDate: String? = null,
  val dailyIndex: Int? = null,
  val dailySchedule: List<TvDailySlot> = emptyList(),
  val posterReady: Boolean? = null,
) {
  val silent: Boolean get() = posterCopy?.style == "silent"
  val playbackDate: String
    get() = when {
      silent -> ""
      posterCopy != null -> dateLabel
      else -> topMetaTime.ifEmpty { takenAt }
    }
  val playbackPlace: String
    get() = when {
      silent -> ""
      posterCopy != null -> capturePlace
      else -> listOf(topMetaLocation.ifEmpty { location }, topMetaWeather).filter { it.isNotEmpty() }.joinToString(" / ")
    }
  val metaLine: String
    get() = listOf(albumName, takenAt, location)
      .filter { it.isNotBlank() }
      .joinToString(" 路 ")
  val topMetaLine: String
    get() = listOf(topMetaTime, topMetaLocation, topMetaWeather)
      .filter { it.isNotBlank() }
      .joinToString(" / ")
  val declaredIsPortrait: Boolean?
    get() = when {
      mediaOrientation.equals("portrait", ignoreCase = true) -> true
      mediaOrientation.equals("landscape", ignoreCase = true) -> false
      mediaWidth > 0 && mediaHeight > 0 -> mediaHeight > mediaWidth
      else -> null
    }
  val isPortrait: Boolean
    get() = declaredIsPortrait == true

  fun resolveIsPortrait(loadedWidth: Int, loadedHeight: Int): Boolean =
    declaredIsPortrait ?: (loadedWidth > 0 && loadedHeight > loadedWidth)
}

data class TvSafeArea(
  val x: Float,
  val y: Float,
  val w: Float,
  val h: Float,
) {
  fun normalized(): TvSafeArea {
    val normalizedX = x.coerceIn(0f, 0.9f)
    val normalizedY = y.coerceIn(0f, 0.86f)
    val normalizedW = w.coerceIn(0.18f, 0.8f)
    val normalizedH = h.coerceIn(0.08f, 0.5f)
    return copy(
      x = normalizedX,
      y = normalizedY,
      w = normalizedW.coerceAtMost(1f - normalizedX),
      h = normalizedH.coerceAtMost(1f - normalizedY),
    )
  }
}

data class TvNarrationVariant(
  val handwrittenThought: String,
  val lyricalClosure: String,
  val sceneDescription: String,
)

data class TvCompositionHint(
  val textRegions: List<TvSafeArea>,
  val protectedRegions: List<TvSafeArea>,
)

suspend fun loginDevice(
  serverUrl: String,
  username: String,
  password: String,
  deviceUniqueId: String = "android_tv_unknown",
  httpClient: OkHttpClient,
): DeviceLoginResult = withContext(Dispatchers.IO) {
  val apiBase = normalizeApiBase(serverUrl)
  val normalizedDeviceUniqueId = deviceUniqueId.ifBlank { "android_tv_unknown" }
  val body = JSONObject()
    .put("username", username)
    .put("password", password)
    .put("deviceUniqueId", normalizedDeviceUniqueId)
    .put("deviceName", "Android TV $normalizedDeviceUniqueId")
    .put("platform", "AndroidTV")
    .put("appVersion", BuildConfig.VERSION_NAME)
    .toString()

  try {
    val request = Request.Builder()
      .url("$apiBase/device/login")
      .post(body.toRequestBody(jsonMediaType))
      .build()

    httpClient.newCall(request).execute().use { response ->
      if (!response.isSuccessful) {
        return@withContext DeviceLoginResult(false, message = "Login failed: ${response.code}")
      }

      val json = JSONObject(response.body?.string().orEmpty())
      val token = json.optString("deviceToken")
      DeviceLoginResult(
        ok = token.isNotBlank(),
        deviceToken = token,
        message = if (token.isNotBlank()) "Login success" else "Backend did not return device token",
      )
    }
  } catch (error: Exception) {
    DeviceLoginResult(false, message = "Login error: ${error.message ?: "unknown error"}")
  }
}

internal suspend fun fetchAlbums(
  serverUrl: String,
  deviceToken: String,
  httpClient: OkHttpClient,
): AlbumListLoadResult = withContext(Dispatchers.IO) {
  val apiBase = normalizeApiBase(serverUrl)

  try {
    val request = Request.Builder()
      .url("$apiBase/device/albums")
      .header("Authorization", "Bearer $deviceToken")
      .header("X-Device-Token", deviceToken)
      .get()
      .build()

    httpClient.newCall(request).execute().use { response ->
      if (!response.isSuccessful) {
        return@withContext AlbumListLoadResult(false, message = "Album list fetch failed: ${response.code}", statusCode = response.code)
      }

      val albums = parseAlbumListJson(JSONObject(response.body?.string().orEmpty()), apiBase)
      AlbumListLoadResult(
        ok = true,
        albums = albums,
        message = if (albums.isNotEmpty()) "Albums loaded: ${albums.size}" else "No albums",
      )
    }
  } catch (error: Exception) {
    AlbumListLoadResult(false, message = "Album list fetch error: ${error.message ?: "unknown error"}")
  }
}

internal suspend fun fetchAlbumDetail(
  serverUrl: String,
  deviceToken: String,
  albumId: String,
  httpClient: OkHttpClient,
): AlbumDetailLoadResult = withContext(Dispatchers.IO) {
  val apiBase = normalizeApiBase(serverUrl)

  try {
    val request = Request.Builder()
      .url("$apiBase/device/albums/$albumId")
      .header("Authorization", "Bearer $deviceToken")
      .header("X-Device-Token", deviceToken)
      .get()
      .build()

    httpClient.newCall(request).execute().use { response ->
      if (!response.isSuccessful) {
        return@withContext AlbumDetailLoadResult(false, message = "Album detail fetch failed: ${response.code}", statusCode = response.code)
      }

      val album = parseAlbumDetailJson(JSONObject(response.body?.string().orEmpty()), apiBase)
      AlbumDetailLoadResult(
        ok = true,
        album = album,
        message = if (album.items.isNotEmpty()) "Album loaded: ${album.items.size} photos" else "Album is empty",
      )
    }
  } catch (error: Exception) {
    AlbumDetailLoadResult(false, message = "Album detail fetch error: ${error.message ?: "unknown error"}")
  }
}

internal fun playbackRecordBody(item: TvPlaylistItem, skipped: Boolean) =
  JSONObject()
    .put("durationSeconds", (item.durationMs / 1000).toInt().coerceAtLeast(1))
    .put("photoId", item.photoId)
    .apply { if (item.albumId.startsWith("play_")) put("albumId", item.albumId) }
    .put("policyId", "policy_demo_family")
    .put("skipped", skipped)

private suspend fun reportPlayRecord(
  serverUrl: String,
  deviceToken: String,
  item: TvPlaylistItem,
  skipped: Boolean,
  httpClient: OkHttpClient,
): PlayRecordResult = withContext(Dispatchers.IO) {
  val apiBase = normalizeApiBase(serverUrl)
  val body = playbackRecordBody(item, skipped).toString()
  try {
    val request = Request.Builder()
      .url("$apiBase/device/play-record")
      .header("Authorization", "Bearer $deviceToken")
      .header("X-Device-Token", deviceToken)
      .post(body.toRequestBody(jsonMediaType))
      .build()

    httpClient.newCall(request).execute().use { response ->
      if (response.isSuccessful) {
        PlayRecordResult(true, "")
      } else {
        PlayRecordResult(false, "Play record failed: ${response.code}", statusCode = response.code)
      }
    }
  } catch (error: Exception) {
    PlayRecordResult(false, "Play record error: ${error.message ?: "unknown error"}")
  }
}

fun parseAlbumListJson(json: JSONObject, apiBase: String = ""): List<TvAlbum> {
  return parseAlbumArray(json.optJSONArray("albums"), apiBase)
}

fun parseAlbumDetailJson(json: JSONObject, apiBase: String = ""): TvAlbum {
  return parseAlbumJson(json, apiBase, json.optJSONArray("items"))
}

private fun parseAlbumArray(albumsJson: JSONArray?, apiBase: String): List<TvAlbum> {
  val albums = mutableListOf<TvAlbum>()
  if (albumsJson == null) return albums

  for (index in 0 until albumsJson.length()) {
    val albumJson = albumsJson.optJSONObject(index) ?: continue
    albums.add(parseAlbumJson(albumJson, apiBase, albumJson.optJSONArray("items")))
  }

  return albums
}

private fun parseAlbumJson(json: JSONObject, apiBase: String, itemsJson: JSONArray?): TvAlbum {
  val items = parsePlaylistItems(apiBase, itemsJson)
  val title = json.optString("title").ifBlank { "Untitled album" }
  return TvAlbum(
    albumId = json.optString("albumId"),
    coverUrl = resolveApiUrl(apiBase, json.optString("coverImageUrl").ifBlank {
      json.optString("thumbnailUrl")
    }),
    description = json.optString("description").ifBlank { "No description" },
    items = items,
    photoCount = json.optInt("photoCount", items.size),
    sceneCount = items.map { it.location }.filter { it.isNotBlank() }.distinct().size.coerceAtLeast(1),
    title = title,
    updatedAt = json.optString("updatedAt").ifBlank {
      json.optString("latestTakenAt").ifBlank { items.maxOfOrNull { it.takenAt } ?: "2024-05-20" }
    },
  )
}

private fun parsePlaylistItems(apiBase: String, itemsJson: JSONArray?): List<TvPlaylistItem> {
  val items = mutableListOf<TvPlaylistItem>()
  if (itemsJson == null) return items

  for (index in 0 until itemsJson.length()) {
    val itemJson = itemsJson.optJSONObject(index) ?: continue
    items.add(parsePlaylistItem(apiBase, itemJson))
  }

  return items
}

private val posterPath = Regex("""/api/photos/([A-Za-z0-9_-]+)/poster/[0-9a-f]{64}\.jpg""")

internal fun TvPlaylistItem.posterChanged(updated: TvPlaylistItem): Boolean =
  posterImageUrl.substringBefore('?') != updated.posterImageUrl.substringBefore('?') || posterText != updated.posterText

private fun parsePosterCopy(copy: JSONObject?, ai: JSONObject?): TvPosterCopy? {
  if (copy == null || ai == null || ai.optBoolean("locked")) return null
  val title = copy.opt("title") as? String ?: return null
  val line = copy.opt("line") as? String ?: return null
  val style = copy.optString("style")
  val valid = when (style) {
    "silent" -> title.isEmpty() && line.isEmpty()
    "plain" -> title.isEmpty() && line.isNotBlank()
    "vertical", "handwriting", "serif" -> (title.isEmpty() || title.isNotBlank()) && line.isNotBlank()
    "playful" -> title.isNotBlank() && line.isNotBlank()
    else -> false
  }
  if (!valid || ai.opt("comment") != listOf(title, line).filter { it.isNotEmpty() }.joinToString("\n")) return null
  return TvPosterCopy(style, title, line)
}

fun parsePlaylistItem(apiBase: String, json: JSONObject): TvPlaylistItem {
  val ai = json.optJSONObject("ai")
  val posterCopy = parsePosterCopy(json.optJSONObject("posterCopy"), ai)
  val posterText = (json.opt("posterText") as? String).orEmpty()
  val poster = (json.opt("posterImageUrl") as? String)?.takeIf {
    ai?.optBoolean("locked") != true && (!json.has("posterCopy") || posterCopy != null) &&
      (posterCopy?.style != "silent" || posterText.isBlank()) &&
      posterPath.matchEntire(it.substringBefore('?'))?.groupValues?.get(1) == json.optString("photoId")
  }
  val caption = json.optJSONObject("caption")
  val display = json.optJSONObject("display")
  val layout = json.optJSONObject("layout")
  val media = json.optJSONObject("media")
  val topMeta = json.optJSONObject("topMeta")
  val animationTemplateId = display?.optString("animationTemplateId").orEmpty().ifBlank {
    json.optString("animationTemplateId")
  }
  val captionStyle = display?.optString("captionStyle").orEmpty().ifBlank {
    caption?.optString("style").orEmpty()
  }
  val layoutTemplateId = display?.optString("layoutTemplateId").orEmpty().ifBlank {
    json.optString("layoutTemplateId")
  }
  val displayImageUrl = json.optString("displayImageUrl").ifBlank {
    display?.optString("tvImageUrl").orEmpty()
  }
  val backgroundImageUrl = display?.optString("tvImageUrl").orEmpty().ifBlank {
    displayImageUrl
  }
  return TvPlaylistItem(
    aiComment = ai?.optString("comment").orEmpty(),
    aiCommentStatus = ai?.optString("commentStatus", "pending") ?: "pending",
    aiLocked = ai?.optBoolean("locked", false) ?: false,
    aiScore = if (ai != null && !ai.isNull("score")) ai.optInt("score") else null,
    aiScoreStatus = ai?.optString("scoreStatus", "pending") ?: "pending",
    aiTags = parseStringList(ai?.optJSONArray("tags")),
    albumId = json.optString("albumId"),
    albumName = json.optString("albumName"),
    animationTemplateId = animationTemplateId,
    captionStyle = captionStyle,
    captionText = posterCopy?.line ?: caption?.optString("text").orEmpty(),
    captionTitle = posterCopy?.title ?: caption?.optString("title").orEmpty().ifBlank {
      json.optString("photoId", "Untitled photo")
    },
    displayTemplateId = display?.optString("templateId").orEmpty(),
    displayImageUrl = resolveApiUrl(apiBase, displayImageUrl),
    backgroundImageUrl = resolveApiUrl(apiBase, backgroundImageUrl),
    durationMs = json.optLong("durationMs", 12_000L),
    aiImageUrl = (display?.opt("aiImageUrl") as? String)?.takeIf { it.isNotBlank() }?.let { resolveApiUrl(apiBase, it) }.orEmpty(),
    fontStyle = display?.optString("fontStyle").orEmpty().ifBlank { "sans-serif" },
    fontWeight = display?.optString("fontWeight").orEmpty().ifBlank { "regular" },
    layoutTemplateId = layoutTemplateId,
    layoutPosition = layout?.optString("position").orEmpty().ifBlank { "left_bottom" },
    location = json.optString("location"),
    mediaHeight = media?.optInt("height", 0) ?: 0,
    mediaOrientation = media?.optString("orientation", "unknown") ?: "unknown",
    mediaWidth = media?.optInt("width", 0) ?: 0,
    narrationVariants = if (posterCopy == null) parseNarrationVariants(json.optJSONArray("narrationVariants")) else emptyList(),
    photoId = json.optString("photoId"),
    safeArea = parseSafeArea(layout?.optJSONObject("safeArea")),
    takenAt = json.optString("takenAt"),
    textColor = display?.optString("textColor").orEmpty().ifBlank { "#FFFFFF" },
    topMetaLocation = topMeta?.optString("location").orEmpty(),
    topMetaTime = topMeta?.optString("time").orEmpty(),
    topMetaWeather = topMeta?.optString("weather").orEmpty(),
    compositionHint = parseCompositionHint(display?.optJSONObject("compositionHint")),
    originalImageUrl = resolveApiUrl(apiBase, json.optString("imageUrl").ifBlank { displayImageUrl }),
    posterImageUrl = poster?.let { resolveApiUrl(apiBase, it) }.orEmpty(),
    posterText = if (poster != null) posterText.ifEmpty { if (posterCopy == null) "" else ai?.optString("comment").orEmpty() } else "",
    posterCopy = posterCopy,
    dailyDate = parsePlaybackDate(json.opt("dailyDate")),
    dailyIndex = json.optInt("dailyIndex", -1).takeIf { it >= 0 },
    dailySchedule = parseDailySchedule(json.optJSONArray("dailySchedule")),
    posterReady = json.opt("posterReady") as? Boolean,
    dateLabel = (json.opt("dateLabel") as? String).orEmpty(),
    capturePlace = (json.opt("capturePlace") as? String).orEmpty(),
  )
}

internal fun parseCompositionHint(json: JSONObject?): TvCompositionHint? {
  if (json == null) return null
  fun regions(key: String, limit: Int): List<TvSafeArea> {
    val values = json.optJSONArray(key) ?: return emptyList()
    return buildList {
      for (index in 0 until minOf(values.length(), limit)) {
        val value = values.optJSONObject(index) ?: continue
        val x = value.optDouble("x", Double.NaN)
        val y = value.optDouble("y", Double.NaN)
        val w = value.optDouble("w", Double.NaN)
        val h = value.optDouble("h", Double.NaN)
        if (!listOf(x, y, w, h).all { it.isFinite() }) continue
        if (x < 0 || y < 0 || w <= 0 || h <= 0 || x + w > 1 || y + h > 1) continue
        add(TvSafeArea(x.toFloat(), y.toFloat(), w.toFloat(), h.toFloat()))
      }
    }
  }
  val text = regions("textRegions", 3)
  val protected = regions("protectedRegions", 8)
  return if (text.isEmpty() && protected.isEmpty()) null else TvCompositionHint(text, protected)
}

private fun parseSafeArea(json: JSONObject?): TvSafeArea {
  if (json == null) return TvSafeArea(x = 0.08f, y = 0.32f, w = 0.42f, h = 0.28f)
  return TvSafeArea(
    x = json.optDouble("x", 0.08).toFloat(),
    y = json.optDouble("y", 0.32).toFloat(),
    w = json.optDouble("w", 0.42).toFloat(),
    h = json.optDouble("h", 0.28).toFloat(),
  )
}

private fun parseNarrationVariants(json: JSONArray?): List<TvNarrationVariant> {
  if (json == null) return emptyList()
  return buildList {
    for (index in 0 until json.length()) {
      val candidate = json.optJSONObject(index) ?: continue
      val variant = TvNarrationVariant(
        handwrittenThought = candidate.optString("handwrittenThought").trim(),
        lyricalClosure = candidate.optString("lyricalClosure").trim(),
        sceneDescription = candidate.optString("sceneDescription").trim(),
      )
      if (
        variant.sceneDescription.isNotBlank() &&
        variant.handwrittenThought.isNotBlank() &&
        variant.lyricalClosure.isNotBlank()
      ) {
        add(variant)
      }
    }
  }
}

private fun TvPlaylistItem.captionLines(): List<String> {
  val text = aiComment
    .ifBlank { captionText }
    .replace(Regex("\\s+"), "")
    .trim('，', '。', ',', '.', ' ')
    .ifBlank { "这一刻，轻轻留在记忆里" }
  if (text.length <= 12) return listOf(text)

  val segments = text
    .split('，', '。', '、', ',', '.', '；', ';', ' ')
    .map { it.trim() }
    .filter { it.isNotBlank() }
  if (segments.size in 2..3) return segments.take(3)

  val lineCount = if (text.length <= 24) 2 else 3
  val lineLength = kotlin.math.ceil(text.length.toDouble() / lineCount).toInt()
  return text.chunked(lineLength).take(3)
}

private fun TvPlaylistItem.captionColor(): Color {
  return when (textColor.uppercase()) {
    "#000000" -> Color.Black
    "#FFFFFF" -> Color.White
    else -> Color.White
  }
}

private fun TvPlaylistItem.captionFontFamily(): FontFamily {
  return when (fontStyle.lowercase()) {
    "handwriting" -> FontFamily.Cursive
    "serif" -> FontFamily.Serif
    else -> FontFamily.SansSerif
  }
}

private fun TvPlaylistItem.captionFontWeight(isEmphasis: Boolean): FontWeight {
  return when (fontWeight.lowercase()) {
    "bold", "heavy" -> FontWeight.Bold
    "light" -> FontWeight.Light
    "regular" -> if (isEmphasis) FontWeight.Medium else FontWeight.Normal
    else -> if (isEmphasis) FontWeight.SemiBold else FontWeight.Medium
  }
}

private fun TvPlaylistItem.captionHorizontalAlignment(): Alignment.Horizontal {
  return when (layoutPosition.lowercase()) {
    "right_bottom", "top_right", "bottom_right" -> Alignment.End
    "center_safe" -> Alignment.CenterHorizontally
    else -> Alignment.Start
  }
}

private fun parseStringList(json: JSONArray?): List<String> {
  if (json == null) return emptyList()
  val items = mutableListOf<String>()
  for (index in 0 until json.length()) {
    val item = json.optString(index)
    if (item.isNotBlank()) items.add(item)
  }
  return items
}

private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

fun normalizeApiBase(serverUrl: String): String {
  val normalizedUrl = serverUrl.trim().trimEnd('/')
  return if (normalizedUrl.endsWith("/api")) normalizedUrl else "$normalizedUrl/api"
}

internal fun isDeviceAuthorizationFailure(statusCode: Int): Boolean = statusCode == 401 || statusCode == 403

internal fun refreshedPhotoIndex(items: List<TvPlaylistItem>, currentPhotoId: String?): Int =
  items.indexOfFirst { it.photoId == currentPhotoId }.coerceAtLeast(0)

fun defaultServerUrl(): String =
  BuildConfig.WRJDYK_TV_DEFAULT_SERVER_URL.ifBlank { fallbackServerUrl }

fun preferredServerUrl(
  storedServerUrl: String?,
  buildDefaultServerUrl: String = defaultServerUrl(),
): String {
  val stored = storedServerUrl?.trim().orEmpty()
  val buildDefault = buildDefaultServerUrl.trim().ifBlank { fallbackServerUrl }
  if (stored.isBlank()) return buildDefault
  if (isLegacyLocalBackendUrl(stored) && !isLegacyLocalBackendUrl(buildDefault)) return buildDefault
  if (isLoopbackServerUrl(stored) && !isLoopbackServerUrl(buildDefault)) return buildDefault
  return stored
}

fun shouldAttemptStoredCredentialAutoLogin(
  serverUrl: String,
  username: String,
  password: String,
  autoLoginEnabled: Boolean,
): Boolean = autoLoginEnabled &&
  serverUrl.trim().isNotBlank() &&
  username.trim().isNotBlank() &&
  password.trim().isNotBlank()

fun firstPlayableAlbumIndex(albums: List<TvAlbum>): Int {
  // Summary responses provide photoCount before the detailed playlist is fetched.
  val loaded = albums.indexOfFirst { it.items.isNotEmpty() }
  return if (loaded >= 0) loaded else albums.indexOfFirst { it.photoCount > 0 }
}

private fun isLegacyLocalBackendUrl(serverUrl: String): Boolean {
  val uri = try {
    java.net.URI(serverUrl.trim())
  } catch (_: IllegalArgumentException) {
    return false
  }
  val host = uri.host.orEmpty().lowercase()
  val port = if (uri.port == -1) 80 else uri.port
  return host in setOf("localhost", "127.0.0.1", "192.168.10.188") && port in setOf(3100, 3101)
}

fun isLoopbackServerUrl(serverUrl: String): Boolean {
  val host = try {
    java.net.URI(serverUrl.trim()).host.orEmpty().lowercase()
  } catch (_: IllegalArgumentException) {
    return false
  }
  return host == "localhost" || host == "127.0.0.1" || host == "::1"
}

private fun resolveApiUrl(apiBase: String, path: String): String {
  val normalizedPath = path.trim()
  if (normalizedPath.startsWith("http://") || normalizedPath.startsWith("https://")) {
    return normalizedPath
  }

  val apiRoot = if (apiBase.endsWith("/api")) apiBase.removeSuffix("/api") else apiBase
  return when {
    normalizedPath.startsWith("/api/") -> "$apiRoot$normalizedPath"
    normalizedPath.startsWith("/") -> "$apiBase$normalizedPath"
    else -> "$apiBase/$normalizedPath"
  }
}
