package com.jeiel85.tailkeeper

import com.jeiel85.tailkeeper.core.Diary
import com.jeiel85.tailkeeper.core.Face
import com.jeiel85.tailkeeper.core.Tailnet
import com.jeiel85.tailkeeper.core.Turn
import java.net.InetAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TailnetTest {
  private fun ip(s: String): InetAddress = InetAddress.getByName(s)

  @Test fun `Tailscale 주소만 알아본다`() {
    for (s in listOf("100.64.0.1", "100.127.255.254", "fd7a:115c:a1e0::1")) assertTrue(s, Tailnet.owns(ip(s)))
    for (s in listOf("100.63.255.255", "100.128.0.1", "10.0.0.2", "192.168.0.10", "fd00::1", "fe80::1")) assertFalse(s, Tailnet.owns(ip(s)))
  }

  @Test fun `내 주소와 DNS와 내부망 경로는 기기 목록에서 뺀다`() {
    val routes = listOf("100.70.0.1", "100.70.0.2", "100.100.100.100", "192.168.0.0", "100.70.0.2", "fd7a:115c:a1e0::5").map(::ip)
    assertEquals(listOf("100.70.0.2"), Tailnet.peers(routes, own = listOf(ip("100.70.0.1"))))
  }

  @Test fun `연결돼 있던 비율은 기록이 있는 시간으로만 센다`() {
    val turns = listOf(Turn(100, Face.CONNECTED), Turn(150, Face.DOWN), Turn(175, Face.CONNECTED))
    assertNull(Diary.share(turns, 0, 100))
    assertEquals(0.75f, Diary.share(turns, 0, 200)!!, 0.001f)
    assertEquals(0f, Diary.share(turns, 150, 175)!!, 0.001f)
  }

  @Test fun `하루 조명은 옛것부터 늘어선다`() {
    val lamps = Diary.lamps(listOf(Turn(50, Face.CONNECTED), Turn(75, Face.PAUSED)), now = 100, slots = 4, span = 100)
    assertEquals(listOf(null, null, 1f, 0f), lamps)
  }

  @Test fun `지켜보지 않은 시간은 끊긴 것으로 세지 않는다`() {
    val turns = listOf(Turn(0, Face.CONNECTED), Turn(50, null))
    assertEquals(1f, Diary.share(turns, 0, 100)!!, 0.001f)
    assertNull(Diary.share(turns, 50, 100))
  }
}
