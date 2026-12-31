package com.jeiel85.tailkeeper

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import com.jeiel85.tailkeeper.core.Face
import com.jeiel85.tailkeeper.core.Reach
import com.jeiel85.tailkeeper.core.Rest
import com.jeiel85.tailkeeper.core.Turn
import java.io.File
import java.io.IOException
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow

/** 화면과 알림이 함께 보는 지금 상태. [face]가 null이면 지켜보고 있지 않다. */
data class Status(
  val face: Face? = null,
  val since: Long = 0,
  val restUntil: Long = 0,
  val latency: Long? = null,
  val answeredBy: String? = null,
  /** 터널 경로에서 읽은 내 tailnet 기기 주소 */
  val around: List<String> = emptyList(),
  val reach: Reach = Reach.OPEN,
)

enum class Happening { REVIVED, CAME_BACK, RESTARTED, GAVE_UP, PEER_LOST, REST }

/** [length]는 끊겨 있던 시간(ms). 해당하지 않으면 0. */
data class Entry(val at: Long, val what: Happening, val length: Long)

/** 설정과 기록을 기기 안에만 둔다. */
class Store(context: Context) {
  private val boot = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0)
  private val prefs = context.getSharedPreferences("keeper", Context.MODE_PRIVATE)
  private val turnFile = File(context.filesDir, "turns.txt")
  private val entryFile = File(context.filesDir, "entries.txt")

  val status = MutableStateFlow(Status())
  val turns = MutableStateFlow(read(turnFile) { (at, face) -> Turn(at.toLong(), if (face == "-") null else Face.valueOf(face)) })
  val entries = MutableStateFlow(read(entryFile) { (at, what, length) -> Entry(at.toLong(), Happening.valueOf(what), length.toLong()) })

  /** 앱 화면을 보고 있는 동안에는 응답 시간을 자주 새로 잰다. */
  @Volatile var onScreen = false

  var watching: Boolean
    get() = prefs.getBoolean("watching", false)
    set(value) = prefs.edit().putBoolean("watching", value).apply()

  /** 이때까지는 Tailscale이 꺼져 있어도 켜지 않는다. */
  private var rest: Rest?
    get() = prefs.getLong("restUntil", 0).takeIf { it > 0 }?.let { Rest(it, prefs.getLong("restUp", 0), prefs.getInt("restBoot", -1)) }
    set(value) = prefs.edit().putLong("restUntil", value?.wall ?: 0).putLong("restUp", value?.up ?: 0).putInt("restBoot", value?.boot ?: -1).apply()

  fun beginRest() {
    rest = Rest.begin(boot, System.currentTimeMillis(), SystemClock.elapsedRealtime())
  }

  fun endRest() {
    rest = null
  }

  /** 쉬기가 끝날 때까지 남은 시간(ms). 쉬는 중이 아니면 0 */
  fun restLeft(): Long {
    val saved = rest ?: return 0
    val up = SystemClock.elapsedRealtime()
    val here = saved.on(boot, System.currentTimeMillis(), up)
    val left = here.left(up)
    // 끝난 쉬기를 남겨 두면, 재부팅한 뒤 시계가 틀렸을 때 다시 쉬는 것으로 읽힌다.
    if (left == 0L) endRest() else if (here != saved) rest = here
    return left
  }

  /** 통신이 되는지 물어볼 기기. 주소 → 이름 */
  var peers: Map<String, String>
    get() = prefs.getStringSet("peers", emptySet()).orEmpty().associate { it.substringBefore('|') to it.substringAfter('|') }
    set(value) = prefs.edit().putStringSet("peers", value.map { "${it.key}|${it.value}" }.toSet()).apply()

  /** 지켜보다가 갑자기 죽었을 때 언제까지 보고 있었는지 알기 위한 시각 */
  private var lastLook: Long
    get() = prefs.getLong("lastLook", 0)
    set(value) = prefs.edit().putLong("lastLook", value).apply()

  /** 서비스가 다시 시작할 때 부른다. 못 본 동안을 앞 상태로 이어 붙이지 않는다. */
  @Synchronized fun resumeDiary(now: Long) {
    val last = turns.value.lastOrNull()
    if (last?.face != null && now - lastLook > GAP) addTurn(Turn(maxOf(lastLook, last.at), null))
  }

  @Synchronized fun saw(now: Long, face: Face?) {
    lastLook = now
    if (turns.value.lastOrNull()?.face != face) addTurn(Turn(now, face))
  }

  @Synchronized fun add(entry: Entry) {
    entries.value = (entries.value + entry).takeLast(300)
    write(entryFile, entries.value.map { "${it.at} ${it.what} ${it.length}" })
  }

  private fun addTurn(turn: Turn) {
    val all = turns.value + turn
    // 하루 띠를 그리는 데 필요한 만큼만 남긴다. 이틀 전 상태를 알려면 그 앞의 마지막 하나도 있어야 한다.
    val keep = all.indexOfLast { it.at < turn.at - 2 * 86_400_000L }.coerceAtLeast(0)
    turns.value = all.drop(keep).takeLast(2_000)
    write(turnFile, turns.value.map { "${it.at} ${it.face ?: "-"}" })
  }

  private fun <T> read(file: File, parse: (List<String>) -> T): List<T> = try {
    if (!file.exists()) emptyList()
    else file.readLines().mapNotNull { line ->
      try {
        parse(line.split(' '))
      } catch (e: RuntimeException) {
        Log.w("Store", "${file.name}: 읽을 수 없는 줄을 건너뜀", e)
        null
      }
    }
  } catch (e: IOException) {
    Log.e("Store", "${file.name}을 읽지 못함", e)
    emptyList()
  }

  private fun write(file: File, lines: List<String>) = try {
    val fresh = File(file.path + ".new")
    fresh.writeText(lines.joinToString("\n"))
    if (!fresh.renameTo(file)) Log.e("Store", "${file.name}을 바꾸지 못함") else Unit
  } catch (e: IOException) {
    Log.e("Store", "${file.name}을 쓰지 못함", e)
    Unit
  }

  private companion object {
    const val GAP = 20 * 60_000L
  }
}
