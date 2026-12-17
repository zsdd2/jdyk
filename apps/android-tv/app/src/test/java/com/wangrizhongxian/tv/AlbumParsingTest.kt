package com.wangrizhongxian.tv

import androidx.compose.ui.input.key.KeyEventType
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient

class AlbumParsingTest {
  private fun posterItemJson(style: String, title: String, line: String): JSONObject =
    JSONObject().put("photoId", "p-1").put("imageUrl", "/api/photos/p-1/file")
      .put("posterImageUrl", "/api/photos/p-1/poster/${"a".repeat(64)}.jpg?signature=xyz")
      .put("posterCopy", JSONObject().put("style", style).put("title", title).put("line", line))
      .put("ai", JSONObject().put("locked", false).put("comment", listOf(title, line).filter { it.isNotEmpty() }.joinToString("\n")))
      .put("caption", JSONObject().put("title", "").put("text", ""))
      .put("topMeta", JSONObject().put("time", "旧时间").put("location", "旧地点").put("weather", "旧天气"))
      .put("dateLabel", "二〇二〇年春").put("capturePlace", "海边")

  @Test
  fun curatedCopyKeepsTitleThenLineAcrossOriginalPhotoAndGalleryFallbacks() {
    val line = "鞋尖还留着海边的沙。"
    for (style in listOf("vertical", "handwriting", "serif", "playful")) {
      val json = posterItemJson(style, "潮声", line)
      val poster = parsePlaylistItem("", json)
      assertTrue(poster.posterImageUrl.isNotEmpty())
      assertEquals("潮声\n$line", poster.posterText)
      json.remove("posterImageUrl")
      val item = parsePlaylistItem("", json)
      assertEquals("二〇二〇年春", item.playbackDate)
      assertEquals("海边", item.playbackPlace)
      val copy = albumReferencePreviewCopy(item.playbackCopy())
      assertEquals("潮声", copy.title)
      assertEquals("潮声\n\n$line", copy.readingText)
      assertEquals(line, albumReadingSequence(copy).segments.single().text)
    }
  }

  @Test
  fun untitledStyledLineSurvivesPosterAndOriginalPhotoPlayback() {
    val line = "刚把鞋里的沙倒掉，又跑回了海边。"
    for (style in listOf("handwriting", "vertical", "serif")) {
      val json = posterItemJson(style, "", line)
      val poster = parsePlaylistItem("", json)
      assertTrue(poster.posterImageUrl.isNotEmpty())
      assertEquals(style, poster.posterCopy?.style)
      assertEquals(line, poster.posterText)
      json.remove("posterImageUrl")
      val original = parsePlaylistItem("", json)
      assertFalse(original.silent)
      assertEquals("", original.captionTitle)
      val copy = albumReferencePreviewCopy(original.playbackCopy())
      assertEquals("", copy.title)
      assertEquals(line, copy.readingText)
      assertEquals(line, albumReadingSequence(copy).segments.single().text)
    }
  }

  @Test
  fun untitledPostersStillRequireValidStyleAndMatchingUnlockedComment() {
    val line = "鞋尖还留着海边的沙。"
    val locked = posterItemJson("vertical", "", line)
    locked.getJSONObject("ai").put("locked", true)
    val edited = posterItemJson("handwriting", "", line)
    edited.getJSONObject("ai").put("comment", "我自己写的旁白。")
    for (json in listOf(locked, edited, posterItemJson("playful", "", line),
        posterItemJson("serif", "", " "), posterItemJson("vertical", " ", line))) {
      val item = parsePlaylistItem("", json)
      assertNull(item.posterCopy)
      assertEquals("", item.posterImageUrl)
    }
    assertEquals("我自己写的旁白。", parsePlaylistItem("", edited).playbackCopy().readingText)
  }

  @Test
  fun plainAndSilentNeverInventATitleOrReviveLegacyNarration() {
    val line = "鞋尖还留着海边的沙。"
    val plain = parsePlaylistItem("", posterItemJson("plain", "", line))
    assertEquals("", plain.captionTitle)
    assertEquals(line, plain.playbackCopy().readingText)
    assertFalse(plain.silent)
    val json = posterItemJson("silent", "", "").put("narrationVariants", JSONArray("""[
      {"sceneDescription":"旧画面","handwrittenThought":"旧标题","lyricalClosure":"旧尾句"}
    ]"""))
    val silent = parsePlaylistItem("", json)
    assertTrue(silent.silent)
    assertTrue(silent.posterImageUrl.isNotBlank())
    assertEquals("", silent.captionTitle)
    assertEquals("", silent.playbackCopy().readingText)
    assertEquals("", silent.playbackDate)
    assertEquals("", silent.playbackPlace)
    json.put("posterText", "过期的有字海报")
    assertEquals("", parsePlaylistItem("", json).posterImageUrl)
  }

  @Test
  fun staleOrLockedPosterCannotDisplaceSavedComment() {
    val json = posterItemJson("serif", "潮声", "鞋尖还留着海边的沙。")
    val ai = json.getJSONObject("ai")
    ai.put("locked", true)
    val locked = parsePlaylistItem("", json)
    assertNull(locked.posterCopy)
    assertEquals("", locked.posterImageUrl)
    assertEquals(locked.aiComment, locked.playbackCopy().readingText)
    ai.put("locked", false).put("comment", "我手动保留的文字")
    val edited = parsePlaylistItem("", json)
    assertNull(edited.posterCopy)
    assertEquals("", edited.posterImageUrl)
    assertEquals("我手动保留的文字", edited.playbackCopy().readingText)
  }

  @Test
  fun signedPosterBelongsToThisPhotoAndKeepsTheOriginalForFallback() {
    val path = "/api/photos/p-1/poster/${"a".repeat(64)}.jpg?expires=123&signature=xyz"
    val json = JSONObject().put("photoId", "p-1").put("imageUrl", "/api/photos/p-1/file")
      .put("posterText", "泡泡一碰，就碎了").put("posterImageUrl", path)
    fun item() = parsePlaylistItem("https://example.test/api", json)
    assertEquals("https://example.test$path", item().posterImageUrl)
    assertEquals("泡泡一碰，就碎了", item().posterText)
    assertEquals("", item().aiImageUrl)
    val original = item()
    assertFalse(original.posterChanged(original.copy(posterImageUrl = original.posterImageUrl.replace("123", "456"))))
    assertTrue(original.posterChanged(original.copy(posterImageUrl = original.posterImageUrl.replace("a".repeat(64), "b".repeat(64)))))
    assertTrue(original.posterChanged(original.copy(posterText = "新旁白")))
    val noPoster = original.copy(posterImageUrl = "", posterText = "")
    assertTrue(original.posterChanged(noPoster))
    assertTrue(noPoster.posterChanged(original))
    for (bad in listOf(JSONObject.NULL, "", "https://other.test$path", path.replace("p-1", "p-2"), path.replace("poster/", "poster/../"))) {
      json.put("posterImageUrl", bad)
      assertTrue(item().posterImageUrl.isEmpty())
      assertTrue(item().posterText.isEmpty())
      assertEquals("https://example.test/api/photos/p-1/file", item().originalImageUrl)
    }
  }

  @Test
  fun originalPhotoUsesTheExistingSignedAssetInsteadOfTheOldPrecompositedTvFrame() {
    val item = parsePlaylistItem("https://example.test/api", JSONObject()
      .put("imageUrl", "/api/photos/p/file?variant=original&signature=test")
      .put("displayImageUrl", "/api/photos/p/file?variant=display"))
    assertTrue(item.originalImageUrl.contains("variant=original&signature=test"))
    assertTrue(item.displayImageUrl.contains("variant=display"))
    val legacy = parsePlaylistItem("", JSONObject().put("displayImageUrl", "https://example.test/old.jpg"))
    assertEquals(legacy.displayImageUrl, legacy.originalImageUrl)
  }

  @Test
  fun mixedSourcePhotosKeepTheAuthorizedPlaybackAlbumIdentityAndOrder() {
    val sources = listOf("source-a", "source-b", "source-a").mapIndexed { index, source ->
      parsePlaylistItem("", JSONObject().put("photoId", "photo-$index").put("albumId", source))
    }
    val album = TvAlbum("play-collection", "", "", sources, 3, 0, "家人的回忆", "")
    val projected = album.playbackItems()
    assertEquals(listOf("photo-0", "photo-1", "photo-2"), projected.map { it.photoId })
    assertTrue(projected.all { it.albumId == album.albumId && it.albumName == album.title })
    assertEquals("source-b", sources[1].albumId)
    val session = AlbumPlaybackSession()
    val ids = projected.map { it.photoId }.toSet()
    session.select(projected[0], 1, ids)
    session.markReady(session.currentIdentity!!, projected.drop(1), ids)
    assertEquals(2, session.neighbors.size)
    assertTrue(session.retainAuthorized(album.albumId, ids - "photo-1"))
    assertEquals(listOf("photo-2"), session.neighbors.map { it.photoId })
  }

  @Test
  fun playbackPreferencesDefaultToAutomaticFourteenSecondPlayback() {
    assertEquals(TvPlaybackPreferences(), readPlaybackPreferences(emptyPreferences()))
  }

  @Test
  fun playbackPreferencesRoundTripWithoutReplacingLoginSettings() {
    AlbumPlaybackMode.entries.forEach { mode ->
      (0..9).forEach { theme ->
        val preferences = mutablePreferencesOf(stringPreferencesKey("server_url") to "unchanged-server")
        val selected = TvPlaybackPreferences(mode, theme, reducedMotion = true, intervalMillis = 90_000)
        writePlaybackPreferences(preferences, selected)
        assertEquals(selected, readPlaybackPreferences(preferences))
        assertEquals("unchanged-server", preferences[stringPreferencesKey("server_url")])
      }
    }
  }

  @Test
  fun playbackPreferencesRejectUnknownModesAndThemesAndUpgradeOldIntervals() {
    val preferences = mutablePreferencesOf(
      stringPreferencesKey("playback_mode") to "future-mode",
      intPreferencesKey("playback_theme") to 10,
      booleanPreferencesKey("reduced_motion") to true,
      longPreferencesKey("playback_interval_ms") to 12_000L,
    )
    assertEquals(TvPlaybackPreferences(reducedMotion = true), readPlaybackPreferences(preferences))
    writePlaybackPreferences(preferences, TvPlaybackPreferences(themeId = -1, intervalMillis = -1))
    assertEquals(TvPlaybackPreferences(), readPlaybackPreferences(preferences))
  }

  @Test
  fun savingPlaybackChangesStartsANewVisitForTheCurrentPhoto() {
    val current = TvPlaybackPreferences()
    val changes = listOf(
      current.copy(mode = AlbumPlaybackMode.SlowPan),
      current.copy(mode = AlbumPlaybackMode.Gallery),
      current.copy(mode = AlbumPlaybackMode.Split),
      current.copy(themeId = 9),
      current.copy(reducedMotion = true),
      current.copy(intervalMillis = 30_000),
    )
    changes.forEach { selected ->
      val item = testPlaylistItem("album", "Album", "one")
      val authorized = setOf(item.photoId)
      val session = AlbumPlaybackSession()
      session.select(item, 8, authorized)
      val cachedIdentity = session.currentIdentity!!
      session.markReady(cachedIdentity, emptyList(), authorized)
      session.tick(cachedIdentity, 1000, false, true)
      session.tick(cachedIdentity, 2500, false, true)
      session.suspendClock()

      val stored = mutablePreferencesOf()
      writePlaybackPreferences(stored, selected)
      val saved = readPlaybackPreferences(stored)
      val nextVisit = playbackVisitAfterSavingPreferences(8, current, saved)
      assertEquals(item, session.select(item, nextVisit, authorized))
      assertNotEquals(cachedIdentity, session.currentIdentity)
      assertFalse(session.ready)
      assertEquals(0L, session.elapsedMillis)
      assertFalse(session.markReady(cachedIdentity, emptyList(), authorized))
    }
  }

  @Test
  fun savingUnchangedPlaybackPreferencesKeepsTheCurrentVisit() {
    val current = TvPlaybackPreferences(AlbumPlaybackMode.Gallery, themeId = 4)
    val stored = mutablePreferencesOf()
    writePlaybackPreferences(stored, current)
    assertEquals(8L, playbackVisitAfterSavingPreferences(8, current, readPlaybackPreferences(stored)))
  }

  @Test
  fun compositionHintsKeepValidPhotoCoordinatesWithoutClamping() {
    val hint = parseCompositionHint(JSONObject("""{
      "textRegions":[{"x":0.05,"y":0.7,"w":0.7,"h":0.25}],
      "protectedRegions":[{"x":0.7,"y":0.05,"w":0.25,"h":0.6}]
    }"""))!!
    assertEquals(TvSafeArea(.05f, .7f, .7f, .25f), hint.textRegions.single())
    assertEquals(TvSafeArea(.7f, .05f, .25f, .6f), hint.protectedRegions.single())
  }

  @Test
  fun compositionHintsRejectInvalidOrMissingRegions() {
    listOf(
      """{"x":-0.1,"y":0,"w":0.5,"h":0.5}""",
      """{"x":0.9,"y":0,"w":0.2,"h":0.5}""",
      """{"x":0,"y":0.9,"w":0.2,"h":0.5}""",
      """{"x":0,"y":0,"w":0,"h":0.5}""",
      """{"x":"NaN","y":0,"w":0.5,"h":0.5}""",
      """{"x":0,"y":0,"h":0.5}""",
    ).forEach { region ->
      assertNull(parseCompositionHint(JSONObject().put("textRegions", JSONArray().put(JSONObject(region)))))
    }
    assertNull(parseCompositionHint(null))
    assertNull(parseCompositionHint(JSONObject()))
  }

  @Test
  fun compositionHintsHaveBoundedRegionCountsAndReachPlaylistProjection() {
    val regions = JSONArray()
    repeat(12) { regions.put(JSONObject("""{"x":0,"y":0,"w":0.2,"h":0.2}""")) }
    val raw = JSONObject().put("textRegions", regions).put("protectedRegions", regions)
    val item = parsePlaylistItem("https://example.test/api", JSONObject()
      .put("photoId", "with-hints")
      .put("display", JSONObject().put("compositionHint", raw)))
    assertEquals(3, item.compositionHint?.textRegions?.size)
    assertEquals(8, item.compositionHint?.protectedRegions?.size)
    assertNull(parsePlaylistItem("https://example.test/api", JSONObject().put("photoId", "legacy")).compositionHint)
  }

  @Test
  fun playlistRefreshKeepsPhotoIdentityAcrossReordering() {
    val one = testPlaylistItem("album", "Album", "one")
    val two = testPlaylistItem("album", "Album", "two")
    assertEquals(1, refreshedPhotoIndex(listOf(two, one), "one"))
    assertEquals(0, refreshedPhotoIndex(listOf(two), "one"))
    assertEquals(0, refreshedPhotoIndex(emptyList(), "one"))
  }

  @Test
  fun parseAlbumListKeepsBackendAlbumIdentity() {
    val json = JSONObject(
      """
      {
        "albums": [
          {
            "albumId": "family-travel",
            "title": "家庭旅行",
            "description": "旅途中的光、风和笑声",
            "coverImageUrl": "/api/photos/p_001/display",
            "thumbnailUrl": "/api/photos/p_001/thumb",
            "photoCount": 8,
            "updatedAt": "2024-05-20"
          }
        ],
        "total": 1
      }
      """.trimIndent(),
    )

    val albums = parseAlbumListJson(json)

    assertEquals(1, albums.size)
    assertEquals("family-travel", albums[0].albumId)
    assertEquals("家庭旅行", albums[0].title)
    assertEquals("/api/photos/p_001/display", albums[0].coverUrl)
    assertEquals(8, albums[0].photoCount)
    assertEquals(emptyList<TvPlaylistItem>(), albums[0].items)
  }

  @Test
  fun parseAlbumDetailKeepsItemsForPlayback() {
    val json = JSONObject(
      """
      {
        "albumId": "weekend-daily",
        "title": "周末日常",
        "description": "厨房、阳台和午后的光",
        "coverImageUrl": "/api/photos/p_002/display",
        "thumbnailUrl": "/api/photos/p_002/thumb",
        "photoCount": 1,
        "updatedAt": "2024-01-13",
        "items": [
          {
            "albumId": "weekend-daily",
            "albumName": "周末日常",
            "photoId": "p_002",
            "displayImageUrl": "/api/photos/p_002/display",
            "durationMs": 12000,
            "takenAt": "2024-01-13",
            "location": "家",
            "caption": {
              "title": "午后的光",
              "text": "那天的风很轻。"
            }
          }
        ]
      }
      """.trimIndent(),
    )

    val album = parseAlbumDetailJson(json)

    assertEquals("weekend-daily", album.albumId)
    assertEquals("周末日常", album.title)
    assertEquals(1, album.items.size)
    assertEquals("p_002", album.items[0].photoId)
    assertEquals("weekend-daily", album.items[0].albumId)
  }

  @Test
  fun parsePlaylistItemKeepsAiDisplayContract() {
    val json = JSONObject(
      """
      {
        "albumId": "daily-ten",
        "albumName": "每日十图",
        "photoId": "p_ai_001",
        "displayImageUrl": "/api/photos/p_ai_001/display",
        "durationMs": 14000,
        "takenAt": "2025-05-02",
        "location": "客厅",
        "caption": {
          "title": "窗边的笑",
          "text": "那一刻的光和笑容都刚刚好。"
        },
        "ai": {
          "score": 93,
          "scoreStatus": "completed",
          "comment": "那一刻的光和笑容都刚刚好。",
          "commentStatus": "completed",
          "tags": ["人物", "开心"],
          "locked": true
        },
        "display": {
          "templateId": "classic-memory-v1",
          "layoutTemplateId": "bottom_gradient",
          "animationTemplateId": "cinematic_soft",
          "captionStyle": "warm_memory",
          "tvImageUrl": "/api/derivatives/p_ai_001/tv_4k.webp",
          "aiImageUrl": "/api/derivatives/p_ai_001/ai_720.webp",
          "textColor": "#000000",
          "fontStyle": "serif",
          "fontWeight": "light"
        },
        "layout": {
          "position": "right_bottom",
          "safeArea": { "x": 0.58, "y": 0.70, "w": 0.34, "h": 0.18 }
        }
      }
      """.trimIndent(),
    )

    val item = parsePlaylistItem("http://127.0.0.1:3999/api", json)

    assertEquals("p_ai_001", item.photoId)
    assertEquals(93, item.aiScore)
    assertEquals("completed", item.aiScoreStatus)
    assertEquals("completed", item.aiCommentStatus)
    assertEquals(listOf("人物", "开心"), item.aiTags)
    assertEquals(true, item.aiLocked)
    assertEquals("classic-memory-v1", item.displayTemplateId)
    assertEquals("bottom_gradient", item.layoutTemplateId)
    assertEquals("cinematic_soft", item.animationTemplateId)
    assertEquals("warm_memory", item.captionStyle)
    assertEquals("http://127.0.0.1:3999/api/photos/p_ai_001/display", item.displayImageUrl)
    assertEquals("http://127.0.0.1:3999/api/derivatives/p_ai_001/tv_4k.webp", item.backgroundImageUrl)
    assertEquals("http://127.0.0.1:3999/api/derivatives/p_ai_001/ai_720.webp", item.aiImageUrl)
    assertEquals("#000000", item.textColor)
    assertEquals("serif", item.fontStyle)
    assertEquals("light", item.fontWeight)
    assertEquals("right_bottom", item.layoutPosition)
    assertEquals(0.58f, item.safeArea.x)
    assertEquals(0.70f, item.safeArea.y)
    assertEquals(0.34f, item.safeArea.w)
    assertEquals(0.18f, item.safeArea.h)
  }

  @Test
  fun parsePlaylistItemKeepsThreePartNarrationVariants() {
    val item = parsePlaylistItem(
      "http://127.0.0.1:3999/api",
      JSONObject(
        """
        {
          "photoId": "p_narration",
          "albumId": "album_1",
          "albumName": "家庭回忆",
          "displayImageUrl": "/api/photos/p_narration/display",
          "durationMs": 12000,
          "caption": {"text": "兼容旁白", "title": "测试照片", "style": "warm"},
          "narrationVariants": [
            {
              "sceneDescription": "小手翻开彩色绘本",
              "handwrittenThought": "那天读过的故事，还在慢慢长大",
              "lyricalClosure": "午后的光没有走远"
            },
            {
              "sceneDescription": "粉色床单映着日光",
              "handwrittenThought": "我们把寻常一天，认真收进心里",
              "lyricalClosure": "后来想起仍很安静"
            }
          ]
        }
        """.trimIndent(),
      ),
    )

    assertEquals(2, item.narrationVariants.size)
    assertEquals("小手翻开彩色绘本", item.narrationVariants.first().sceneDescription)
    assertEquals("那天读过的故事，还在慢慢长大", item.narrationVariants.first().handwrittenThought)
    assertEquals("午后的光没有走远", item.narrationVariants.first().lyricalClosure)
  }

  @Test
  fun parsePlaylistItemKeepsMediaOrientationAndTopMeta() {
    val item = parsePlaylistItem(
      "http://127.0.0.1:3999/api",
      JSONObject(
        """
        {
          "photoId": "p_portrait",
          "albumId": "album_1",
          "albumName": "竖图测试",
          "displayImageUrl": "/api/photos/p_portrait/display",
          "durationMs": 12000,
          "caption": {"text": "竖图旁白", "title": "竖版照片", "style": "warm"},
          "media": {"width": 1080, "height": 1920, "orientation": "portrait"},
          "topMeta": {"time": "14:36", "location": "草原腹地", "weather": "Sunny / Clear"}
        }
        """.trimIndent(),
      ),
    )

    assertEquals(1080, item.mediaWidth)
    assertEquals(1920, item.mediaHeight)
    assertEquals("portrait", item.mediaOrientation)
    assertEquals("14:36 / 草原腹地 / Sunny / Clear", item.topMetaLine)
    assertEquals(true, item.isPortrait)
  }

  @Test
  fun loginDeviceReturnsFailureForMalformedServerUrlInsteadOfThrowing() = runBlocking {
    val result = loginDevice(
      serverUrl = "http://127.0.0.1:3999http://127.0.0.1:3999",
      username = "admin",
      password = "admin123",
      httpClient = OkHttpClient(),
    )

    assertFalse(result.ok)
  }

  @Test
  fun normalizeApiBaseKeepsLoopbackHostForAdbReverse() {
    assertEquals("http://localhost:3999/api", normalizeApiBase("http://localhost:3999"))
    assertEquals("http://127.0.0.1:3999/api", normalizeApiBase("http://127.0.0.1:3999/api"))
  }

  @Test
  fun defaultServerUrlUsesBuildConfigFallback() {
    // Read the built field independently of any constant inlined into the test.
    val configured = BuildConfig::class.java.getField("WRJDYK_TV_DEFAULT_SERVER_URL").get(null) as String
    assertEquals(configured.ifBlank { "http://192.168.10.166:3999" }, defaultServerUrl())
  }

  @Test
  fun savedLoopbackServerUrlUsesLanBuildDefault() {
    assertEquals(
      "http://192.168.10.188:3999",
      preferredServerUrl(
        storedServerUrl = "http://localhost:3999",
        buildDefaultServerUrl = "http://192.168.10.188:3999",
      ),
    )
    assertEquals(
      "http://192.168.10.188:3999",
      preferredServerUrl(
        storedServerUrl = "http://127.0.0.1:3999",
        buildDefaultServerUrl = "http://192.168.10.188:3999",
      ),
    )
    assertEquals(
      "http://192.168.10.188:3999",
      preferredServerUrl(
        storedServerUrl = "http://192.168.10.188:3100",
        buildDefaultServerUrl = "http://192.168.10.188:3999",
      ),
    )
    assertEquals(
      "http://192.168.10.188:3999",
      preferredServerUrl(
        storedServerUrl = "http://192.168.10.188:3101",
        buildDefaultServerUrl = "http://192.168.10.188:3999",
      ),
    )
    assertEquals(
      "http://192.168.10.55:3999",
      preferredServerUrl(
        storedServerUrl = "http://192.168.10.55:3999",
        buildDefaultServerUrl = "http://192.168.10.188:3999",
      ),
    )
  }

  @Test
  fun savedTokenAloneDoesNotBypassCredentialLogin() {
    assertFalse(
      shouldAttemptStoredCredentialAutoLogin(
        serverUrl = "http://192.168.10.166:3999",
        username = "admin",
        password = "",
        autoLoginEnabled = true,
      ),
    )
  }

  @Test
  fun storedCredentialsAutoLoginOnlyWhenUserEnabledIt() {
    assertTrue(
      shouldAttemptStoredCredentialAutoLogin(
        serverUrl = "http://192.168.10.166:3999",
        username = "admin",
        password = "admin123",
        autoLoginEnabled = true,
      ),
    )
    assertFalse(
      shouldAttemptStoredCredentialAutoLogin(
        serverUrl = "http://192.168.10.166:3999",
        username = "admin",
        password = "admin123",
        autoLoginEnabled = false,
      ),
    )
  }

  @Test
  fun loginFlowStartsTheFirstPlayableAlbum() {
    val albums = listOf(
      TvAlbum(
        albumId = "empty",
        coverUrl = "",
        description = "",
        items = emptyList(),
        photoCount = 0,
        sceneCount = 0,
        title = "空相册",
        updatedAt = "",
      ),
      TvAlbum(
        albumId = "ready",
        coverUrl = "",
        description = "",
        items = listOf(
          testPlaylistItem(
            albumId = "ready",
            albumName = "可播放",
            photoId = "p1",
          ),
        ),
        photoCount = 1,
        sceneCount = 1,
        title = "可播放",
        updatedAt = "",
      ),
    )

    assertEquals(1, firstPlayableAlbumIndex(albums))
    val summaries = albums.map { it.copy(items = emptyList()) }
    assertEquals(1, firstPlayableAlbumIndex(summaries))
    assertEquals(-1, firstPlayableAlbumIndex(summaries.take(1)))
  }

  @Test
  fun parseFeiniuAlbumKeepsAbsoluteMediaUrlsForTvPlayback() {
    val json = JSONObject(
      """
      {
        "albumId": "feiniu-100",
        "title": "飞牛相册",
        "description": "来自飞牛相册源",
        "coverImageUrl": "http://192.168.10.166:60000/media/cover.jpg",
        "photoCount": 1,
        "updatedAt": "2026-06-06",
        "items": [
          {
            "albumId": "feiniu-100",
            "albumName": "飞牛相册",
            "photoId": "feiniu-photo-1",
            "displayImageUrl": "http://192.168.10.166:60000/media/photo.jpg",
            "durationMs": 12000,
            "takenAt": "2026-06-06",
            "location": "NAS",
            "caption": {
              "title": "飞牛照片",
              "text": "直链媒体 URL"
            }
          }
        ]
      }
      """.trimIndent(),
    )

    val album = parseAlbumDetailJson(json, "http://127.0.0.1:3999/api")

    assertEquals("http://192.168.10.166:60000/media/cover.jpg", album.coverUrl)
    assertEquals("http://192.168.10.166:60000/media/photo.jpg", album.items[0].displayImageUrl)
  }

  @Test
  fun emptyStateCopySeparatesAlbumListAndPlaylistCases() {
    val emptyAlbumsCopy = emptyStateCopy(TvEmptyStateKind.Albums)
    val emptyPlaylistCopy = emptyStateCopy(TvEmptyStateKind.Playlist)

    assertEquals("暂无可用相册", emptyAlbumsCopy.title)
    assertTrue(emptyAlbumsCopy.description.contains("设备中心"))
    assertEquals("播放列表为空", emptyPlaylistCopy.title)
    assertTrue(emptyPlaylistCopy.description.contains("播放条件"))
  }

  @Test
  fun primaryTvSurfacesExposeTouchActivation() {
    assertEquals(true, isTouchActivationEnabled(TvTouchTarget.AlbumCard))
    assertEquals(true, isTouchActivationEnabled(TvTouchTarget.AlbumDetail))
    assertEquals(true, isTouchActivationEnabled(TvTouchTarget.Player))
    assertEquals(true, isTouchActivationEnabled(TvTouchTarget.QueueCard))
    assertEquals(true, isTouchActivationEnabled(TvTouchTarget.EmptyState))
    assertEquals(true, isTouchActivationEnabled(TvTouchTarget.ScanDone))
    assertEquals(true, isTouchActivationEnabled(TvTouchTarget.LoginInput))
    assertEquals(true, isTouchActivationEnabled(TvTouchTarget.LoginButton))
  }

  @Test
  fun loginFocusMovementUsesKeyDownAndActivationUsesKeyUp() {
    assertTrue(shouldHandleTvFocusMove(KeyEventType.KeyDown))
    assertFalse(shouldHandleTvFocusMove(KeyEventType.KeyUp))
    assertFalse(shouldHandleTvActivation(KeyEventType.KeyDown))
    assertTrue(shouldHandleTvActivation(KeyEventType.KeyUp))
  }
}

private fun testPlaylistItem(albumId: String, albumName: String, photoId: String): TvPlaylistItem =
  TvPlaylistItem(
    aiComment = "",
    aiCommentStatus = "",
    aiLocked = false,
    aiScore = null,
    aiScoreStatus = "",
    aiTags = emptyList(),
    albumId = albumId,
    albumName = albumName,
    animationTemplateId = "",
    captionStyle = "",
    captionText = "",
    captionTitle = "照片",
    displayTemplateId = "",
    displayImageUrl = "/api/photos/$photoId/display",
    durationMs = 12000,
    aiImageUrl = "",
    fontStyle = "",
    fontWeight = "",
    layoutTemplateId = "",
    layoutPosition = "",
    location = "",
    mediaHeight = 1920,
    mediaOrientation = "portrait",
    mediaWidth = 1080,
    narrationVariants = emptyList(),
    photoId = photoId,
    safeArea = TvSafeArea(0f, 0f, 1f, 1f),
    takenAt = "",
    textColor = "",
    topMetaLocation = "",
    topMetaTime = "",
    topMetaWeather = "",
  )
