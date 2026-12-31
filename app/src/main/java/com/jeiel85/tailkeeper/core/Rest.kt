package com.jeiel85.tailkeeper.core

/**
 * 쉬기가 끝나는 때. 벽시계는 사용자나 통신망이 바꿀 수 있으므로 부팅 후 경과 시간([up])으로 센다.
 * [wall]은 재부팅으로 경과 시간이 처음부터 다시 셀 때만 쓴다. [boot]는 몇 번째 부팅에서 정했는지다.
 */
data class Rest(val wall: Long, val up: Long, val boot: Int) {
  /** 재부팅했으면 남은 시간을 이번 부팅 기준으로 옮긴다. 시계가 틀려 있어도 [LENGTH]를 넘기지 않는다. */
  fun on(boot: Int, wall: Long, up: Long): Rest =
    if (boot == this.boot) this else begin(boot, wall, up, (this.wall - wall).coerceIn(0, LENGTH))

  fun left(up: Long): Long = (this.up - up).coerceAtLeast(0)

  companion object {
    const val LENGTH = 3_600_000L

    fun begin(boot: Int, wall: Long, up: Long, length: Long = LENGTH) = Rest(wall + length, up + length, boot)
  }
}
