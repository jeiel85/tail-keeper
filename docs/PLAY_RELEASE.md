# Play 출시

| 항목 | 값 |
|---|---|
| 앱 이름 / 기본 언어 | 테일 지킴이 - VPN 자동 재연결 / 한국어(ko-KR) |
| 패키지 | `com.jeiel85.tailkeeper` |
| 유형 / 카테고리 / 가격 | 앱 / 도구 / 무료 |
| 광고 / 광고 ID | 없음 / 사용 안 함 |
| 앱 액세스 권한 | 제한 있음: 기능을 보려면 Tailscale 앱에 로그인돼 있어야 한다(이 앱에는 계정이 없다) |
| 데이터 보안 | 개발자가 수집하거나 공유하는 데이터 없음 |
| 타겟층 | 18세 이상 |
| 개인정보처리방침 | https://jeiel85.github.io/tail-keeper/privacy.html (원본 `docs/privacy.html`) |
| 스토어 글·그림 | `store/listing`, `store/*.png`, `store/screenshots` |

## 포그라운드 서비스 신고 (`specialUse`)

> The app's only function is to watch the Tailscale VPN tunnel and reconnect it when it drops or stops responding.
> The user starts and stops it with one switch, and an ongoing notification is shown while it runs.
> It must keep running because the connection can drop at any moment, including when the app is closed, and a delayed
> restart would leave the phone disconnected from the user's own devices. No other foreground service type covers this:
> the app is not a VPN itself and does not transfer data.

시연 영상: https://jeiel85.github.io/tail-keeper/foreground-service.mp4

## 권한 설명

- 배터리 제한 해제 요청: 절전이 서비스를 멈추면 앱의 하나뿐인 기능이 동작하지 않는다. 사용자가 설정 목록에서 직접 누를 때만 묻는다.
- 다른 앱 위에 표시: 화면에 띄우는 것은 없다. 절전으로 잠든 Tailscale을 뒤에서 깨울 때만 쓴다.

## 올리는 법

`play-publish` 스킬로 `app/build/outputs/bundle/playRelease/app-play-release.aab`를 비공개 테스트(`alpha`)에 올린다.
