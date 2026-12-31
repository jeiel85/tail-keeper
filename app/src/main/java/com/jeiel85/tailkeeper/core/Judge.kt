package com.jeiel85.tailkeeper.core

enum class Tunnel { UP, OFF, OTHER_VPN }

enum class Peer { REPLIED, SILENT, NOT_ASKED }

/** 이 앱이 Tailscale을 켤 수 있는 형편인지. CLOSED는 설치돼 있지만 밖에서 켜는 입구가 없는 버전이다. */
enum class Reach { OPEN, NOT_INSTALLED, CLOSED }

/** 화면과 알림에 보일 상태. 이름은 기록 파일에 남으므로 바꾸지 않는다. */
enum class Face { CONNECTED, QUIET, DOWN, RECOVERING, NEEDS_YOU, OFFLINE, OTHER_VPN, PAUSED }

/** 한 번 살펴본 결과. 시각은 모두 부팅 후 경과 시간(ms)이다. */
data class Reading(val now: Long, val tunnel: Tunnel, val online: Boolean, val peer: Peer)

/** 다음 판단에 넘겨줄 기억. */
data class Memo(
  val downSince: Long? = null,
  /** 다음 시도까지 얼마나 기다릴지 정하는 횟수. 망이 바뀌거나 잠금을 풀면 0으로 돌아간다. */
  val tries: Int = 0,
  /** 꺼진 뒤로 켜 본 횟수. 다시 켜질 때까지 이어서 센다. */
  val failed: Int = 0,
  /** 사용자를 이미 불렀는지 */
  val asked: Boolean = false,
  val nextTryAt: Long = 0,
  val misses: Int = 0,
  val restarts: Int = 0,
  val nextRestartAt: Long = 0,
)

sealed interface Move {
  data object Rest : Move

  /** [wake]면 잠든 Tailscale까지 깨우는 방식으로 켠다. */
  data class Connect(val wake: Boolean) : Move

  data object Restart : Move
}

sealed interface Note {
  data class Recovered(val downFor: Long, val byKeeper: Boolean) : Note

  data object GaveUp : Note

  data object PeerLost : Note
}

data class Verdict(
  val memo: Memo,
  val face: Face,
  val move: Move = Move.Rest,
  /** 이 시간 뒤에는 변화가 없어도 다시 살핀다. */
  val checkIn: Long,
  val note: Note? = null,
)

/** 살펴본 결과로 무엇을 할지 정한다. 안드로이드를 모르므로 기기 없이 시험할 수 있다. */
object Judge {
  const val GRACE = 8_000L
  const val ROUTINE = 5 * 60_000L
  const val RECHECK = 20_000L
  const val SETTLE = 1_500L
  const val TRIES_BEFORE_ASKING = 5

  /** 망이 잇달아 바뀌면 다섯 번도 금방 지나간다. 그래도 이만큼은 지켜본 뒤에 부른다. */
  const val WAIT_BEFORE_ASKING = 120_000L
  const val MISSES_BEFORE_RESTART = 3
  const val MAX_RESTARTS = 2
  const val RESTART_GAP = 10 * 60_000L
  private val BACKOFF = longArrayOf(15_000, 15_000, 30_000, 60_000, 120_000, 300_000, 900_000)

  fun next(memo: Memo, r: Reading, paused: Boolean = false): Verdict = when {
    paused -> Verdict(Memo(), Face.PAUSED, checkIn = ROUTINE)
    r.tunnel == Tunnel.OTHER_VPN -> Verdict(Memo(), Face.OTHER_VPN, checkIn = ROUTINE)
    r.tunnel == Tunnel.OFF -> whenOff(memo, r)
    else -> whenUp(memo, r)
  }

  /**
   * 망이 바뀌거나 잠금을 풀면 기다리던 시간을 접고 바로 다시 켜 본다.
   * 껐다 켠 횟수는 상대가 답할 때까지 이어서 센다. 0으로 되돌리면, 상대가 꺼져 있을 뿐인데 폰을 쓸 때마다 멀쩡한 터널을 끊는다.
   */
  fun freshStart(memo: Memo, now: Long) = memo.copy(
    tries = 0,
    nextTryAt = now,
    // 상대가 꺼진 것으로 보고 이미 알렸으면 같은 말을 되풀이하지 않는다.
    misses = if (memo.restarts >= MAX_RESTARTS) memo.misses else 0,
    nextRestartAt = 0,
  )

  /**
   * 핑을 보낼 때인지. 막 돌아온 터널에는 바로 묻지 않는다.
   * 답을 기다리는 몇 초 동안 돌아왔다는 사실을 알리지 못하기 때문이다.
   */
  fun shouldAsk(memo: Memo, tunnel: Tunnel, online: Boolean) = tunnel == Tunnel.UP && online && memo.downSince == null

  private fun whenOff(memo: Memo, r: Reading): Verdict {
    if (!r.online) {
      val waiting = memo.copy(downSince = memo.downSince ?: r.now, tries = 0, nextTryAt = r.now)
      return Verdict(waiting, Face.OFFLINE, checkIn = ROUTINE)
    }
    val since = memo.downSince
    if (since == null) {
      val fresh = memo.copy(downSince = r.now, tries = 0, nextTryAt = r.now + GRACE, misses = 0)
      return Verdict(fresh, Face.DOWN, checkIn = GRACE)
    }
    if (r.now < memo.nextTryAt) {
      val face = when {
        memo.asked -> Face.NEEDS_YOU
        memo.failed > 0 -> Face.RECOVERING
        else -> Face.DOWN
      }
      return Verdict(memo, face, checkIn = memo.nextTryAt - r.now)
    }
    val wait = BACKOFF[memo.tries.coerceAtMost(BACKOFF.lastIndex)]
    val failed = memo.failed + 1
    val asked = memo.asked || (failed >= TRIES_BEFORE_ASKING && r.now - since >= WAIT_BEFORE_ASKING)
    val after = memo.copy(tries = memo.tries + 1, nextTryAt = r.now + wait, failed = failed, asked = asked)
    return Verdict(
      memo = after,
      face = if (asked) Face.NEEDS_YOU else Face.RECOVERING,
      move = Move.Connect(wake = memo.tries % 2 == 1),
      checkIn = wait,
      note = Note.GaveUp.takeIf { asked && !memo.asked },
    )
  }

  private fun whenUp(memo: Memo, r: Reading): Verdict {
    val back = memo.downSince?.let { Note.Recovered(r.now - it, byKeeper = memo.tries > 0) }
    val up = memo.copy(downSince = null, tries = 0, nextTryAt = 0, failed = 0, asked = false)
    if (!r.online) return Verdict(up.copy(misses = 0), Face.OFFLINE, checkIn = ROUTINE, note = back)
    return when (r.peer) {
      Peer.REPLIED -> Verdict(up.copy(misses = 0, restarts = 0, nextRestartAt = 0), Face.CONNECTED, checkIn = ROUTINE, note = back)
      Peer.NOT_ASKED -> Verdict(up, Face.CONNECTED, checkIn = if (back != null) SETTLE else ROUTINE, note = back)
      Peer.SILENT -> whenSilent(up, r, back)
    }
  }

  private fun whenSilent(memo: Memo, r: Reading, back: Note?): Verdict {
    val misses = memo.misses + 1
    val given = memo.restarts >= MAX_RESTARTS
    return when {
      misses < MISSES_BEFORE_RESTART ->
        Verdict(memo.copy(misses = misses), if (memo.restarts > 0) Face.QUIET else Face.CONNECTED, checkIn = RECHECK, note = back)
      // 두 번 껐다 켜도 답이 없으면 터널이 아니라 상대 기기가 꺼진 것으로 본다.
      given -> Verdict(memo.copy(misses = misses), Face.QUIET, checkIn = ROUTINE, note = back ?: Note.PeerLost.takeIf { misses == MISSES_BEFORE_RESTART })
      r.now < memo.nextRestartAt ->
        Verdict(memo.copy(misses = misses), Face.QUIET, checkIn = (memo.nextRestartAt - r.now).coerceAtMost(ROUTINE), note = back)
      else -> Verdict(
        memo.copy(misses = 0, restarts = memo.restarts + 1, nextRestartAt = r.now + RESTART_GAP),
        Face.RECOVERING, Move.Restart, checkIn = RECHECK, note = back,
      )
    }
  }
}
