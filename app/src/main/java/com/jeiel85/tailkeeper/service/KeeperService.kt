package com.jeiel85.tailkeeper.service

import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import com.jeiel85.tailkeeper.Entry
import com.jeiel85.tailkeeper.Happening
import com.jeiel85.tailkeeper.KeeperApp
import com.jeiel85.tailkeeper.Status
import com.jeiel85.tailkeeper.Store
import com.jeiel85.tailkeeper.core.Face
import com.jeiel85.tailkeeper.core.Judge
import com.jeiel85.tailkeeper.core.Memo
import com.jeiel85.tailkeeper.core.Move
import com.jeiel85.tailkeeper.core.Note
import com.jeiel85.tailkeeper.core.Peer
import com.jeiel85.tailkeeper.core.Reach
import com.jeiel85.tailkeeper.core.Reading
import com.jeiel85.tailkeeper.core.Rest
import com.jeiel85.tailkeeper.core.Tunnel
import com.jeiel85.tailkeeper.net.NetWatch
import com.jeiel85.tailkeeper.net.Peers
import com.jeiel85.tailkeeper.net.Tailscale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** 폰 안에 상주하며 터널을 살피고, [Judge]가 정한 대로 Tailscale을 켠다. */
class KeeperService : Service() {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
  private val pokes = Channel<Unit>(Channel.CONFLATED)
  private val fresh = AtomicBoolean(false)
  private var memo = Memo()
  private lateinit var store: Store
  private lateinit var net: NetWatch
  private lateinit var power: PowerManager

  /** 잠금을 풀었거나, 시계가 바뀌어 화면에 적은 시각을 고쳐야 할 때 */
  private val nudges = object : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = poke(startOver = intent.action == Intent.ACTION_USER_PRESENT)
  }

  override fun onCreate() {
    super.onCreate()
    store = (application as KeeperApp).store
    power = getSystemService(PowerManager::class.java)
    net = NetWatch(this) { newNetwork -> poke(startOver = newNetwork) }
    store.resumeDiary(System.currentTimeMillis())
    showOngoing()
    net.start()
    registerReceiver(nudges, IntentFilter(Intent.ACTION_USER_PRESENT).apply { addAction(Intent.ACTION_TIME_CHANGED) }, RECEIVER_NOT_EXPORTED)
    scope.launch { patrol() }
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    when (intent?.action) {
      REST -> {
        store.beginRest()
        store.add(Entry(System.currentTimeMillis(), Happening.REST, 0))
        Notices.clearEvent(this)
        Tailscale.disconnect(this)
        poke()
      }
      RESUME -> {
        store.endRest()
        Tailscale.connect(this, wake = false)
        poke(startOver = true)
      }
      else -> poke()
    }
    return START_STICKY
  }

  override fun onDestroy() {
    scope.cancel()
    net.stop()
    unregisterReceiver(nudges)
    getSystemService(AlarmManager::class.java).cancel(wakeUp())
    store.saw(System.currentTimeMillis(), null)
    store.status.value = Status()
    super.onDestroy()
  }

  override fun onBind(intent: Intent?): IBinder? = null

  private fun poke(startOver: Boolean = false) {
    if (startOver) fresh.set(true)
    pokes.trySend(Unit)
  }

  private suspend fun patrol() {
    val awake = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "tailkeeper:look").apply { setReferenceCounted(false) }
    // 등록한 콜백이 지금 상태를 알려 올 때까지 기다린다. 그 전에 보면 켜져 있어도 꺼진 것으로 보인다.
    delay(1_000)
    while (true) {
      awake.acquire(90_000)
      try {
        val wait = look()
        setAlarm(wait)
        // 짧은 기다림은 깨어 있는 채로 넘긴다. 잠들면 몇 초짜리 기다림이 몇 분으로 늘어난다.
        if (wait > SHORT) awake.release()
        withTimeoutOrNull(wait) { pokes.receive() }
      } finally {
        if (awake.isHeld) awake.release()
      }
    }
  }

  /** 한 번 살피고 할 일을 한 뒤, 다음에 볼 때까지의 시간을 돌려준다. */
  private suspend fun look(): Long {
    val view = net.look()
    var restLeft = store.restLeft()
    // 쉬는 중에 사용자가 직접 켰으면 쉬기를 끝낸다. 처음 몇 초는 아직 꺼지는 중일 수 있다.
    if (restLeft in 1..Rest.LENGTH - SHORT && view.tunnel == Tunnel.UP) {
      store.endRest()
      restLeft = 0
    }
    val resting = restLeft > 0
    val peers = store.peers
    val asked = !resting && peers.isNotEmpty() && Judge.shouldAsk(memo, view.tunnel, view.online)
    val answer = if (asked) Peers.ask(peers.keys) else null
    val now = SystemClock.elapsedRealtime()
    if (fresh.getAndSet(false)) memo = Judge.freshStart(memo, now)
    val peer = if (!asked) Peer.NOT_ASKED else if (answer != null) Peer.REPLIED else Peer.SILENT
    val verdict = Judge.next(memo, Reading(now, view.tunnel, view.online, peer), resting)
    memo = verdict.memo

    publish(verdict.face, answer, view, restLeft)
    verdict.note?.let { tell(it, peers) }
    when (val move = verdict.move) {
      Move.Rest -> Unit
      is Move.Connect -> Tailscale.connect(this, move.wake)
      Move.Restart -> restart()
    }
    return when {
      resting -> restLeft
      verdict.checkIn == Judge.ROUTINE && store.onScreen -> WATCHED
      verdict.checkIn == Judge.ROUTINE && !power.isInteractive -> ASLEEP
      else -> verdict.checkIn
    }
  }

  private suspend fun restart() {
    store.add(Entry(System.currentTimeMillis(), Happening.RESTARTED, 0))
    Tailscale.disconnect(this)
    withTimeoutOrNull(6_000) { while (net.look().tunnel == Tunnel.UP) delay(200) }
    delay(800)
    Tailscale.connect(this, wake = false)
  }

  private fun publish(face: Face, answer: Peers.Answer?, view: NetWatch.View, restLeft: Long) {
    val now = System.currentTimeMillis()
    val before = store.status.value
    // 끊긴 뒤 다시 켜는 동안은 끊긴 때부터 이어서 센다.
    val same = before.face == face || (before.face in BROKEN && face in BROKEN)
    // 볼 때마다 몇 ms씩 달라지므로, 시계가 바뀐 것이 아니면 앞서 적은 시각을 그대로 둔다.
    val restUntil = if (restLeft == 0L) 0 else (now + restLeft).let { if (abs(it - before.restUntil) < 2_000) before.restUntil else it }
    val reach = if (face == Face.NEEDS_YOU) Tailscale.reach(this) else Reach.OPEN
    val status = Status(face, if (same) before.since else now, restUntil, answer?.millis, answer?.address, view.peers, reach)
    store.saw(now, face)
    store.status.value = status
    if (before.face != face || before.answeredBy != status.answeredBy || before.restUntil != status.restUntil || before.reach != status.reach) {
      getSystemService(NotificationManager::class.java).notify(Notices.ONGOING_ID, Notices.ongoing(this, status, store.peers))
      KeeperTile.refresh(this)
    }
  }

  private fun tell(note: Note, peers: Map<String, String>) {
    val now = System.currentTimeMillis()
    when (note) {
      is Note.Recovered -> {
        // 망을 갈아탈 때 잠깐 끊기는 것까지 적으면 기록이 쓸모없어진다.
        if (!note.byKeeper && note.downFor < Judge.GRACE) return
        store.add(Entry(now, if (note.byKeeper) Happening.REVIVED else Happening.CAME_BACK, note.downFor))
        if (note.byKeeper) Notices.revived(this, note.downFor)
      }
      Note.GaveUp -> {
        store.add(Entry(now, Happening.GAVE_UP, 0))
        Notices.gaveUp(this, store.status.value)
      }
      Note.PeerLost -> {
        store.add(Entry(now, Happening.PEER_LOST, 0))
        Notices.peerLost(this, peers.values.joinToString())
      }
    }
  }

  private fun showOngoing() = startForeground(
    Notices.ONGOING_ID,
    Notices.ongoing(this, store.status.value, store.peers),
    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
  )

  /** 폰이 깊이 잠들거나 서비스가 죽어도 이 알람이 다시 깨운다. */
  private fun setAlarm(wait: Long) {
    val alarms = getSystemService(AlarmManager::class.java)
    val at = SystemClock.elapsedRealtime() + wait
    if (alarms.canScheduleExactAlarms()) {
      alarms.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, wakeUp())
    } else {
      alarms.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, wakeUp())
    }
  }

  private fun wakeUp(): PendingIntent =
    PendingIntent.getForegroundService(this, 1, intent(this, LOOK), PendingIntent.FLAG_IMMUTABLE)

  companion object {
    const val LOOK = "com.jeiel85.tailkeeper.LOOK"
    const val REST = "com.jeiel85.tailkeeper.REST"
    const val RESUME = "com.jeiel85.tailkeeper.RESUME"
    private const val ASLEEP = 15 * 60_000L
    private const val WATCHED = 10_000L
    private const val SHORT = 30_000L
    private val BROKEN = setOf(Face.DOWN, Face.RECOVERING, Face.NEEDS_YOU)

    fun intent(context: Context, action: String) = Intent(context, KeeperService::class.java).setAction(action)

    fun start(context: Context, action: String = LOOK) {
      context.startForegroundService(intent(context, action))
    }

    fun stop(context: Context) {
      context.stopService(Intent(context, KeeperService::class.java))
    }
  }
}
