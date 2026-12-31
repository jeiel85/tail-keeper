package com.jeiel85.tailkeeper.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jeiel85.tailkeeper.Status
import com.jeiel85.tailkeeper.Store
import com.jeiel85.tailkeeper.Words
import com.jeiel85.tailkeeper.core.Diary
import com.jeiel85.tailkeeper.core.Face
import com.jeiel85.tailkeeper.core.Turn
import com.jeiel85.tailkeeper.service.KeeperService
import kotlinx.coroutines.delay

internal val Ink = Color(0xFFF4EFE8)
internal val Faint = Ink.copy(alpha = 0.66f)
internal val Lamp = Color(0xFFFFDDB0)
internal val Dark = Color(0xFF07080B)

/** 끊겨 있던 시간의 꺼진 조명 */
private val Off = Color(0xFF2B2C31)

/** 글자 뒤만 어둡게 눌러 읽히게 한다. */
private val Shade = Brush.verticalGradient(0f to Dark.copy(alpha = 0.84f), 0.17f to Dark.copy(alpha = 0.66f), 0.25f to Dark.copy(alpha = 0.26f), 0.38f to Color.Transparent, 0.60f to Color.Transparent, 0.78f to Dark.copy(alpha = 0.69f), 1f to Dark.copy(alpha = 0.93f))
private val SideShade = Brush.horizontalGradient(0f to Dark.copy(alpha = 0.90f), 0.28f to Dark.copy(alpha = 0.76f), 0.44f to Dark.copy(alpha = 0.40f), 0.58f to Color.Transparent)

internal enum class Pane { HOME, LOG, SETUP }

@Composable
fun KeeperScreen(store: Store) {
  val status by store.status.collectAsStateWithLifecycle()
  val turns by store.turns.collectAsStateWithLifecycle()
  var pane by rememberSaveable { mutableStateOf(if (store.watching) Pane.HOME else Pane.SETUP) }
  val steps = rememberSteps(store)
  var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
  LaunchedEffect(Unit) {
    while (true) {
      now = System.currentTimeMillis()
      delay(1_000)
    }
  }
  BackHandler(pane != Pane.HOME && store.watching) { pane = Pane.HOME }

  Box(Modifier.fillMaxSize().background(Dark)) {
    TunnelView(status.face, flowing = pane == Pane.HOME, Modifier.fillMaxSize())
    AnimatedVisibility(pane == Pane.HOME, enter = fadeIn(tween(250)), exit = fadeOut(tween(150))) {
      Home(status, store.peers, turns, now, unfinished = steps.count { !it.done }, open = { pane = it })
    }
    AnimatedVisibility(pane != Pane.HOME, enter = fadeIn(tween(250)), exit = fadeOut(tween(150))) {
      Crossfade(pane, label = "pane") {
        when (it) {
          Pane.LOG -> LogPane(store) { pane = Pane.HOME }
          Pane.SETUP -> SetupPane(store, status, steps) { pane = Pane.HOME }
          Pane.HOME -> Spacer(Modifier.fillMaxSize())
        }
      }
    }
  }
}

@Composable
private fun Home(status: Status, peers: Map<String, String>, turns: List<Turn>, now: Long, unfinished: Int, open: (Pane) -> Unit) {
  val context = LocalContext.current
  BoxWithConstraints(Modifier.fillMaxSize()) {
    // 가로 화면은 앞차가 오른쪽에 서므로 글과 단추를 왼쪽에 모은다. 셰이더(tunnel.agsl)의 wide와 같은 기준이다.
    val wide = maxWidth > maxHeight
    val low = maxHeight < 480.dp
    val column = if (wide) Modifier.fillMaxHeight().width(maxOf(maxWidth * 0.46f, 400.dp)) else Modifier.fillMaxSize()
    Box(Modifier.fillMaxSize().background(if (wide) SideShade else Shade))
    Column(column.safeDrawingPadding().padding(horizontal = 28.dp)) {
      Spacer(Modifier.height(if (low) 12.dp else 36.dp))
      val title = if (low) 38.sp else 46.sp
      Text(
        Words.title(status.face),
        Modifier.semantics { heading(); liveRegion = LiveRegionMode.Polite },
        style = TextStyle(Ink, title, FontWeight.Bold, letterSpacing = (-0.03).em, lineHeight = title * 1.13f),
      )
      Spacer(Modifier.height(6.dp))
      Text(Words.detail(status, peers, now), style = TextStyle(Ink, 17.sp, FontWeight.Medium, fontFeatureSettings = "tnum", lineHeight = 24.sp, shadow = Shadow(Dark, blurRadius = 24f)))
      Spacer(Modifier.weight(1f))
      Column(Modifier.widthIn(max = 560.dp)) {
        if (unfinished > 0) {
          Text(
            "설정 ${unfinished}개 남음",
            Modifier.clip(CircleShape).clickable(role = Role.Button) { open(Pane.SETUP) }.heightIn(min = 48.dp).padding(vertical = 12.dp),
            style = TextStyle(Lamp, 16.sp, FontWeight.SemiBold),
          )
          Spacer(Modifier.height(8.dp))
        }
        DayOfLamps(turns, now)
        Spacer(Modifier.height(if (low) 14.dp else 28.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
          val resting = status.face == null || status.face == Face.PAUSED
          Text(
            if (resting) "지금 켜기" else "1시간 끄기",
            Modifier.clip(CircleShape).background(Ink).clickable(role = Role.Button) {
              KeeperService.start(context, if (resting) KeeperService.RESUME else KeeperService.REST)
            }.padding(horizontal = 26.dp, vertical = 15.dp),
            style = TextStyle(Dark, 17.sp, FontWeight.Bold),
          )
          Spacer(Modifier.weight(1f))
          TextButton("기록") { open(Pane.LOG) }
          TextButton("설정") { open(Pane.SETUP) }
        }
      }
      Spacer(Modifier.height(if (low) 8.dp else 24.dp))
    }
  }
}

@Composable
internal fun TextButton(label: String, onClick: () -> Unit) = Text(
  label,
  Modifier.clip(CircleShape).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 16.dp, vertical = 15.dp),
  style = TextStyle(Ink, 17.sp, FontWeight.SemiBold),
)

/** 지난 하루를 30분에 하나씩, 조명 48개로 보여 준다. */
@Composable
private fun DayOfLamps(turns: List<Turn>, now: Long) {
  val minute = now / 60_000
  val lamps = remember(turns, minute) { Diary.lamps(turns, now) }
  val share = remember(turns, minute) { Diary.share(turns, now - 86_400_000L, now) }
  val percent = share?.let { if (it > 0.999f) "100%" else "%.1f%%".format(it * 100) }
  Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
    Text("지난 24시간", style = TextStyle(Faint, 14.sp))
    Spacer(Modifier.weight(1f))
    if (percent != null) Text("$percent 연결", style = TextStyle(Ink, 14.sp, FontWeight.SemiBold, fontFeatureSettings = "tnum"))
  }
  Spacer(Modifier.height(12.dp))
  Canvas(
    Modifier.fillMaxWidth().height(26.dp).semantics {
      contentDescription = if (percent == null) "지난 24시간 기록 없음" else "지난 24시간 중 $percent 연결"
    },
  ) {
    val step = size.width / lamps.size
    val w = step * 0.62f
    val tall = 14.dp.toPx()
    val top = (size.height - tall) / 2
    val radius = CornerRadius(1.5.dp.toPx())
    lamps.forEachIndexed { i, lit ->
      val x = i * step + (step - w) / 2
      if (lit == null) {
        val dot = 2.dp.toPx()
        drawRoundRect(Ink.copy(alpha = 0.22f), Offset(x + (w - dot) / 2, (size.height - dot) / 2), Size(dot, dot), CornerRadius(dot / 2))
      } else {
        // 조명 둘레로 번지는 빛
        for (ring in 3 downTo 1) {
          val out = ring * 2.dp.toPx()
          drawRoundRect(Lamp.copy(alpha = 0.05f * lit), Offset(x - out, top - out), Size(w + out * 2, tall + out * 2), CornerRadius(radius.x + out))
        }
        drawRoundRect(lerp(Off, Lamp, lit), Offset(x, top), Size(w, tall), radius)
      }
    }
  }
}
