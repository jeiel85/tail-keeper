package com.jeiel85.tailkeeper.net

import android.os.SystemClock
import android.util.Log
import java.io.IOException
import java.net.InetAddress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/** 터널 너머 기기에 핑을 보낸다. */
object Peers {
  data class Answer(val address: String, val millis: Long)

  private const val TIMEOUT = 4_000

  /** 가장 빨리 답한 기기. 아무도 답하지 않으면 null. */
  suspend fun ask(addresses: Collection<String>): Answer? = coroutineScope {
    addresses.map { async(Dispatchers.IO) { ping(it) } }.awaitAll().filterNotNull().minByOrNull { it.millis }
  }

  private fun ping(address: String): Answer? = try {
    val start = SystemClock.elapsedRealtimeNanos()
    if (InetAddress.getByName(address).isReachable(TIMEOUT)) {
      Answer(address, (SystemClock.elapsedRealtimeNanos() - start) / 1_000_000)
    } else {
      null
    }
  } catch (e: IOException) {
    Log.w("Peers", "핑을 보내지 못함", e)
    null
  }

  /** MagicDNS로 기기 이름을 찾는다. 없으면 주소를 그대로 쓴다. */
  suspend fun names(addresses: List<String>): Map<String, String> = coroutineScope {
    addresses.map { async(Dispatchers.IO) { it to name(it) } }.awaitAll().toMap()
  }

  private fun name(address: String): String {
    val found = InetAddress.getByName(address).canonicalHostName
    return if (found == address) address else found.substringBefore('.')
  }
}
