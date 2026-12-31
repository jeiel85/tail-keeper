package com.jeiel85.tailkeeper.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.jeiel85.tailkeeper.KeeperApp

/** 재부팅하거나 앱을 업데이트한 뒤 다시 지켜본다. */
class StartReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
    if ((context.applicationContext as KeeperApp).store.watching) KeeperService.start(context)
  }
}
