package com.tailscale.ipn

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.util.Log
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import kotlin.concurrent.thread

private const val CONNECT = "com.tailscale.ipn.CONNECT_VPN"
private const val DISCONNECT = "com.tailscale.ipn.DISCONNECT_VPN"

/**
 * 어떤 고장을 흉내 낼지. `am broadcast -n com.tailscale.ipn/.IPNReceiver -a MODE --es mode deaf`로 바꾼다.
 * deaf: 브로드캐스트로는 켜지지 않음(절전으로 잠듦), stuck: 무엇으로도 켜지지 않음(로그인 만료),
 * silent: 켜져 있는데 핑에 답이 없음, other: tailnet이 아닌 주소로 켜짐(다른 VPN)
 */
private var Context.mode: String
  get() = getSharedPreferences("standin", Context.MODE_PRIVATE).getString("mode", "").orEmpty()
  set(value) = getSharedPreferences("standin", Context.MODE_PRIVATE).edit().putString("mode", value).apply()

private fun Context.turn(action: String?) {
  Log.i("Standin", "$action mode=$mode")
  startService(Intent(this, IPNService::class.java).setAction(action))
}

class IPNReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    when (intent.action) {
      "MODE" -> context.mode = intent.getStringExtra("mode").orEmpty()
      CONNECT -> if (context.mode !in setOf("deaf", "stuck")) context.turn(CONNECT)
      DISCONNECT -> context.turn(DISCONNECT)
    }
  }
}

class AutomationActivity : Activity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    if (mode != "stuck") turn(intent.action)
    finish()
  }
}

class IPNService : VpnService() {
  private var tunnel: ParcelFileDescriptor? = null

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    if (intent?.action == CONNECT) up() else down()
    return START_NOT_STICKY
  }

  override fun onDestroy() = down()

  private fun up() {
    if (tunnel != null) return
    check(prepare(this) == null) { "VPN 허용이 없음: appops set com.tailscale.ipn ACTIVATE_VPN allow" }
    val builder = Builder().setBlocking(true)
    if (mode == "other") builder.addAddress("10.9.9.2", 32).addRoute("10.9.9.1", 32)
    else builder.addAddress("100.101.102.103", 32).addRoute("100.101.102.1", 32)
    val fresh = checkNotNull(builder.establish()) { "터널을 만들지 못함" }
    tunnel = fresh
    thread(isDaemon = true) { answer(fresh) }
  }

  private fun down() {
    tunnel?.close()
    tunnel = null
    stopSelf()
  }

  /** IPv4 핑을 받으면 보낸 쪽과 받은 쪽을 바꿔 돌려준다. */
  private fun answer(tunnel: ParcelFileDescriptor) = try {
    val from = FileInputStream(tunnel.fileDescriptor)
    val to = FileOutputStream(tunnel.fileDescriptor)
    val b = ByteArray(2_000)
    while (true) {
      val size = from.read(b)
      if (size < 28 || b[0].toInt() shr 4 != 4 || b[9].toInt() != 1) continue
      val icmp = (b[0].toInt() and 0xf) * 4
      if (b[icmp].toInt() != 8 || mode == "silent") continue
      for (i in 12..15) b[i] = b[i + 4].also { _ -> b[i + 4] = b[i] }
      b[icmp] = 0
      // 종류를 8에서 0으로 바꾼 만큼 검사합을 고친다.
      var sum = ((b[icmp + 2].toInt() and 0xff) shl 8 or (b[icmp + 3].toInt() and 0xff)) + 0x0800
      if (sum > 0xffff) sum -= 0xffff
      b[icmp + 2] = (sum shr 8).toByte()
      b[icmp + 3] = sum.toByte()
      to.write(b, 0, size)
    }
  } catch (e: IOException) {
    Log.i("Standin", "터널이 닫힘: ${e.message}")
    Unit
  }
}
