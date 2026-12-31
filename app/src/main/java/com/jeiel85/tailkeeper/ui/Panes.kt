package com.jeiel85.tailkeeper.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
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
import com.jeiel85.tailkeeper.core.Face
import com.jeiel85.tailkeeper.net.Peers
import com.jeiel85.tailkeeper.service.KeeperService

private val Body = TextStyle(Ink, 17.sp, FontWeight.Medium, lineHeight = 24.sp)
private val Small = TextStyle(Faint, 14.sp, lineHeight = 20.sp)

@Composable
private fun PaneTitle(title: String, back: () -> Unit) = Row(Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
  Text(title, Modifier.weight(1f).semantics { heading() }, style = TextStyle(Ink, 34.sp, FontWeight.Bold, letterSpacing = (-0.03).em))
  TextButton("닫기", back)
}

@Composable
internal fun LogPane(store: Store, back: () -> Unit) {
  val entries by store.entries.collectAsStateWithLifecycle()
  val days = remember(entries) { entries.asReversed().groupBy { Words.day(it.at) }.toList() }
  Column(Modifier.fillMaxSize().background(Dark.copy(alpha = 0.84f)).safeDrawingPadding().padding(horizontal = 28.dp)) {
    PaneTitle("기록", back)
    if (entries.isEmpty()) Text("끊긴 적이 없습니다", Modifier.padding(top = 12.dp), style = Small)
    LazyColumn(Modifier.widthIn(max = 560.dp), contentPadding = PaddingValues(bottom = 32.dp)) {
      days.forEach { (day, list) ->
        item(key = day) { Text(day, Modifier.padding(top = 24.dp, bottom = 6.dp).semantics { heading() }, style = TextStyle(Lamp, 15.sp, FontWeight.SemiBold)) }
        items(list.size) { i ->
          val e = list[i]
          Row(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
            Text(Words.clock(e.at), Modifier.width(104.dp), style = Small.copy(fontFeatureSettings = "tnum", fontSize = 15.sp, lineHeight = 24.sp))
            Column {
              Text(Words.entry(e), style = Body)
              if (e.length > 0) Text("${Words.length(e.length)} 동안 끊김", style = Small)
            }
          }
        }
      }
    }
  }
}

@Composable
internal fun SetupPane(store: Store, status: Status, steps: List<Step>, back: () -> Unit) {
  val context = LocalContext.current
  var watching by remember { mutableStateOf(store.watching) }
  Column(Modifier.fillMaxSize().background(Dark.copy(alpha = 0.84f)).safeDrawingPadding().verticalScroll(rememberScrollState()).padding(horizontal = 28.dp)) {
    if (watching) PaneTitle("설정", back)
    else Text("테일 지킴이", Modifier.padding(top = 36.dp, bottom = 8.dp).semantics { heading() }, style = TextStyle(Ink, 34.sp, FontWeight.Bold, letterSpacing = (-0.03).em))
    Column(Modifier.widthIn(max = 560.dp)) {
      Row(
        Modifier.fillMaxWidth().toggleable(watching, role = Role.Switch) { on ->
          watching = on
          store.watching = on
          if (on) KeeperService.start(context) else KeeperService.stop(context)
        }.padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(Modifier.weight(1f).padding(end = 16.dp)) {
          Text("Tailscale 지켜보기", style = Body)
          Text("꺼지면 다시 켭니다. 재부팅해도 이어서 지켜봅니다.", style = Small)
        }
        Switch(watching, null, colors = SwitchDefaults.colors(checkedTrackColor = Lamp, checkedThumbColor = Dark, uncheckedTrackColor = Dark, uncheckedBorderColor = Faint, uncheckedThumbColor = Faint))
      }

      val left = steps.filter { !it.done }
      if (left.isNotEmpty()) {
        Heading("필요한 설정")
        left.forEach { step ->
          Column(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = step.open).padding(vertical = 12.dp)) {
            Text(step.title, style = Body.copy(color = Lamp))
            Text(step.why, style = Small)
          }
        }
      }

      Heading("통신을 확인할 기기")
      Text("켜져 있는데 통신이 안 되는 경우를 잡아냅니다. 늘 켜 두는 기기를 고르세요.", style = Small)
      Spacer(Modifier.height(6.dp))
      PeerPicker(store, status)

      Heading("재부팅에 대비")
      Column(Modifier.fillMaxWidth().clickable(role = Role.Button) { openVpnSettings(context) }.padding(vertical = 12.dp)) {
        Text("상시 사용 VPN 켜기", style = Body.copy(color = Lamp))
        Text("Tailscale 옆 톱니바퀴에서 켭니다. ‘VPN 없이 연결 차단’은 끈 채로 두세요. 켜 두면 Tailscale이 멈췄을 때 인터넷도 끊깁니다.", style = Small)
      }
      Text(
        "개인정보처리방침",
        Modifier.padding(top = 20.dp).clickable(role = Role.Button) { openPrivacy(context) }.padding(vertical = 14.dp),
        style = Small,
      )
      Spacer(Modifier.height(26.dp))
    }
  }
}

@Composable
private fun Heading(text: String) = Text(text, Modifier.padding(top = 28.dp, bottom = 6.dp).semantics { heading() }, style = TextStyle(Ink, 20.sp, FontWeight.Bold))

@Composable
private fun PeerPicker(store: Store, status: Status) {
  val context = LocalContext.current
  var chosen by remember { mutableStateOf(store.peers) }
  var names by remember { mutableStateOf(emptyMap<String, String>()) }
  LaunchedEffect(status.around) {
    // 이름을 모두 찾은 뒤 한꺼번에 보여 준다. 하나씩 바꾸면 순서가 움직여 엉뚱한 줄을 누르게 된다.
    names = names + Peers.names(status.around.filter { it !in names })
  }
  val found = status.around.all { it in names }
  val all = if (found) (chosen.keys + status.around).distinct().sortedBy { names[it] ?: chosen[it] ?: it } else emptyList()
  if (all.isEmpty()) {
    val why = when {
      !found -> "기기 이름을 찾는 중입니다."
      status.face == null -> "지켜보기를 켜면 기기 목록이 나옵니다."
      else -> "Tailscale이 연결되면 기기 목록이 나옵니다."
    }
    Text(why, Modifier.padding(vertical = 10.dp), style = Body)
  }
  all.forEach { address ->
    val name = names[address] ?: chosen[address] ?: address
    val on = address in chosen
    Row(
      Modifier.fillMaxWidth().heightIn(min = 52.dp).toggleable(on, role = Role.Checkbox) { add ->
        chosen = if (add) chosen + (address to name) else chosen - address
        store.peers = chosen
        KeeperService.start(context)
      },
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(name, Modifier.weight(1f), style = Body)
      if (on && status.answeredBy == address && status.face == Face.CONNECTED) Text("${status.latency}ms", Modifier.padding(end = 10.dp), style = Small)
      Checkbox(on, null, colors = CheckboxDefaults.colors(checkedColor = Lamp, checkmarkColor = Dark, uncheckedColor = Faint))
    }
  }
}
