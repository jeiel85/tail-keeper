package com.jeiel85.tailkeeper.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.jeiel85.tailkeeper.R
import com.jeiel85.tailkeeper.Status
import com.jeiel85.tailkeeper.Words
import com.jeiel85.tailkeeper.core.Face
import com.jeiel85.tailkeeper.net.Tailscale
import com.jeiel85.tailkeeper.ui.MainActivity

object Notices {
  const val ONGOING_ID = 1
  private const val EVENT_ID = 2
  private const val ONGOING = "ongoing"
  private const val REVIVED = "revived"
  private const val TROUBLE = "trouble"

  fun createChannels(context: Context) = manager(context).createNotificationChannels(
    listOf(
      NotificationChannel(ONGOING, "지켜보는 중", NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) },
      NotificationChannel(REVIVED, "다시 켰을 때", NotificationManager.IMPORTANCE_LOW),
      NotificationChannel(TROUBLE, "직접 봐야 할 때", NotificationManager.IMPORTANCE_HIGH),
    ),
  )

  fun ongoing(context: Context, status: Status, peers: Map<String, String>): Notification {
    val resting = status.face == Face.PAUSED
    // 시간은 시스템이 세게 두고, 글은 상태가 바뀔 때만 고친다.
    val text = when (status.face) {
      Face.CONNECTED -> status.answeredBy?.let { "${peers[it] ?: it} 응답" }
      Face.DOWN, Face.RECOVERING -> null
      else -> Words.detail(status, peers, System.currentTimeMillis())
    }
    return Notification.Builder(context, ONGOING)
      .setSmallIcon(R.drawable.ic_tunnel)
      .setContentTitle(Words.title(status.face ?: Face.CONNECTED).takeIf { status.face != null } ?: "확인하는 중")
      .setContentText(text)
      .setWhen(status.since)
      .setShowWhen(status.face == Face.CONNECTED)
      .setUsesChronometer(status.face == Face.CONNECTED)
      .setOngoing(true)
      .setContentIntent(openApp(context))
      .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
      .addAction(if (resting) action(context, KeeperService.RESUME, "지금 켜기") else action(context, KeeperService.REST, "1시간 끄기"))
      .build()
  }

  fun revived(context: Context, downFor: Long) = post(
    context, REVIVED, "Tailscale을 다시 켰습니다", "${Words.length(downFor)} 동안 끊겨 있었습니다", openApp(context),
    action(context, KeeperService.REST, "1시간 끄기"),
  )

  fun gaveUp(context: Context, status: Status) {
    val open = Tailscale.launchIntent(context)?.let { PendingIntent.getActivity(context, 3, it, PendingIntent.FLAG_IMMUTABLE) }
    post(context, TROUBLE, "Tailscale이 켜지지 않습니다", Words.detail(status, emptyMap(), 0), open ?: openApp(context))
  }

  fun peerLost(context: Context, names: String) =
    post(context, REVIVED, "$names 응답 없음", "Tailscale을 두 번 껐다 켰지만 닿지 않습니다", openApp(context))

  fun clearEvent(context: Context) = manager(context).cancel(EVENT_ID)

  private fun post(context: Context, channel: String, title: String, text: String, tap: PendingIntent, action: Notification.Action? = null) {
    val builder = Notification.Builder(context, channel)
      .setSmallIcon(R.drawable.ic_tunnel)
      .setContentTitle(title)
      .setContentText(text)
      .setContentIntent(tap)
      .setAutoCancel(true)
    if (action != null) builder.addAction(action)
    manager(context).notify(EVENT_ID, builder.build())
  }

  private fun action(context: Context, name: String, label: String): Notification.Action = Notification.Action.Builder(
    null, label,
    PendingIntent.getForegroundService(context, 0, KeeperService.intent(context, name), PendingIntent.FLAG_IMMUTABLE),
  ).build()

  private fun openApp(context: Context): PendingIntent =
    PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)

  private fun manager(context: Context) = context.getSystemService(NotificationManager::class.java)
}
