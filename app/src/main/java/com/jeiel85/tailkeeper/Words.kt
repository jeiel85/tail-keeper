package com.jeiel85.tailkeeper

import com.jeiel85.tailkeeper.core.Face
import com.jeiel85.tailkeeper.core.Reach
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 화면과 알림에 같은 말을 쓰기 위한 문구 */
object Words {
  fun title(face: Face?) = when (face) {
    null -> "지켜보지 않음"
    Face.CONNECTED -> "연결됨"
    Face.QUIET -> "응답 없음"
    Face.DOWN -> "끊김"
    Face.RECOVERING -> "다시 켜는 중"
    Face.NEEDS_YOU -> "켜지지 않음"
    Face.OFFLINE -> "인터넷 없음"
    Face.OTHER_VPN -> "다른 VPN 사용 중"
    Face.PAUSED -> "쉬는 중"
  }

  fun detail(status: Status, peers: Map<String, String>, now: Long): String = when (status.face) {
    null -> "꺼져도 다시 켜지 않습니다"
    Face.CONNECTED -> listOfNotNull(
      length(now - status.since),
      status.answeredBy?.let { "${peers[it] ?: it} ${status.latency}ms" },
    ).joinToString("  ·  ")
    Face.QUIET -> "${peers.values.joinToString()}에 닿지 않습니다"
    Face.DOWN, Face.RECOVERING -> "${length(now - status.since)}째 끊김"
    Face.NEEDS_YOU -> when (status.reach) {
      Reach.OPEN -> "Tailscale을 열어 로그인을 확인하세요"
      Reach.NOT_INSTALLED -> "Tailscale이 없거나 사용 중지되어 있습니다"
      Reach.CLOSED -> "Tailscale을 열어 직접 켜세요. 설치된 버전은 이 앱이 켤 수 없습니다"
    }
    Face.OFFLINE -> "인터넷이 돌아오면 확인합니다"
    Face.OTHER_VPN -> "그 VPN을 끄면 다시 켭니다"
    Face.PAUSED -> "${clock(status.restUntil)}에 다시 켭니다"
  }

  fun entry(e: Entry) = when (e.what) {
    Happening.REVIVED -> "다시 켰습니다"
    Happening.CAME_BACK -> "저절로 돌아왔습니다"
    Happening.RESTARTED -> "통신이 안 돼 껐다 켰습니다"
    Happening.GAVE_UP -> "다섯 번 시도했지만 켜지지 않았습니다"
    Happening.PEER_LOST -> "껐다 켜도 기기가 답하지 않습니다"
    Happening.REST -> "1시간 쉬기 시작했습니다"
  }

  fun length(ms: Long): String {
    val s = ms.coerceAtLeast(0) / 1000
    return when {
      s < 60 -> "${s}초"
      s < 3600 -> "${s / 60}분"
      s < 86_400 -> "${s / 3600}시간 ${s % 3600 / 60}분"
      else -> "${s / 86_400}일 ${s % 86_400 / 3600}시간"
    }
  }

  fun clock(at: Long): String = SimpleDateFormat("a h:mm", Locale.KOREAN).format(Date(at))

  fun day(at: Long): String = SimpleDateFormat("M월 d일 EEEE", Locale.KOREAN).format(Date(at))
}
