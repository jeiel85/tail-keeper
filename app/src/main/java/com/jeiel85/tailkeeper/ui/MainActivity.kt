package com.jeiel85.tailkeeper.ui

import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.jeiel85.tailkeeper.KeeperApp
import com.jeiel85.tailkeeper.service.KeeperService

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge(SystemBarStyle.dark(AndroidColor.TRANSPARENT), SystemBarStyle.dark(AndroidColor.TRANSPARENT))
    setContent { KeeperScreen((application as KeeperApp).store) }
  }

  override fun onStart() {
    super.onStart()
    val store = (application as KeeperApp).store
    store.onScreen = true
    // 시스템이 서비스를 죽였더라도 앱을 열면 다시 지켜본다.
    if (store.watching) KeeperService.start(this)
  }

  override fun onStop() {
    (application as KeeperApp).store.onScreen = false
    super.onStop()
  }
}
