package com.jeiel85.tailkeeper.net

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import android.util.Log
import com.jeiel85.tailkeeper.core.Reach

/** Tailscale 앱이 밖에 열어 둔 연결·해제 신호를 보낸다. */
object Tailscale {
  const val PACKAGE = "com.tailscale.ipn"
  private const val CONNECT = "$PACKAGE.CONNECT_VPN"
  private const val DISCONNECT = "$PACKAGE.DISCONNECT_VPN"

  fun installed(context: Context) = try {
    context.packageManager.getApplicationInfo(PACKAGE, 0).enabled
  } catch (_: PackageManager.NameNotFoundException) {
    false
  }

  /** 브로드캐스트는 받는 쪽이 없어도 오류가 나지 않는다. 켜지지 않을 때 무엇이 문제인지는 이것으로 가린다. */
  fun reach(context: Context): Reach {
    if (!installed(context)) return Reach.NOT_INSTALLED
    val packages = context.packageManager
    val doors = packages.queryBroadcastReceivers(receiver(CONNECT), 0) + packages.queryIntentActivities(activity(CONNECT), 0)
    return if (doors.any { it.activityInfo.exported }) Reach.OPEN else Reach.CLOSED
  }

  /**
   * [wake]면 화면 없는 액티비티로 켠다. 삼성 절전이 재워 둔 앱은 브로드캐스트로 켜지지 않을 수 있다.
   * 뒤에서 액티비티를 열려면 '다른 앱 위에 표시' 권한이 있어야 하므로, 없으면 브로드캐스트를 다시 보낸다.
   */
  fun connect(context: Context, wake: Boolean) {
    if (wake && Settings.canDrawOverlays(context) && openSwitch(context)) return
    send(context, CONNECT)
  }

  fun disconnect(context: Context) = send(context, DISCONNECT)

  fun launchIntent(context: Context): Intent? = context.packageManager.getLaunchIntentForPackage(PACKAGE)

  private fun receiver(action: String) = Intent(action).setClassName(PACKAGE, "$PACKAGE.IPNReceiver")

  private fun activity(action: String) = Intent(action).setClassName(PACKAGE, "$PACKAGE.AutomationActivity")

  private fun send(context: Context, action: String) = context.sendBroadcast(
    receiver(action).addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES or Intent.FLAG_RECEIVER_FOREGROUND),
  )

  private fun openSwitch(context: Context): Boolean = try {
    context.startActivity(activity(CONNECT).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION))
    true
  } catch (e: ActivityNotFoundException) {
    Log.w("Tailscale", "이 버전에는 AutomationActivity가 없음", e)
    false
  } catch (e: SecurityException) {
    Log.w("Tailscale", "AutomationActivity를 열 수 없음", e)
    false
  }
}
