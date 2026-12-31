package com.jeiel85.tailkeeper.ui

import android.animation.ValueAnimator
import android.graphics.RuntimeShader
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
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
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/** 상태 하나가 터널에서 어떻게 보이는지 */
private data class Scene(val wave: Float, val power: Float, val sparse: Float, val alarm: Float, val speed: Float)

private const val ALL = 60f

private fun sceneOf(face: Face?) = when (face) {
  null -> Scene(0f, 0f, 0f, 0f, 0f)
  Face.CONNECTED -> Scene(ALL, 1f, 0f, 0f, 1.5f)
  Face.QUIET -> Scene(14f, 0.8f, 0f, 0.35f, 0.25f)
  Face.DOWN, Face.NEEDS_YOU -> Scene(0f, 0f, 0f, 1f, 0f)
  Face.RECOVERING -> Scene(22f, 1f, 0f, 0.3f, 0f)
  Face.OFFLINE, Face.OTHER_VPN, Face.PAUSED -> Scene(ALL, 1f, 1f, 0f, 0f)
}

/** 초당 30번만 그린다. 천천히 흐르는 빛이라 더 그려도 차이가 없고 전기만 쓴다. */
private const val FRAME = 33_000_000L

@Composable
fun TunnelView(face: Face?, flowing: Boolean, modifier: Modifier = Modifier) {
  val context = LocalContext.current
  val shader = remember { RuntimeShader(context.resources.openRawResource(R.raw.tunnel).bufferedReader().use { it.readText() }) }
  val brush = remember { ShaderBrush(shader) }
  val moving = remember { ValueAnimator.areAnimatorsEnabled() }
  val target = sceneOf(face)
  val wave = remember { Animatable(target.wave) }
  val power = remember { Animatable(target.power) }
  val sparse = remember { Animatable(target.sparse) }
  val alarm = remember { Animatable(target.alarm) }
  val speed = remember { Animatable(target.speed) }
  val speedNow by rememberUpdatedState(speed)
  var go by remember { mutableFloatStateOf(11f) }
  var clock by remember { mutableFloatStateOf(0f) }
  var drawn by remember { mutableLongStateOf(0L) }

  LaunchedEffect(face) {
    if (!moving) {
      wave.snapTo(target.wave); power.snapTo(target.power); sparse.snapTo(target.sparse); alarm.snapTo(target.alarm); speed.snapTo(0f)
      return@LaunchedEffect
    }
    coroutineScope {
      launch { power.animateTo(target.power, tween(500)) }
      launch { sparse.animateTo(target.sparse, tween(900)) }
      launch { alarm.animateTo(target.alarm, tween(500)) }
      launch { speed.animateTo(target.speed, tween(2_600, easing = FastOutSlowInEasing)) }
      launch {
        if (face == Face.RECOVERING) {
          wave.snapTo(0f)
          wave.animateTo(target.wave, infiniteRepeatable(tween(2_800, easing = LinearEasing), RepeatMode.Restart))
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
          go = (go + dt * speedNow.value) % LOOP
          clock = (clock + dt) % CLOCK_LOOP
          drawn = frame
        }
      }
    }
  }

  Canvas(modifier.drawSmall()) {
    // 이 값이 바뀔 때만 다시 그린다.
    drawn
    shader.setFloatUniform("uSize", size.width, size.height)
    shader.setFloatUniform("uGo", go)
    shader.setFloatUniform("uClock", clock)
    shader.setFloatUniform("uWave", wave.value)
    shader.setFloatUniform("uPower", power.value)
    shader.setFloatUniform("uSparse", sparse.value)
    shader.setFloatUniform("uAlarm", alarm.value)
    drawRect(brush)
  }
}

/** 작게 그려 화면 크기로 늘린다. 안개 낀 그림이라 차이가 보이지 않고 GPU가 할 일은 3분의 1로 준다. */
private fun Modifier.drawSmall() = layout { measurable, constraints ->
  val small = measurable.measure(Constraints.fixed((constraints.maxWidth * DETAIL).toInt(), (constraints.maxHeight * DETAIL).toInt()))
  layout(constraints.maxWidth, constraints.maxHeight) {
    small.placeWithLayer(0, 0) {
      transformOrigin = TransformOrigin(0f, 0f)
      scaleX = constraints.maxWidth / small.width.toFloat()
      scaleY = constraints.maxHeight / small.height.toFloat()
      compositingStrategy = CompositingStrategy.Offscreen
    }
  }
}

private const val DETAIL = 0.6f

/** 조명 간격(2.6)·이음매(1.7)·차선이 모두 맞아떨어지고, 세 개에 하나씩 켜는 순서도 이어지는 거리 */
private const val LOOP = 2.6f * 3 * 17

/** 경광등이 한 바퀴 도는 시간의 배수 */
private const val CLOCK_LOOP = (2 * Math.PI / 2.6 * 40).toFloat()
