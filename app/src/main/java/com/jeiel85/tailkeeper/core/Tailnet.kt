package com.jeiel85.tailkeeper.core

import java.net.InetAddress

/** Tailscale이 쓰는 주소를 알아본다. */
object Tailnet {
  private const val MAGIC_DNS = "100.100.100.100"

  /** 100.64.0.0/10 또는 fd7a:115c:a1e0::/48 */
  fun owns(address: InetAddress): Boolean {
    val b = address.address
    fun at(i: Int) = b[i].toInt() and 0xff
    return when (b.size) {
      4 -> at(0) == 100 && at(1) in 64..127
      16 -> at(0) == 0xfd && at(1) == 0x7a && at(2) == 0x11 && at(3) == 0x5c && at(4) == 0xa1 && at(5) == 0xe0
      else -> false
    }
  }

  /** 터널 경로에서 다른 기기의 주소만 고른다. */
  fun peers(hostRoutes: List<InetAddress>, own: List<InetAddress>): List<String> =
    hostRoutes.filter { it.address.size == 4 && owns(it) && it !in own }
      .mapNotNull { it.hostAddress }
      .filter { it != MAGIC_DNS }
      .distinct()
}
