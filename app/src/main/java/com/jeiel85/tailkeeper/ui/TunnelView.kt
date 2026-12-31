package com.jeiel85.tailkeeper.ui

import android.animation.ValueAnimator
import android.content.Context
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.PowerManager
import android.util.Log
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Constraints
import com.jeiel85.tailkeeper.R
import com.jeiel85.tailkeeper.core.Face
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.min

/** 상태 하나가 터널에서 어떻게 보이는지. [lead]는 앞차가 얼마나 가까운지(0이면 없음), [speed]는 1초에 지나는 조명 수 */
private data class Scene(val wave: Float, val power: Float, val sparse: Float, val lead: Float, val alarm: Float, val speed: Float)

private const val ALL = 100f

private fun sceneOf(face: Face?) = when (face) {
  null -> Scene(0f, 0f, 0f, 0f, 0f, 0f)
  Face.CONNECTED -> Scene(ALL, 1f, 0f, 1f, 0f, 0.9f)
  Face.QUIET -> Scene(ALL, 0.6f, 0f, 0.35f, 0f, 0.3f)
  Face.DOWN, Face.NEEDS_YOU -> Scene(0f, 0f, 0f, 0f, 1f, 0f)
  Face.RECOVERING -> Scene(90f, 1f, 0f, 0f, 0f, 0f)
  Face.OFFLINE, Face.OTHER_VPN, Face.PAUSED -> Scene(ALL, 0.8f, 1f, 0f, 0f, 0f)
}

/** 초당 30번만 그린다. 천천히 흐르는 빛이라 더 그려도 차이가 없고 전기만 쓴다. */
private const val FRAME = 33_000_000L

/** 메모리가 모자라 그림을 열지 못하면 null. 그때는 장면 없이 글과 단추만 보인다. */
private fun load(resources: Resources): RuntimeShader? = try {
  read(resources)
} catch (e: OutOfMemoryError) {
  Log.e("TunnelView", "메모리가 모자라 장면을 그리지 않음", e)
  null
} catch (e: RuntimeException) {
  Log.e("TunnelView", "그림이나 셰이더를 읽지 못해 장면을 그리지 않음", e)
  null
}

private fun read(resources: Resources): RuntimeShader {
  val shader = RuntimeShader(resources.openRawResource(R.raw.tunnel).bufferedReader().use { it.readText() })
  val options = BitmapFactory.Options().apply {
    inScaled = false
    inPreferredConfig = Bitmap.Config.HARDWARE
  }
  fun art(name: String, id: Int) {
    val bitmap = checkNotNull(BitmapFactory.decodeResource(resources, id, options)) { "$name 그림을 열지 못함" }
    shader.setInputShader(name, BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { filterMode = BitmapShader.FILTER_MODE_LINEAR })
  }
  art("uLit", R.drawable.tunnel_lit)
  art("uDark", R.drawable.tunnel_dark)
  art("uCar", R.drawable.tunnel_car)
  art("uGlow", R.drawable.tunnel_glow)
  return shader
}

/** 폰이 뜨거워졌는지. 등록하면 시스템이 지금 상태부터 알려 준다. */
@Composable
private fun rememberHot(context: Context): Boolean {
  var hot by remember { mutableStateOf(false) }
  DisposableEffect(context) {
    val power = context.getSystemService(PowerManager::class.java)
    val listener = PowerManager.OnThermalStatusChangedListener { hot = it >= PowerManager.THERMAL_STATUS_MODERATE }
    power.addThermalStatusListener(listener)
    onDispose { power.removeThermalStatusListener(listener) }
  }
  return hot
}

@Composable
fun TunnelView(face: Face?, flowing: Boolean, modifier: Modifier = Modifier) {
  val context = LocalContext.current
  val loaded by produceState<RuntimeShader?>(null) { value = withContext(Dispatchers.Default) { load(context.resources) } }
  val shader = loaded ?: return
  val brush = remember { ShaderBrush(shader) }
  val moving = remember { ValueAnimator.areAnimatorsEnabled() }
  val hot = rememberHot(context)
  // 뜨거우면 달리기를 멈추고, 멈춘 장면은 다시 그리지 않는다.
  val target = sceneOf(face).let { if (hot) it.copy(speed = 0f) else it }
  val wave = remember { Animatable(target.wave) }
  val power = remember { Animatable(target.power) }
  val sparse = remember { Animatable(target.sparse) }
  val lead = remember { Animatable(target.lead) }
  val alarm = remember { Animatable(target.alarm) }
  val speed = remember { Animatable(target.speed) }
  val scene by rememberUpdatedState(target)
  val still by rememberUpdatedState(hot)
  var go by remember { mutableFloatStateOf(1f) }
  var clock by remember { mutableFloatStateOf(0f) }
  var drawn by remember { mutableLongStateOf(0L) }

  LaunchedEffect(face, hot) {
    if (!moving) {
      wave.snapTo(target.wave); power.snapTo(target.power); sparse.snapTo(target.sparse)
      lead.snapTo(target.lead); alarm.snapTo(target.alarm); speed.snapTo(0f)
      return@LaunchedEffect
    }
    coroutineScope {
      launch { power.animateTo(target.power, tween(500)) }
      launch { sparse.animateTo(target.sparse, tween(900)) }
      launch { alarm.animateTo(target.alarm, tween(900)) }
      launch { speed.animateTo(target.speed, tween(2_600, easing = FastOutSlowInEasing)) }
      launch {
        // 터널이 다 켜진 뒤에 앞차를 따라잡는다. 멀어질 때는 바로 사라진다.
        if (target.lead > lead.value) lead.animateTo(target.lead, tween(3_600, delayMillis = 900, easing = LinearOutSlowInEasing))
        else lead.animateTo(target.lead, tween(900))
      }
      launch {
        // 되풀이하는 동안은 계속 다시 그리므로, 뜨거우면 켜진 채로 세워 둔다.
        if (face == Face.RECOVERING && !hot) {
          wave.snapTo(0f)
          wave.animateTo(target.wave, infiniteRepeatable(tween(2_800, easing = Farther), RepeatMode.Restart))
        } else {
          // 가까운 조명부터 출구 쪽으로 켜진다.
          wave.animateTo(target.wave, tween(1_800, easing = FastOutSlowInEasing))
        }
      }
    }
  }
  LaunchedEffect(moving, flowing) {
    if (!moving || !flowing) return@LaunchedEffect
    var last = withFrameNanos { it }
    while (true) {
      withFrameNanos { frame ->
        if (frame - last >= FRAME) {
          val dt = ((frame - last) / 1e9f).coerceAtMost(0.1f)
          last = frame
          // 멈출 때는 다음 조명 자리에 맞춰 선다. 두 겹이 정확히 포개져 가장 선명한 자리다.
          // 세 개에 하나만 켤 때는 켜진 조명이 바로 앞에 오는 자리까지 간다.
          var stop = ceil(go)
          while (scene.sparse > 0f && stop % 3f != 1f) stop++
          val rest = stop - go
          val step = dt * speed.value
          go = (go + if (scene.speed == 0f) min(rest, maxOf(step, rest * dt * 1.6f, dt * 0.01f)) else step) % LOOP
          // 다 멈춘 뒤에는 깜빡이는 비상등만 계속 그린다. 상태가 바뀌면 그 변화가 알아서 다시 그리게 한다.
          val parked = scene.speed == 0f && rest == 0f
          if (!parked || (scene.alarm > 0f && !still)) {
            clock = (clock + dt) % CLOCK_LOOP
            drawn = frame
          }
        }
      }
    }
  }

  Canvas(modifier.drawAtMost(DETAIL)) {
    // 이 값이 바뀔 때만 다시 그린다.
    drawn
    shader.setFloatUniform("uSize", size.width, size.height)
    shader.setFloatUniform("uGo", go)
    shader.setFloatUniform("uSpeed", (speed.value / 0.9f).coerceAtMost(1f))
    shader.setFloatUniform("uClock", clock)
    shader.setFloatUniform("uWave", wave.value)
    shader.setFloatUniform("uPower", power.value)
    shader.setFloatUniform("uSparse", sparse.value)
    shader.setFloatUniform("uLead", lead.value)
    shader.setFloatUniform("uTail", 1f)
    shader.setFloatUniform("uAlarm", alarm.value)
    drawRect(brush)
  }
}

/** 짧은 변이 [side]픽셀을 넘는 화면에서는 작게 그려 늘린다. 그림보다 촘촘히 그려도 선명해지지 않고 GPU만 더 쓴다. */
private fun Modifier.drawAtMost(side: Int) = layout { measurable, constraints ->
  val shrink = min(1f, side / min(constraints.maxWidth, constraints.maxHeight).toFloat())
  val small = measurable.measure(Constraints.fixed((constraints.maxWidth * shrink).toInt(), (constraints.maxHeight * shrink).toInt()))
  layout(constraints.maxWidth, constraints.maxHeight) {
    small.placeWithLayer(0, 0) {
      transformOrigin = TransformOrigin(0f, 0f)
      scaleX = constraints.maxWidth / small.width.toFloat()
      scaleY = constraints.maxHeight / small.height.toFloat()
      compositingStrategy = CompositingStrategy.Offscreen
    }
  }
}

private const val DETAIL = 1080

/** 깊이로는 점점 빨라져야 화면에서는 고르게 멀어져 보인다. */
private val Farther = Easing { (exp(4f * it) - 1f) / (exp(4f) - 1f) }

/** 두 겹이 번갈아 비치는 순서(2)와 세 개에 하나씩 켜는 순서(3)가 모두 이어지는 거리 */
private const val LOOP = 60f

/** 셰이더 안의 흔들림이 모두 처음으로 돌아오는 시간 */
private const val CLOCK_LOOP = (2 * Math.PI * 10).toFloat()
