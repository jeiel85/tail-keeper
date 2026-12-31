package com.jeiel85.tailkeeper

import com.jeiel85.tailkeeper.core.Face
import com.jeiel85.tailkeeper.core.Judge
import com.jeiel85.tailkeeper.core.Memo
import com.jeiel85.tailkeeper.core.Move
import com.jeiel85.tailkeeper.core.Note
import com.jeiel85.tailkeeper.core.Peer
import com.jeiel85.tailkeeper.core.Reading
import com.jeiel85.tailkeeper.core.Tunnel
import com.jeiel85.tailkeeper.core.Verdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class JudgeTest {
  private var now = 1_000_000L
  private var memo = Memo()

  private fun see(tunnel: Tunnel, peer: Peer = Peer.NOT_ASKED, online: Boolean = true, paused: Boolean = false): Verdict =
    Judge.next(memo, Reading(now, tunnel, online, peer), paused).also { memo = it.memo }

  /** 판단이 정한 만큼 기다렸다가 다시 본다. */
  private fun Verdict.then(tunnel: Tunnel, peer: Peer = Peer.NOT_ASKED): Verdict {
    now += checkIn
    return see(tunnel, peer)
  }

  @Test fun `꺼지면 잠깐 기다렸다가 켠다`() {
    val first = see(Tunnel.OFF)
    assertEquals(Face.DOWN, first.face)
    assertEquals(Move.Rest, first.move)
    val second = first.then(Tunnel.OFF)
    assertEquals(Move.Connect(wake = false), second.move)
    assertEquals(Face.RECOVERING, second.face)
  }

  @Test fun `첫 신호가 안 먹히면 잠든 앱을 깨우는 방식으로 켠다`() {
    val v = see(Tunnel.OFF).then(Tunnel.OFF).then(Tunnel.OFF)
    assertEquals(Move.Connect(wake = true), v.move)
  }

  @Test fun `기다리는 중에 다른 변화로 깨어나도 신호를 겹쳐 보내지 않는다`() {
    see(Tunnel.OFF).then(Tunnel.OFF)
    now += 1_000
    assertEquals(Move.Rest, see(Tunnel.OFF).move)
  }

  @Test fun `다시 켜지면 얼마나 꺼져 있었는지 알린다`() {
    val v = see(Tunnel.OFF).then(Tunnel.OFF)
    now += 3_000
    val back = see(Tunnel.UP)
    assertEquals(Note.Recovered(Judge.GRACE + 3_000, byKeeper = true), back.note)
    assertEquals(Move.Connect(wake = false), v.move)
    assertNull(see(Tunnel.UP).note)
  }

  @Test fun `스스로 돌아온 것은 이 앱이 켰다고 하지 않는다`() {
    see(Tunnel.OFF)
    now += 2_000
    assertEquals(Note.Recovered(2_000, byKeeper = false), see(Tunnel.UP).note)
  }

  @Test fun `다섯 번 안 되면 한 번만 부르고 뜸하게 계속 시도한다`() {
    var v = see(Tunnel.OFF)
    val notes = mutableListOf<Note>()
    repeat(12) { v = v.then(Tunnel.OFF); v.note?.let(notes::add) }
    assertEquals(listOf<Note>(Note.GaveUp), notes)
    assertEquals(Face.NEEDS_YOU, v.face)
    assertEquals(900_000L, v.checkIn)
    assertTrue(v.move is Move.Connect)
  }

  @Test fun `인터넷이 없으면 시도하지 않고 돌아오면 바로 켠다`() {
    see(Tunnel.OFF)
    now += 60_000
    assertEquals(Face.OFFLINE, see(Tunnel.OFF, online = false).face)
    now += 60_000
    assertTrue(see(Tunnel.OFF).move is Move.Connect)
  }

  @Test fun `다른 VPN을 쓰는 동안에는 건드리지 않는다`() {
    see(Tunnel.OFF)
    repeat(20) {
      now += 600_000
      val v = see(Tunnel.OTHER_VPN)
      assertEquals(Move.Rest, v.move)
      assertEquals(Face.OTHER_VPN, v.face)
    }
  }

  @Test fun `쉬는 동안에는 꺼져 있어도 켜지 않는다`() {
    repeat(20) {
      now += 600_000
      assertEquals(Move.Rest, see(Tunnel.OFF, paused = true).move)
    }
    assertEquals(Face.DOWN, see(Tunnel.OFF).face)
  }

  @Test fun `켜져 있어도 세 번 답이 없으면 껐다 켠다`() {
    val a = see(Tunnel.UP, Peer.SILENT)
    val b = a.then(Tunnel.UP, Peer.SILENT)
    assertEquals(listOf(Move.Rest, Move.Rest), listOf(a.move, b.move))
    assertEquals(Move.Restart, b.then(Tunnel.UP, Peer.SILENT).move)
  }

  @Test fun `한 번이라도 답하면 처음부터 센다`() {
    var v = see(Tunnel.UP, Peer.SILENT)
    v = v.then(Tunnel.UP, Peer.SILENT)
    v = v.then(Tunnel.UP, Peer.REPLIED)
    v = v.then(Tunnel.UP, Peer.SILENT)
    assertEquals(Move.Rest, v.then(Tunnel.UP, Peer.SILENT).move)
  }

  @Test fun `상대가 꺼진 것뿐이면 두 번만 껐다 켜고 그만둔다`() {
    var v = see(Tunnel.UP, Peer.SILENT)
    val start = now
    var restarts = 0
    val notes = mutableListOf<Note>()
    while (now - start < 24 * 3_600_000L) {
      v = v.then(Tunnel.UP, Peer.SILENT)
      if (v.move == Move.Restart) restarts++
      v.note?.let(notes::add)
    }
    assertEquals(Judge.MAX_RESTARTS, restarts)
    assertEquals(listOf<Note>(Note.PeerLost), notes)
    assertEquals(Face.QUIET, v.face)
  }

  @Test fun `껐다 켜는 사이 꺼짐이 보여도 재시작 횟수를 잊지 않는다`() {
    var v = see(Tunnel.UP, Peer.SILENT)
    repeat(2) { v = v.then(Tunnel.UP, Peer.SILENT) }
    assertEquals(1, memo.restarts)
    now += 500
    see(Tunnel.OFF)
    now += 500
    see(Tunnel.UP, Peer.SILENT)
    assertEquals(1, memo.restarts)
  }

  @Test fun `인터넷이 없을 때의 무응답은 세지 않는다`() {
    repeat(10) {
      now += 20_000
      assertEquals(Move.Rest, see(Tunnel.UP, Peer.SILENT, online = false).move)
    }
    assertEquals(0, memo.misses)
  }

  @Test fun `망이 바뀌면 긴 기다림을 접고 바로 켠다`() {
    var v = see(Tunnel.OFF)
    repeat(8) { v = v.then(Tunnel.OFF) }
    now += 1_000
    memo = Judge.freshStart(memo, now)
    assertEquals(Move.Connect(wake = false), see(Tunnel.OFF).move)
  }

  @Test fun `상대가 꺼진 것으로 본 뒤에는 망이 바뀌어도 껐다 켜지 않는다`() {
    var v = see(Tunnel.UP, Peer.SILENT)
    while (memo.restarts < Judge.MAX_RESTARTS) v = v.then(Tunnel.UP, Peer.SILENT)
    memo = Judge.freshStart(memo, now)
    repeat(20) {
      v = v.then(Tunnel.UP, Peer.SILENT)
      assertEquals(Move.Rest, v.move)
    }
  }

  @Test fun `막 돌아온 터널은 핑을 기다리지 않고 바로 알린 뒤 곧 다시 본다`() {
    see(Tunnel.OFF)
    now += 1_000
    assertEquals(false, Judge.shouldAsk(memo, Tunnel.UP, online = true))
    val back = see(Tunnel.UP)
    assertEquals(Face.CONNECTED, back.face)
    assertEquals(Judge.SETTLE, back.checkIn)
    assertEquals(true, Judge.shouldAsk(memo, Tunnel.UP, online = true))
    assertEquals(Judge.ROUTINE, back.then(Tunnel.UP, Peer.REPLIED).checkIn)
  }
}
