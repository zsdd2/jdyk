package com.wangrizhongxian.tv

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AlbumPlayerControlsTest {
  @Test
  fun remotePressAndReleaseAreConsumedButActivateOnlyOnce() {
    val controls = AlbumPlayerControls(hasPosters = true)
    val activated = mutableListOf<AlbumControl>()

    assertTrue(controls.handleKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, released = false, failed = false, activate = activated::add))
    assertTrue(controls.handleKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, released = true, failed = false, activate = activated::add))

    assertEquals(listOf(AlbumControl.Toggle), activated)
  }

  @Test
  fun failedPhotoCenterKeyRetriesInsteadOfTogglingPlayback() {
    val controls = AlbumPlayerControls(hasPosters = true)
    val activated = mutableListOf<AlbumControl>()

    controls.handleKey(KeyEvent.KEYCODE_DPAD_CENTER, released = false, failed = true, activate = activated::add)
    controls.handleKey(KeyEvent.KEYCODE_DPAD_CENTER, released = true, failed = true, activate = activated::add)

    assertEquals(listOf(AlbumControl.Retry), activated)
  }

  @Test
  fun returningFromMenuRestoresThePreviouslyFocusedPlaybackMode() {
    val controls = AlbumPlayerControls(hasPosters = true)
    val activated = mutableListOf<AlbumControl>()
    controls.showBar(AlbumPlaybackMode.Gallery)
    controls.showMenu()

    controls.handleKey(KeyEvent.KEYCODE_BACK, released = true, failed = false, activate = activated::add)

    assertFalse(controls.menuOpen)
    assertTrue(controls.barVisible)
    assertEquals(AlbumControl.Gallery, controls.bar[controls.barIndex])
    controls.handleKey(KeyEvent.KEYCODE_DPAD_CENTER, released = true, failed = false, activate = activated::add)
    assertEquals(listOf(AlbumControl.Gallery), activated)
  }

  @Test
  fun leftAndRightKeysDoNotSwitchPhotosThroughAnOpenMenu() {
    val controls = AlbumPlayerControls(hasPosters = true)
    val activated = mutableListOf<AlbumControl>()
    controls.showMenu()

    assertTrue(controls.handleKey(KeyEvent.KEYCODE_DPAD_LEFT, released = true, failed = false, activate = activated::add))
    assertTrue(controls.handleKey(KeyEvent.KEYCODE_DPAD_RIGHT, released = true, failed = false, activate = activated::add))

    assertTrue(controls.menuOpen)
    assertEquals(0, controls.menuIndex)
    assertTrue(activated.isEmpty())
  }

  @Test
  fun modeRequestCanRestoreTheBarAndAlbumsWithoutPostersRemainControllable() {
    val controls = AlbumPlayerControls(hasPosters = false)
    val activated = mutableListOf<AlbumControl>()

    assertTrue(AlbumControl.Poster in controls.bar)
    assertTrue(AlbumControl.StaticPoster in controls.bar)
    assertTrue(AlbumControl.StaticOriginal in controls.bar)
    controls.handleKey(KeyEvent.KEYCODE_DPAD_DOWN, released = true, failed = false) { control ->
      activated += control
      if (control == AlbumControl.Modes) controls.showBar(AlbumPlaybackMode.Gallery)
    }

    assertEquals(listOf(AlbumControl.Modes), activated)
    assertTrue(controls.barVisible)
    assertEquals(AlbumControl.Gallery, controls.bar[controls.barIndex])

    controls.showBar(AlbumPlaybackMode.Auto)
    assertEquals(AlbumControl.Poster, controls.bar[controls.barIndex])
  }

  @Test
  fun firstPosterArrivingKeepsTheOpenMenuAndUnderlyingMenuButtonFocused() {
    val controls = AlbumPlayerControls(hasPosters = false)
    controls.showBar(AlbumPlaybackMode.Split)
    controls.select(AlbumControl.Menu)
    controls.showMenu()
    controls.handleKey(KeyEvent.KEYCODE_DPAD_DOWN, released = true, failed = false) {}

    controls.updatePosters(hasPosters = true)

    assertTrue(controls.menuOpen)
    assertEquals(AlbumControl.Settings, controls.menu[controls.menuIndex])
    assertTrue(AlbumControl.Poster in controls.bar)
    controls.dismiss()
    assertTrue(controls.barVisible)
    assertEquals(AlbumControl.Menu, controls.bar[controls.barIndex])
  }

  @Test
  fun lastPosterDisappearingKeepsTheBarOpenAndPreservesAutomaticMode() {
    val controls = AlbumPlayerControls(hasPosters = true)
    controls.showBar(AlbumPlaybackMode.Auto)
    val activated = mutableListOf<AlbumControl>()

    controls.updatePosters(hasPosters = false)
    controls.handleKey(KeyEvent.KEYCODE_DPAD_CENTER, released = true, failed = false, activate = activated::add)

    assertTrue(controls.barVisible)
    assertTrue(AlbumControl.Poster in controls.bar)
    assertEquals(listOf(AlbumControl.Poster), activated)
  }

  @Test
  fun everyPictureModeRemainsAvailableAndFocusableWithoutPosters() {
    val controls = AlbumPlayerControls(hasPosters = false)
    assertEquals(AlbumPlaybackMode.entries.toSet(), controls.bar.mapNotNull { it.mode }.toSet())
    AlbumPlaybackMode.entries.forEach { mode ->
      controls.showBar(mode)
      assertEquals(mode, controls.bar[controls.barIndex].mode)
    }
  }

  @Test
  fun staticPosterSelectionSurvivesPosterAvailabilityChanges() {
    val controls = AlbumPlayerControls(hasPosters = false)
    controls.showBar(AlbumPlaybackMode.StaticPoster)
    controls.updatePosters(true)
    controls.updatePosters(false)
    val activated = mutableListOf<AlbumControl>()
    controls.handleKey(KeyEvent.KEYCODE_DPAD_CENTER, released = true, failed = false, activate = activated::add)
    assertEquals(listOf(AlbumControl.StaticPoster), activated)
  }
}
