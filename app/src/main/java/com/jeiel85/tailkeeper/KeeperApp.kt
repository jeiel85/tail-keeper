package com.jeiel85.tailkeeper

import android.app.Application
import com.jeiel85.tailkeeper.service.Notices

class KeeperApp : Application() {
  lateinit var store: Store
    private set

  override fun onCreate() {
    super.onCreate()
    store = Store(this)
    Notices.createChannels(this)
  }
}
