package com.jeiel85.tailkeeper

import com.jeiel85.tailkeeper.core.Rest
import org.junit.Assert.assertEquals
import org.junit.Test

class RestTest {
  private val hour = Rest.LENGTH
  private val wall = 1_800_000_000_000L
  private val rest = Rest.begin(boot = 7, wall = wall, up = 500_000)

  /** [passed]만큼 지난 뒤 남은 시간. [clock]은 그동안 벽시계가 따로 움직인 만큼 */
  private fun left(passed: Long, clock: Long = 0) = (500_000 + passed).let { up -> rest.on(7, wall + passed + clock, up).left(up) }

  @Test fun `한 시간을 센다`() {
    assertEquals(hour, left(0))
    assertEquals(hour / 4, left(hour * 3 / 4))
    assertEquals(0L, left(hour))
    assertEquals(0L, left(hour * 5))
  }

  @Test fun `쉬는 중에 시계가 바뀌어도 한 시간이다`() {
    for (clock in listOf(-86_400_000L, -hour, hour, 86_400_000L)) assertEquals(hour / 2, left(hour / 2, clock))
  }

  @Test fun `재부팅하면 남은 시간을 이어서 센다`() {
    val after = rest.on(boot = 8, wall = wall + hour / 4, up = 30_000)
    assertEquals(hour * 3 / 4, after.left(30_000))
    assertEquals(0L, after.on(8, wall, 30_000 + hour * 3 / 4).left(30_000 + hour * 3 / 4))
  }

  @Test fun `재부팅 뒤 시계가 틀려 있어도 한 시간을 넘기지 않고 끝난다`() {
    val past = rest.on(boot = 8, wall = 0, up = 30_000)
    assertEquals(hour, past.left(30_000))
    assertEquals(0L, past.on(8, 60_000, 30_000 + hour).left(30_000 + hour))
    assertEquals(0L, rest.on(boot = 8, wall = wall * 2, up = 30_000).left(30_000))
  }
}
