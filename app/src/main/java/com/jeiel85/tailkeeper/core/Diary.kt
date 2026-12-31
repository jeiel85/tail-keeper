package com.jeiel85.tailkeeper.core

/** 상태가 바뀐 순간. 시각은 벽시계(ms)다. [face]가 null이면 그때부터 지켜보지 않았다. */
data class Turn(val at: Long, val face: Face?)

object Diary {
  private val LIT = setOf(Face.CONNECTED, Face.QUIET)

  /** 하루를 [slots]칸으로 나눠 칸마다 연결돼 있던 비율을 낸다. 기록이 없던 칸은 null. */
  fun lamps(turns: List<Turn>, now: Long, slots: Int = 48, span: Long = 86_400_000L): List<Float?> {
    val step = span / slots
    return List(slots) { i ->
      val from = now - span + i * step
      share(turns, from, from + step)
    }
  }

  /** [from]부터 [to]까지 중 기록이 있는 시간에서 연결돼 있던 비율. */
  fun share(turns: List<Turn>, from: Long, to: Long): Float? {
    var known = 0L
    var lit = 0L
    turns.forEachIndexed { i, turn ->
      val start = maxOf(turn.at, from)
      val end = minOf(turns.getOrNull(i + 1)?.at ?: to, to)
      if (end > start && turn.face != null) {
        known += end - start
        if (turn.face in LIT) lit += end - start
      }
    }
    return if (known == 0L) null else lit.toFloat() / known
  }
}
