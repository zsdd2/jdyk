package com.wangrizhongxian.tv

internal data class AlbumSceneIdentity(val albumId: String, val photoId: String, val nonce: Long)

internal class AlbumPlaybackSession {
  var currentIdentity: AlbumSceneIdentity? = null
    private set
  var snapshot: TvPlaylistItem? = null
    private set
  var neighbors: List<TvPlaylistItem> = emptyList()
    private set
  var ready: Boolean = false
    private set
  var elapsedMillis: Long = 0
    private set
  private var lastTickMillis: Long? = null

  fun select(item: TvPlaylistItem, nonce: Long, authorizedPhotoIds: Set<String>): TvPlaylistItem? {
    val identity = AlbumSceneIdentity(item.albumId, item.photoId, nonce)
    if (currentIdentity != identity) {
      clear()
      currentIdentity = identity
      snapshot = item.takeIf { it.photoId in authorizedPhotoIds }?.frozenCopy()
    }
    retainAuthorized(item.albumId, authorizedPhotoIds)
    return snapshot
  }

  fun markReady(
    identity: AlbumSceneIdentity,
    readyNeighbors: List<TvPlaylistItem>,
    authorizedPhotoIds: Set<String>,
    replaceReadyLayout: Boolean = false,
  ): Boolean {
    if (identity != currentIdentity || !retainAuthorized(identity.albumId, authorizedPhotoIds) || (ready && !replaceReadyLayout)) return false
    if (replaceReadyLayout) {
      elapsedMillis = 0
      suspendClock()
    }
    neighbors = readyNeighbors.asSequence()
      .filter { it.albumId == identity.albumId && it.photoId != identity.photoId && it.photoId in authorizedPhotoIds }
      .distinctBy { it.photoId }
      .take(2)
      .map { it.frozenCopy() }
      .toList()
    ready = true
    return true
  }

  fun retainAuthorized(albumId: String, authorizedPhotoIds: Set<String>): Boolean {
    if (currentIdentity?.albumId != albumId) return false
    if (snapshot?.photoId !in authorizedPhotoIds) {
      snapshot = null
      neighbors = emptyList()
      ready = false
      suspendClock()
      return false
    }
    neighbors = neighbors.filter { it.photoId in authorizedPhotoIds }
    return true
  }

  fun tick(identity: AlbumSceneIdentity, nowMillis: Long, paused: Boolean, foreground: Boolean): Long {
    if (identity != currentIdentity) return elapsedMillis
    if (!ready || snapshot == null || paused || !foreground) {
      suspendClock()
      return elapsedMillis
    }
    val previous = lastTickMillis
    if (previous != null && nowMillis > previous) elapsedMillis += nowMillis - previous
    lastTickMillis = if (previous == null) nowMillis else maxOf(previous, nowMillis)
    return elapsedMillis
  }

  // Call on host/menu disposal too: no ticks arrive while the renderer is absent.
  fun suspendClock() {
    lastTickMillis = null
  }

  fun clear() {
    currentIdentity = null
    snapshot = null
    neighbors = emptyList()
    ready = false
    elapsedMillis = 0
    suspendClock()
  }
}

private fun TvPlaylistItem.frozenCopy(): TvPlaylistItem = copy(
  aiTags = aiTags.toList(),
  narrationVariants = narrationVariants.toList(),
  compositionHint = compositionHint?.copy(
    textRegions = compositionHint.textRegions.toList(),
    protectedRegions = compositionHint.protectedRegions.toList(),
  ),
)
