package com.jeiel85.tailkeeper.service

import android.content.ComponentName
import android.content.Context
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.jeiel85.tailkeeper.KeeperApp
import com.jeiel85.tailkeeper.Words
import com.jeiel85.tailkeeper.core.Face

/** 빠른 설정 타일. 누르면 1시간 끄거나 다시 켠다. */
class KeeperTile : TileService() {
  private val store get() = (application as KeeperApp).store

  override fun onStartListening() {
    val face = store.status.value.face
    qsTile?.apply {
      state = if (face == null || face == Face.PAUSED) Tile.STATE_INACTIVE else Tile.STATE_ACTIVE
      subtitle = Words.title(face)
      updateTile()
    }
  }

  override fun onClick() {
    store.watching = true
    val face = store.status.value.face
    KeeperService.start(this, if (face == null || face == Face.PAUSED) KeeperService.RESUME else KeeperService.REST)
  }

  companion object {
    fun refresh(context: Context) = requestListeningState(context, ComponentName(context, KeeperTile::class.java))
  }
}
