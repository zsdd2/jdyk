package com.wangrizhongxian.tv

import android.util.Log
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.input.key.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.ImageLoader
import coil3.BitmapImage
import coil3.compose.AsyncImage
import coil3.compose.asPainter
import coil3.request.ErrorResult
import coil3.request.SuccessResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min

internal data class AlbumDecodedPhoto(val item: TvPlaylistItem, val painter: Painter, val width: Int, val height: Int, val bitmap: Bitmap?)
internal data class AlbumStillFrame(
  val identity: AlbumSceneIdentity,
  val image: ImageBitmap,
  val original: Boolean,
)

internal data class AlbumRenderedScene(
  val identity: AlbumSceneIdentity,
  val photos: List<AlbumDecodedPhoto>,
  val layout: AlbumMeasuredLayout,
  val theme: AlbumTheme,
  val mode: AlbumPlaybackMode,
  val reducedMotion: Boolean,
  val entryMillis: Int = if (reducedMotion) 0 else 900,
  val photoIndex: Int = 0,
  val photoCount: Int = 1,
  val background: ImageBitmap? = null,
  val textBackground: ImageBitmap? = null,
  val textRasters: Map<AlbumMeasuredText, AlbumTextRaster> = emptyMap(),
  val referenceAssets: AlbumReferenceAssets? = null,
  val viewport: IntSize = IntSize.Zero,
) {
  val readingSequence: AlbumReadingSequence get() = referenceAssets?.sequence ?: layout.sequence
  val durationMillis: Long get() = referenceAssets?.durationMillis ?: layout.sequence.totalMillis
}

// Owned by the host: visiting settings/queue retains decoded images and the measured scene.
internal class AlbumRenderCache {
  val splitSeed: Int = kotlin.random.Random.nextInt()
  var still: AlbumStillFrame? by mutableStateOf(null)
  var current: AlbumRenderedScene? by mutableStateOf(null)
  var previous: AlbumRenderedScene? by mutableStateOf(null)
  var previousElapsed: Long = 0
  var currentElapsed: Long = 0
  var paused: Boolean = false
  val failedPhotos = mutableSetOf<String>()
  var failedPosters by mutableStateOf<Set<String>>(emptySet())
    private set
  fun failures(mode: AlbumPlaybackMode) = if (mode == AlbumPlaybackMode.StaticPoster) failedPosters else failedPhotos
  fun markPosterFailed(key: String) {
    failedPosters += key
  }
  fun resetFailures() {
    failedPhotos.clear()
    failedPosters = emptySet()
  }
  fun clear(keepFailures: Boolean = false) {
    still = null
    current = null
    previous = null
    if (!keepFailures) resetFailures()
    currentElapsed = 0
    previousElapsed = 0
    paused = false
  }
}

@Composable
internal fun MemoryExhibitionPlayer(
  autoplayEnabled: Boolean,
  offline: Boolean,
  frequency: TvPlaybackFrequency,
  displayIndex: Int,
  imageLoader: ImageLoader,
  item: TvPlaylistItem,
  displayCount: Int,
  items: List<TvPlaylistItem>,
  playbackSessionSeed: Int,
  playbackSession: AlbumPlaybackSession,
  renderCache: AlbumRenderCache,
  visitNonce: Long,
  playbackMode: AlbumPlaybackMode,
  themeId: Int,
  reducedMotion: Boolean,
  intervalMillis: Long,
  foregroundVisible: Boolean,
  onAutoNext: () -> Unit,
  onBack: () -> Unit,
  onNext: () -> Unit,
  onOpenQueue: () -> Unit,
  onOpenSettings: () -> Unit,
  onPrevious: () -> Unit,
  onPhotoReady: (TvPlaylistItem) -> Unit,
  onSelectPlaybackMode: (AlbumPlaybackMode) -> Unit,
  savingPlaybackPreferences: Boolean,
  playbackPreferencesMessage: String,
  playbackStatusText: String,
  touchEnabled: Boolean,
) {
  val context = LocalContext.current
  val focusRequester = remember { FocusRequester() }
  val playerInteraction = remember { MutableInteractionSource() }
  val identity = AlbumSceneIdentity(item.albumId, item.photoId, visitNonce)
  val authorized = items.filter { it.albumId == item.albumId }.map { it.photoId }.toSet()
  val snapshot = playbackSession.select(item, visitNonce, authorized) ?: return
  val hasPosters = items.any { it.albumId == item.albumId && it.hasPoster }
  val controls = remember { AlbumPlayerControls(hasPosters) }
  LaunchedEffect(hasPosters) { controls.updatePosters(hasPosters) }
  val currentItem by rememberUpdatedState(item)
  val currentItems by rememberUpdatedState(items)
  val currentAuthorized by rememberUpdatedState(authorized)
  val currentAutoNext by rememberUpdatedState(onAutoNext)
  val currentNext by rememberUpdatedState(onNext)
  val currentPhotoReady by rememberUpdatedState(onPhotoReady)
  val currentAutoplay by rememberUpdatedState(autoplayEnabled)
  val foreground by rememberUpdatedState(foregroundVisible)
  var elapsed by remember(identity) { mutableLongStateOf(playbackSession.elapsedMillis) }
  var retry by remember(identity) { mutableIntStateOf(0) }
  var loadFailed by remember(identity) { mutableStateOf(false) }
  var paused by remember { mutableStateOf(renderCache.paused) }
  val chromeOpen = controls.barVisible
  val controlsOpen = controls.visible
  var controlsTop by remember { mutableFloatStateOf(Float.NaN) }
  val isPaused by rememberUpdatedState(paused || controlsOpen)
  val fontResolver = LocalFontFamilyResolver.current
  val measurer = remember(fontResolver) { TextMeasurer(fontResolver, Density(1f, 1f), LayoutDirection.Ltr, cacheSize = 64) }

  BackHandler(enabled = controlsOpen) { controls.dismiss() }
  DisposableEffect(playbackSession) { onDispose { playbackSession.suspendClock() } }
  LaunchedEffect(identity, controlsOpen, chromeOpen, foregroundVisible) {
    if (foregroundVisible) focusRequester.requestFocus()
  }
  LaunchedEffect(controlsOpen, paused, foregroundVisible) {
    renderCache.paused = paused
    if (controlsOpen || paused || !foregroundVisible) playbackSession.suspendClock()
  }
  LaunchedEffect(controls.interaction, chromeOpen, savingPlaybackPreferences, foregroundVisible) {
    if (chromeOpen && !savingPlaybackPreferences && foregroundVisible) {
      delay(8_000)
      controls.dismiss()
    }
  }
  fun activate(control: AlbumControl) {
    controls.select(control)
    if (control.mode != null) {
      if (!savingPlaybackPreferences && control.mode != playbackMode) onSelectPlaybackMode(control.mode)
      return
    }
    playbackSession.suspendClock()
    if (control != AlbumControl.Menu && control != AlbumControl.Modes) controls.close()
    when (control) {
      AlbumControl.Toggle -> {
        paused = !paused
        renderCache.paused = paused
      }
      AlbumControl.Previous -> onPrevious()
      AlbumControl.Next -> onNext()
      AlbumControl.Menu -> controls.showMenu()
      AlbumControl.Modes -> controls.showBar(playbackMode)
      AlbumControl.Settings -> onOpenSettings()
      AlbumControl.Queue -> onOpenQueue()
      AlbumControl.Exit -> onBack()
      AlbumControl.Retry -> {
        renderCache.resetFailures()
        loadFailed = false
        retry++
      }
      else -> Unit
    }
  }

  BoxWithConstraints(
    Modifier.fillMaxSize().background(Color.Black)
      .focusRequester(focusRequester)
      .onPreviewKeyEvent { event ->
        controls.handleKey(event.nativeKeyEvent.keyCode, event.type == KeyEventType.KeyUp, loadFailed, ::activate)
      }.focusable(),
  ) {
    val density = LocalDensity.current
    val widthPixels = with(density) { maxWidth.toPx() }
    val heightPixels = with(density) { maxHeight.toPx() }
    val actualScale = min(widthPixels / 1920f, heightPixels / 1080f)
    val viewport = IntSize(widthPixels.toInt(), heightPixels.toInt())
    LaunchedEffect(identity, retry, viewport, measurer, offline) {
      if (renderCache.still?.identity == identity && playbackSession.ready) return@LaunchedEffect
      if (renderCache.current?.identity == identity && renderCache.current?.viewport == viewport && playbackSession.ready) return@LaunchedEffect
      loadFailed = false
      val cachedAlbum = (renderCache.still?.identity ?: renderCache.current?.identity)?.albumId
      if (cachedAlbum != null && cachedAlbum != identity.albumId) renderCache.clear()
      val source = currentItems.filter { it.albumId == identity.albumId }.distinctBy { it.photoId }
      val index = source.indexOfFirst { it.photoId == identity.photoId }
      val neighbors = if (index >= 0) (1 until source.size).take(2).map { source[(index + it) % source.size] } else emptyList()
      val original = playbackMode == AlbumPlaybackMode.StaticOriginal
      val strictPoster = playbackMode == AlbumPlaybackMode.StaticPoster
      if (playbackMode.isStatic || (playbackMode == AlbumPlaybackMode.Auto && snapshot.hasPoster)) {
        fun stillUrl(photo: TvPlaylistItem): String? = when {
          original -> photo.originalImageUrl.ifBlank { photo.displayImageUrl }.takeIf { it.isNotBlank() }
          photo.playable(AlbumPlaybackMode.StaticPoster, renderCache.failedPosters) -> photo.posterImageUrl
          else -> null
        }
        fun stillRequest(url: String) = playbackImageRequest(context, url, 1920, 1080, offline)
        val url = stillUrl(currentItem)
        val image = try {
          suspend fun fetchStill(path: String, timeout: Long) =
            withTimeoutOrNull(timeout) { imageLoader.execute(stillRequest(path)) }
          var result = url?.let { fetchStill(it, if (original) 10_000 else 4_000) }
          val transientFailure = result == null ||
            (result as? ErrorResult)?.throwable?.let(::isTransientPosterDownloadError) == true
          if (url != null && strictPoster && !offline && transientFailure) {
            delay(250)
            if (identity != playbackSession.currentIdentity || item.photoId !in currentAuthorized) return@LaunchedEffect
            result = stillUrl(currentItem)?.let { fetchStill(it, 10_000) }
          }
          ((result as? SuccessResult)?.image as? BitmapImage)?.bitmap
        } catch (cancelled: CancellationException) { throw cancelled } catch (_: Exception) { null }
        if (identity != playbackSession.currentIdentity || item.photoId !in currentAuthorized) return@LaunchedEffect
        if (image != null && (original || (image.width == 1920 && image.height == 1080))) {
          if (!playbackSession.markReady(identity, emptyList(), currentAuthorized,
              replaceReadyLayout = renderCache.current?.identity == identity)) return@LaunchedEffect
          renderCache.previous = null
          renderCache.current = null
          renderCache.currentElapsed = 0
          renderCache.still = AlbumStillFrame(identity, image.asImageBitmap(), original)
          renderCache.failedPhotos.remove(identity.photoId)
          currentPhotoReady(snapshot.copy(durationMs = intervalMillis))
          if (BuildConfig.DEBUG) Log.d("AlbumPlayback", "ready photo=${identity.photoId} visit=${identity.nonce} mode=$playbackMode duration=$intervalMillis reference=false")
          if (!offline && frequency != TvPlaybackFrequency.Fixed) {
            val tomorrow = shanghaiPlaybackDate(System.currentTimeMillis() + 86_400_000L)
            val next = when {
              frequency == TvPlaybackFrequency.Daily -> source.firstOrNull { it.slotOn(tomorrow) == 0 }
              original -> neighbors.firstOrNull { stillUrl(it) != null }
              else -> playbackStepIndex(source, index, TvPlaybackPreferences(mode = AlbumPlaybackMode.StaticPoster),
                renderCache.failedPosters)?.let(source::get)
            }
            next?.takeIf { it.photoId != identity.photoId && it.photoId in currentAuthorized }
              ?.let(::stillUrl)?.let { imageLoader.enqueue(stillRequest(it)) }
          }
          return@LaunchedEffect
        }
        if (strictPoster || original) {
          if (strictPoster) {
            if (url != null) renderCache.markPosterFailed(snapshot.posterKey)
          } else renderCache.failedPhotos.add(identity.photoId)
          renderCache.still = null
          loadFailed = true
          if (strictPoster || currentAutoplay) currentNext()
          return@LaunchedEffect
        }
      }
      suspend fun decode(photo: TvPlaylistItem, width: Int, height: Int): AlbumDecodedPhoto? {
        return try {
          val result = withTimeoutOrNull(10_000) {
            imageLoader.execute(playbackImageRequest(context, photo.originalImageUrl.ifBlank { photo.displayImageUrl }, width, height, offline))
          }
          (result as? SuccessResult)?.let {
            AlbumDecodedPhoto(photo, it.image.asPainter(context, FilterQuality.Medium), it.image.width, it.image.height, (it.image as? BitmapImage)?.bitmap)
          }
        } catch (cancelled: CancellationException) { throw cancelled } catch (_: Exception) { null }
      }
      val neighborJobs = neighbors.map { photo -> async { decode(photo, 1440, 1080) } }
      var main = decode(currentItem, widthPixels.toInt().coerceAtLeast(1), heightPixels.toInt().coerceAtLeast(1))
      if (main == null) {
        delay(500)
        val refreshed = currentItem
        val fallback = if (refreshed.originalImageUrl != item.originalImageUrl) refreshed else
          refreshed.copy(originalImageUrl = refreshed.aiImageUrl.ifBlank { refreshed.displayImageUrl })
        main = decode(fallback, widthPixels.toInt().coerceAtLeast(1), heightPixels.toInt().coerceAtLeast(1))
        if (main == null && refreshed.displayImageUrl.isNotBlank() && refreshed.displayImageUrl != fallback.originalImageUrl) {
          main = decode(refreshed.copy(originalImageUrl = refreshed.displayImageUrl),
            widthPixels.toInt().coerceAtLeast(1), heightPixels.toInt().coerceAtLeast(1))
        }
      }
      // Neighbors may use the preparation window, but cannot delay a usable main photo indefinitely.
      if (main != null) withTimeoutOrNull(3_000) { neighborJobs.forEach { it.join() } }
      val readyNeighbors = neighborJobs.filter { it.isCompleted && !it.isCancelled }.mapNotNull { it.await() }
        .filter { it.item.photoId in currentAuthorized }
      neighborJobs.filter { !it.isCompleted }.forEach { it.cancelAndJoin() }
      if (identity != playbackSession.currentIdentity || item.photoId !in currentAuthorized) return@LaunchedEffect
      if (main == null) {
        loadFailed = true
        renderCache.failedPhotos.add(identity.photoId)
        if (currentAutoplay && currentAuthorized.size > 1 && !renderCache.failedPhotos.containsAll(currentAuthorized)) {
          delay(2_000)
          if (!isPaused && foreground) currentAutoNext()
        }
        return@LaunchedEffect
      }
      val selectedMode = albumPlaybackMode(playbackMode, visitNonce - 1, readyNeighbors.size + 1, widthPixels >= 960)
      val themeCandidates = albumThemeCandidates(snapshot.photoId, themeId).let {
        if (snapshot.compositionHint == null || widthPixels < 960 || selectedMode != AlbumPlaybackMode.SlowPan) it.take(1) else it
      }.map(::albumReferencePortraitTheme)
      val (selectedTheme, measured) = try {
        selectAlbumMeasuredTheme(themeCandidates) { theme ->
          val candidate = buildAlbumMeasuredLayout(snapshot, theme, selectedMode, main.width, main.height, measurer,
            maxOf(18_000, intervalMillis, snapshot.durationMs), widthPixels < 960, actualScale)
          if (candidate.poster || candidate.kind != AlbumTextLayout.Themed || albumHasReadableOverlay(main, candidate, theme)) candidate else
            buildAlbumMeasuredLayout(snapshot, theme, selectedMode, main.width, main.height, measurer,
              maxOf(18_000, intervalMillis, snapshot.durationMs), widthPixels < 960, actualScale, allowOverlay = false)
        }
      } catch (_: IllegalArgumentException) {
        loadFailed = true
        return@LaunchedEffect
      }
      val photos = listOf(main) + readyNeighbors
      val referenceAssets = prepareAlbumReferenceAssets(photos, selectedMode, measured, measurer, actualScale,
        renderCache.splitSeed xor playbackSessionSeed xor identity.hashCode())
      val background = if (referenceAssets != null) null else withContext(Dispatchers.Default) { albumSoftBackground(main.bitmap) }
      val textBackground = if (referenceAssets != null || !measured.poster) null else withContext(Dispatchers.Default) {
        albumTextBackdrop(if (measured.landscape) albumSoftBackground(main.bitmap, containForeground = true) else background,
          measured, selectedTheme, if (measured.landscape) albumProtectedSubjectBounds(snapshot.compositionHint,
            main.width, main.height, snapshot.mediaWidth, snapshot.mediaHeight).orEmpty() else emptyList())
      }
      val textRasters = if (referenceAssets != null) emptyMap() else albumTextRasters(measured, actualScale)
      if (!playbackSession.markReady(identity, readyNeighbors.map { it.item }, currentAuthorized,
          replaceReadyLayout = renderCache.current?.identity == identity)) return@LaunchedEffect
      renderCache.still = null
      renderCache.previous = renderCache.current?.takeIf { it.identity.photoId in currentAuthorized }
      renderCache.previousElapsed = renderCache.currentElapsed
      renderCache.currentElapsed = 0
      renderCache.current = AlbumRenderedScene(identity, photos, measured, selectedTheme, selectedMode, reducedMotion,
        entryMillis = if (reducedMotion || isPaused) 0 else 900, photoIndex = displayIndex, photoCount = displayCount,
        background = background, textBackground = textBackground, textRasters = textRasters, referenceAssets = referenceAssets, viewport = viewport)
      elapsed = 0
      renderCache.failedPhotos.remove(identity.photoId)
      currentPhotoReady(snapshot.copy(durationMs = if (frequency.timed) intervalMillis else renderCache.current!!.durationMillis))
      if (BuildConfig.DEBUG) Log.d("AlbumPlayback", "ready photo=${identity.photoId} visit=${identity.nonce} theme=${selectedTheme.id} mode=$selectedMode layout=${measured.kind} pages=${measured.readingPages.size} duration=${renderCache.current!!.durationMillis} titleLines=${measured.title?.layout?.lineCount ?: 0} reference=${referenceAssets != null} referencePages=${referenceAssets?.readingPages?.size ?: 0} referenceOverflow=${listOfNotNull(referenceAssets?.title, referenceAssets?.description, referenceAssets?.closing).any { it.overflows }}")
      if (BuildConfig.DEBUG && selectedMode == AlbumPlaybackMode.Split) {
        Log.d("AlbumPlayback", "split visit=${identity.nonce} plans=${referenceAssets?.splitCompositions}")
      }
    }
    val scene = renderCache.current?.takeIf { !playbackMode.isStatic && it.identity.albumId == item.albumId && it.identity.photoId in authorized }
    val poster = renderCache.still?.takeIf { it.identity.albumId == item.albumId && it.identity.photoId in authorized }
    LaunchedEffect(identity, poster, autoplayEnabled) {
      if (poster?.identity != identity || !autoplayEnabled) return@LaunchedEffect
      // The whole poster is one still frame. Only the autoplay clock needs to run.
      while (true) {
        val time = playbackSession.tick(identity, android.os.SystemClock.uptimeMillis(), isPaused, foreground)
        if (time >= intervalMillis && !isPaused && foreground && currentAutoplay) {
          currentAutoNext()
          return@LaunchedEffect
        }
        delay(100)
      }
    }
    LaunchedEffect(identity, scene, viewport) {
      if (scene?.identity != identity || scene.viewport != viewport) {
        playbackSession.suspendClock()
        return@LaunchedEffect
      }
      var advanced = false
      var visibleSegment = -1
      while (true) {
        withFrameMillis { now ->
          elapsed = playbackSession.tick(identity, now, isPaused, foreground)
          renderCache.currentElapsed = elapsed
          val entry = scene.entryMillis
          val segment = albumSequenceFrame(scene.readingSequence, (elapsed - entry).coerceAtLeast(0), reducedMotion).index
          if (BuildConfig.DEBUG && segment != visibleSegment) {
            visibleSegment = segment
            Log.d("AlbumPlayback", "segment photo=${identity.photoId} index=$segment/${scene.readingSequence.segments.size} elapsed=$elapsed")
          }
          if (elapsed >= intervalMillis && !advanced && !isPaused && foreground && currentAutoplay) {
            advanced = true
            currentAutoNext()
          }
          if (elapsed >= entry) renderCache.previous = null
        }
      }
    }
    val ready = poster?.identity == identity || (scene?.identity == identity && scene.viewport == viewport)
    var showLoading by remember(identity, retry) { mutableStateOf(false) }
    LaunchedEffect(identity, retry, ready) {
      if (!ready) {
        delay(500)
        showLoading = true
      }
    }
    val textVisible = ready && !controlsOpen && !snapshot.silent && playbackMode != AlbumPlaybackMode.StaticOriginal
    // A finished poster has its lettering baked in. Show the original under the controls.
    val hidePoster = !playbackMode.isStatic && (controlsOpen || (!ready && snapshot.silent))
    if (poster != null && hidePoster) {
      AsyncImage(
        model = item.originalImageUrl.ifBlank { item.aiImageUrl.ifBlank { item.displayImageUrl } },
        imageLoader = imageLoader,
        contentDescription = null,
        contentScale = ContentScale.Fit,
        modifier = Modifier.fillMaxSize(),
      )
    }
    val pageLabel = scene?.let { playbackPageLabel(it.photoIndex, it.photoCount) }
      ?: playbackPageLabel(displayIndex, displayCount)
    val statusLabel = if (paused) "已暂停 · 确定继续    $pageLabel" else pageLabel
    Canvas(Modifier.fillMaxSize().semantics {
      contentDescription = "照片 $statusLabel" + if (textVisible) "\n${scene?.referenceAssets?.readingText ?: scene?.layout?.copy?.readingText ?: snapshot.posterText}" else ""
    }) {
      val scale = min(size.width / 1920f, size.height / 1080f)
      val photoBottom = if (!chromeOpen) 1080f else if (controlsTop.isNaN()) 720f else
        ((controlsTop - (size.height - 1080f * scale) / 2) / scale - 24f).coerceAtLeast(120f)
      translate((size.width - 1920f * scale) / 2, (size.height - 1080f * scale) / 2) {
        scale(scale, scale, Offset.Zero) {
          if (poster != null && !hidePoster) {
            if (poster.original) {
              val bounds = albumContainedImageBounds(poster.image.width, poster.image.height, Rect(0f, 0f, 1920f, 1080f))
              drawImage(poster.image, dstOffset = androidx.compose.ui.unit.IntOffset(bounds.left.toInt(), bounds.top.toInt()),
                dstSize = IntSize(bounds.width.toInt().coerceAtLeast(1), bounds.height.toInt().coerceAtLeast(1)))
            } else drawImage(poster.image, topLeft = Offset.Zero)
          } else if (scene != null) {
            val entryProgress = if (!ready || reducedMotion || scene.entryMillis == 0) 1f else (elapsed / scene.entryMillis.toFloat()).coerceIn(0f, 1f)
            renderCache.previous?.takeIf { ready && it.identity.photoId in authorized && it.identity.albumId == item.albumId }?.let {
              drawAlbumScene(it, renderCache.previousElapsed, authorized, 1f - entryProgress, false, -1f,
                photoBottom = photoBottom,
                excludedPhotos = if (scene.mode == AlbumPlaybackMode.Gallery) scene.photos.map { p -> p.item.photoId }.toSet() else emptySet())
            }
            drawAlbumScene(scene.copy(reducedMotion = reducedMotion), if (ready) elapsed else renderCache.currentElapsed, authorized, entryProgress, textVisible, 1f,
              fromScene = renderCache.previous.takeIf { ready }, transitionProgress = entryProgress, photoBottom = photoBottom)
          }
        }
      }
    }
    // A sibling behind the buttons receives only taps outside their bounds.
    if (touchEnabled) {
      Box(Modifier.matchParentSize().focusProperties { canFocus = false }
        .clickable(interactionSource = playerInteraction, indication = null,
          onClickLabel = if (controlsOpen) "收起" else "显示播放控制") {
          if (controls.visible) controls.dismiss() else activate(AlbumControl.Modes)
        })
    }
    val compact = maxWidth < 880.dp || maxHeight < 440.dp
    if (ready && (paused || controlsOpen)) {
      BasicText(if (controlsOpen) pageLabel else statusLabel,
        Modifier.align(Alignment.TopEnd).padding(if (compact) 16.dp else 32.dp)
          .background(Color(0xE6141816), RoundedCornerShape(8.dp)).padding(horizontal = 14.dp, vertical = 8.dp),
        style = TextStyle(color = Color(0xFFFFF3DF), fontSize = if (compact) 15.sp else 18.sp))
    }
    if (!controlsOpen && !ready && (loadFailed || showLoading || (scene == null && poster == null))) {
      Column(Modifier.align(Alignment.BottomCenter).padding(if (compact) 12.dp else 36.dp)
        .background(Color(0xF2151917), RoundedCornerShape(12.dp)).padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        val posterUnavailable = loadFailed && playbackMode == AlbumPlaybackMode.StaticPoster
        BasicText(when {
          posterUnavailable -> "暂无可播放的静态海报"
          loadFailed -> "照片暂时无法加载"
          playbackMode == AlbumPlaybackMode.StaticPoster -> "正在准备静态海报"
          else -> "正在准备照片"
        }, style = TextStyle(color = Color(0xFFFFF3DF), fontSize = 20.sp))
        Spacer(Modifier.height(8.dp))
        BasicText(when {
          posterUnavailable -> "确定重试 · 按下键切换画面模式 · 返回相册"
          loadFailed -> "确定重试 · 左右切换照片 · 返回相册"
          else -> "图片就绪后开始播放"
        }, style = TextStyle(color = Color(0xFFE0DDCF), fontSize = 15.sp))
        if (loadFailed && touchEnabled) {
          Spacer(Modifier.height(10.dp))
          AlbumControlButton("重新加载", focused = true, compact = compact, modifier = Modifier.width(136.dp)) { activate(AlbumControl.Retry) }
        }
      }
    }
    if (chromeOpen) {
      val feedback = when {
        savingPlaybackPreferences -> "正在切换…"
        playbackPreferencesMessage.contains("失败") -> playbackPreferencesMessage
        loadFailed && playbackMode == AlbumPlaybackMode.StaticPoster -> "暂无可播放的静态海报"
        loadFailed -> "照片加载失败，收起后按确定重试"
        !ready -> "正在准备照片"
        hasPosters && playbackMode == AlbumPlaybackMode.Auto && poster == null -> "这张照片暂无可用海报，已自动播放原图"
        scene != null && playbackMode != AlbumPlaybackMode.Auto && scene.mode != playbackMode -> "图片不足或窗口较窄，当前使用慢推拉"
        else -> ""
      }
      AlbumControlBar(controls, playbackMode, paused, compact, touchEnabled, savingPlaybackPreferences,
        listOf(feedback, playbackStatusText).filter { it.isNotBlank() }.joinToString(" · "),
        Modifier.align(Alignment.BottomCenter).padding(if (compact) 12.dp else 24.dp)
          .onGloballyPositioned { controlsTop = it.positionInRoot().y }, ::activate)
    }
    if (controls.menuOpen) {
      AlbumControlMenu(controls, paused, compact, touchEnabled,
        Modifier.align(Alignment.CenterStart).padding(if (compact) 12.dp else 36.dp), ::activate)
    }
  }
}

internal fun albumPhotoSlots(mode: AlbumPlaybackMode, count: Int, bounds: Rect, progress: Float): List<Rect> {
  val n = count.coerceIn(1, 3)
  if (n == 1 || mode.isStatic || mode == AlbumPlaybackMode.SlowPan || mode == AlbumPlaybackMode.Auto) return listOf(bounds)
  if (mode == AlbumPlaybackMode.Gallery) {
    val side = bounds.width * if (n == 3) .20f else .26f
    val gap = bounds.width * .02f
    val main = bounds.width - (side + gap) * (n - 1)
    val mainX = bounds.left + if (n == 3) side + gap else 0f
    val mainRect = Rect(mainX, bounds.top, mainX + main, bounds.bottom)
    val insetY = bounds.height * .075f
    return listOf(mainRect) + if (n == 3) listOf(
      Rect(bounds.left, bounds.top + insetY, bounds.left + side, bounds.bottom - insetY),
      Rect(mainRect.right + gap, bounds.top + insetY, bounds.right, bounds.bottom - insetY),
    ) else listOf(Rect(mainRect.right + gap, bounds.top + insetY, bounds.right, bounds.bottom - insetY))
  }
  val ratio = .6f - .1f * progress.coerceIn(0f, 1f)
  val divider = bounds.left + bounds.width * ratio
  val first = Rect(bounds.left, bounds.top, divider - 8f, bounds.bottom)
  return listOf(first) + if (n == 3) listOf(
    Rect(divider + 8f, bounds.top, bounds.right, bounds.center.y - 8f),
    Rect(divider + 8f, bounds.center.y + 8f, bounds.right, bounds.bottom),
  ) else listOf(Rect(divider + 8f, bounds.top, bounds.right, bounds.bottom))
}

internal fun albumPhotoScale(elapsed: Long, reducedMotion: Boolean): Float =
  if (reducedMotion) 1f else .97f + .03f * ((1 - cos(2 * PI * (elapsed % 14_000) / 14_000)) / 2).toFloat()

internal data class AlbumSequenceFrame(val index: Int, val alpha: Float)
internal fun albumSequenceFrame(sequence: AlbumReadingSequence, elapsed: Long, reducedMotion: Boolean): AlbumSequenceFrame {
  var start = 0L
  sequence.segments.forEachIndexed { index, segment ->
    val end = start + segment.durationMillis
    if (elapsed < end || index == sequence.segments.lastIndex) return AlbumSequenceFrame(index, 1f)
    if (elapsed < end + 350) {
      val phase = elapsed - end
      if (reducedMotion) return AlbumSequenceFrame(if (phase < 175) index else index + 1, 1f)
      return if (phase < 175) AlbumSequenceFrame(index, (1f - phase / 150f).coerceAtLeast(0f))
        else AlbumSequenceFrame(index + 1, ((phase - 200) / 150f).coerceAtLeast(0f))
    }
    start = end + 350
  }
  return AlbumSequenceFrame(sequence.segments.lastIndex, 1f)
}

internal fun albumEntryFrame(theme: AlbumTheme, elapsed: Long, description: Boolean, reducedMotion: Boolean): AlbumBreathingFrame {
  if (reducedMotion) return AlbumBreathingFrame(1f, 0f, 1f)
  if (elapsed >= 900) return albumBreathingFrame(theme, elapsed - 900, description)
  val motion = theme.breathing
  val p = ((elapsed - (900 - motion.entryMillis)).toFloat() / motion.entryMillis).coerceIn(0f, 1f)
  val ease = (1 - cos(PI * p)).toFloat() / 2
  val bounce = motion.entryBounce && !description
  val bouncePhase = (1 - cos(PI * if (p < .65f) p / .65f else (p - .65f) / .35f)).toFloat() / 2
  val scale = if (!bounce) 1f else if (p < .65f) .985f + .023f * bouncePhase else 1.008f - .008f * bouncePhase
  val y = if (!bounce) motion.entryFloatPixels * (1 - ease) else if (p < .65f) 8f - 10f * bouncePhase else -2f + 2f * bouncePhase
  return AlbumBreathingFrame(scale, y, ease)
}

private fun DrawScope.drawAlbumScene(scene: AlbumRenderedScene, elapsed: Long, authorized: Set<String>, alpha: Float, showText: Boolean, direction: Float,
  fromScene: AlbumRenderedScene? = null, transitionProgress: Float = 1f, excludedPhotos: Set<String> = emptySet(), photoBottom: Float = 1080f) {
  if (drawAlbumReferenceScene(scene, (elapsed - scene.entryMillis).coerceAtLeast(0), authorized - excludedPhotos,
      alpha, showText, photoBottom)) return
  val theme = scene.theme
  val layout = scene.layout
  val background = Color(0xFF606060)
  val grey = if (theme.id == 9) ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) }) else null
  drawRect(background.copy(alpha = alpha), size = Size(1920f, 1080f))
  scene.background?.let { image ->
    scale(1920f / image.width, 1080f / image.height, Offset.Zero) { drawImage(image, alpha = alpha, colorFilter = grey) }
  }
  fun drawTextBackground() { scene.textBackground?.let { image ->
    scale(1920f / image.width, 1080f / image.height, Offset.Zero) { drawImage(image, alpha = alpha) }
  } }
  if (layout.poster && !layout.landscape && showText) drawTextBackground()
  val readingTime = (elapsed - scene.entryMillis).coerceAtLeast(0)
  val splitProgress = if (scene.reducedMotion) 1f else ((readingTime - layout.sequence.totalMillis / 2 + 600) / 1200f).coerceIn(0f, 1f)
  val photos = scene.photos
  val photoBounds = albumPhotoBoundsAboveControls(layout.photoBounds, photoBottom)
  val slots = albumPhotoSlots(scene.mode, photos.size, photoBounds, splitProgress)
  slots.forEachIndexed { index, target ->
    val photo = photos[index]
    if (photo.item.photoId !in authorized || photo.item.photoId in excludedPhotos) return@forEachIndexed
    val previousIndex = if (scene.mode == AlbumPlaybackMode.Gallery) fromScene?.photos?.indexOfFirst { it.item.photoId == photo.item.photoId } ?: -1 else -1
    val previousBounds = if (previousIndex >= 0 && fromScene != null) albumPhotoSlots(fromScene.mode, fromScene.photos.size,
      albumPhotoBoundsAboveControls(fromScene.layout.photoBounds, photoBottom), 1f).getOrNull(previousIndex) else null
    val bounds = if (previousBounds == null) target else albumInterpolateRect(previousBounds, target, transitionProgress)
    val photoAlpha = if (previousBounds == null) alpha else 1f
    val zoom = if (scene.mode == AlbumPlaybackMode.SlowPan) albumPhotoScale(readingTime, scene.reducedMotion) else 1f
    // Fit against the smallest split window for the whole visit, so the divider never crops a face.
    val minWidth = if (scene.mode == AlbumPlaybackMode.Split) photoBounds.width * (if (index == 0) .5f else .4f) - 8f else bounds.width
    val fit = min(minWidth / photo.width, bounds.height / photo.height) * zoom
    val imageSize = Size(photo.width * fit, photo.height * fit)
    val galleryOffset = if (scene.mode == AlbumPlaybackMode.Gallery && !scene.reducedMotion && previousBounds == null) (1f - alpha) * direction * photoBounds.width * .18f else 0f
    clipRect(photoBounds.left, photoBounds.top, photoBounds.right, photoBounds.bottom) {
      if (scene.mode == AlbumPlaybackMode.Gallery) drawRoundRect(Color.Black.copy(alpha = .16f * alpha), Offset(bounds.left + galleryOffset, bounds.top + 8), bounds.size, androidx.compose.ui.geometry.CornerRadius(3f))
      translate(bounds.center.x - imageSize.width / 2 + galleryOffset, bounds.center.y - imageSize.height / 2) {
        with(photo.painter) { draw(imageSize, photoAlpha, grey) }
      }
    }
  }
  layout.panelBounds?.takeUnless { layout.poster }?.let { bounds ->
    val color = layout.panelColor ?: background
    drawRect(color.copy(alpha = color.alpha * alpha), bounds.topLeft, bounds.size)
  }
  if (!showText) return
  if (layout.landscape) drawTextBackground()
  val frame = albumSequenceFrame(layout.sequence, readingTime, scene.reducedMotion)
  val segment = layout.sequence.segments[frame.index]
  val textTime = if (scene.entryMillis == 0) elapsed + 900 else elapsed
  fun drawBlock(block: AlbumMeasuredText?, description: Boolean = false, opacity: Float = 1f, static: Boolean = false) {
    if (block == null) return
    val motion = if (static) AlbumBreathingFrame(1f, 0f, if (scene.reducedMotion || textTime >= 900) 1f else albumEntryFrame(theme, textTime, true, false).alpha) else albumEntryFrame(theme, textTime, description, scene.reducedMotion)
    translate(0f, motion.translationY) {
      scale(motion.scale, motion.scale, block.pivot) {
        val raster = scene.textRasters[block]
        if (raster == null) drawText(block.layout, topLeft = block.position, alpha = opacity * motion.alpha)
        else translate(raster.origin.x, raster.origin.y) {
          scale(1f / raster.scale, 1f / raster.scale, Offset.Zero) { drawImage(raster.image, alpha = opacity * motion.alpha) }
        }
      }
    }
  }
  when (segment.kind) {
    AlbumReadingKind.First, AlbumReadingKind.Closing -> {
      drawBlock(layout.title)
      drawBlock(if (segment.kind == AlbumReadingKind.Closing || layout.copy.scene.isEmpty()) layout.closing else layout.scene, true, frame.alpha)
    }
    AlbumReadingKind.Reading -> drawBlock(layout.readingPages.getOrNull(segment.pageIndex), opacity = frame.alpha, static = true)
    AlbumReadingKind.Metadata -> drawBlock(layout.metadataPages.getOrNull(segment.pageIndex), opacity = frame.alpha, static = true)
  }
  drawBlock(layout.metadata, static = true)
  val anchor = layout.title?.envelope ?: layout.readingPages.firstOrNull()?.envelope
  if (anchor != null) {
    val color = Color(theme.accentColor)
    when (theme.id) {
      1, 7 -> drawLine(color, Offset(anchor.left, anchor.top - 18), Offset(anchor.left + if (theme.id == 7) 84 else 42, anchor.top - 18), if (theme.id == 7) 4f else 2f)
      3 -> drawLine(color.copy(alpha = .5f), Offset(anchor.right + 16, anchor.top), Offset(anchor.right + 16, min(anchor.bottom, anchor.top + 180)), 1f)
      4 -> drawCircle(color, 6f, Offset(anchor.left + 6, anchor.top - 20))
      9 -> drawCircle(color, 7f, Offset(anchor.left + 7, anchor.top - 20))
    }
  }
}

internal fun albumInterpolateRect(from: Rect, to: Rect, progress: Float): Rect {
  val p = (1 - cos(PI * progress.coerceIn(0f, 1f))).toFloat() / 2
  fun mix(a: Float, b: Float) = a + (b - a) * p
  return Rect(mix(from.left, to.left), mix(from.top, to.top), mix(from.right, to.right), mix(from.bottom, to.bottom))
}

internal fun albumPhotoBoundsAboveControls(bounds: Rect, photoBottom: Float): Rect =
  Rect(bounds.left, bounds.top, bounds.right, min(bounds.bottom, photoBottom).coerceAtLeast(bounds.top + 1f))
