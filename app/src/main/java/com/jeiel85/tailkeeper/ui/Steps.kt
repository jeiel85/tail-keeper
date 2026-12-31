package com.jeiel85.tailkeeper.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.jeiel85.tailkeeper.Store
import com.jeiel85.tailkeeper.net.Tailscale

/** 폰에서 사용자가 직접 해 줘야 하는 설정 하나 */
internal class Step(val title: String, val why: String, val done: Boolean, val open: () -> Unit)

@SuppressLint("BatteryLife") // 상주해서 지켜보는 것이 이 앱의 하나뿐인 기능이다.
@Composable
internal fun rememberSteps(store: Store): List<Step> {
  val context = LocalContext.current
  var checked by remember { mutableIntStateOf(0) }
  LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { checked++ }
  val askNotify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
    checked++
    if (!granted) open(context, Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
  }
  val self = Uri.fromParts("package", context.packageName, null)
  val power = context.getSystemService(PowerManager::class.java)
  return remember(checked) {
    val installed = Tailscale.installed(context)
    listOf(
      Step("Tailscale 설치", "Tailscale 앱이 없거나 꺼져 있습니다.", installed) {
        open(context, Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=${Tailscale.PACKAGE}")))
      },
      Step("알림 허용", "다시 켰거나 켜지지 않을 때 알립니다.", context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) {
        askNotify.launch(Manifest.permission.POST_NOTIFICATIONS)
      },
      Step("이 앱의 배터리 제한 풀기", "절전이 이 앱을 멈추지 않게 합니다.", power.isIgnoringBatteryOptimizations(context.packageName)) {
        open(context, Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, self))
      },
      Step("Tailscale의 배터리 제한 풀기", "앱 정보 → 배터리에서 ‘제한 없음’을 고르세요.", !installed || power.isIgnoringBatteryOptimizations(Tailscale.PACKAGE)) {
        open(context, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", Tailscale.PACKAGE, null)))
      },
      Step("다른 앱 위에 표시 허용", "절전으로 잠든 Tailscale을 깨울 때 필요합니다. 화면에 띄우는 것은 없습니다.", Settings.canDrawOverlays(context)) {
        open(context, Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, self))
      },
    )
  }
}

internal fun openVpnSettings(context: Context) = open(context, Intent(Settings.ACTION_VPN_SETTINGS))

internal fun openPrivacy(context: Context) =
  open(context, Intent(Intent.ACTION_VIEW, Uri.parse("https://jeiel85.github.io/tail-keeper/privacy.html")))

private fun open(context: Context, intent: Intent) = try {
  context.startActivity(intent)
} catch (_: ActivityNotFoundException) {
  Toast.makeText(context, "이 기기에서는 설정 앱에서 직접 열어야 합니다", Toast.LENGTH_LONG).show()
}
