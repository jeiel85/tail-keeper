# Play 출시

| 항목 | 값 |
|---|---|
| 앱 이름 / 기본 언어 | 테일라이트 - VPN 자동 재연결 / 한국어(ko-KR) |
| 패키지 | `com.jeiel85.tailkeeper` |
| 유형 / 카테고리 / 가격 | 앱 / 도구 / 무료 |
| 광고 / 광고 ID | 없음 / 사용 안 함 |
| 로그인 세부정보 | 제한된 부분 없음: 이 앱에는 로그인이 없고 모든 화면이 열린다. "예"를 고르면 적은 정보로 모든 기능을 볼 수 있다고 확인해야 하는데, 심사자에게 줄 Tailscale 계정이 없어 고를 수 없다. Tailscale이 필요하다는 점은 포그라운드 서비스 신고에 적는다 |
| 데이터 보안 | 개발자가 수집하거나 공유하는 데이터 없음 |
| 타겟층 | 18세 이상 |
| 개인정보처리방침 | https://jeiel85.github.io/tail-keeper/privacy.html (원본 `docs/privacy.html`) |
| 스토어 글·그림 | `store/listing`, `store/*.png`, `store/screenshots` |

## 포그라운드 서비스 신고 (`specialUse`)

콘솔에 낸 글(2027-01-01):

> The app's only function is to watch the Tailscale VPN tunnel and reconnect it when it drops or stops responding. The user starts and stops it with one switch, and an ongoing notification is shown while it runs. The connection can drop at any moment, including when the app is closed, so the service cannot be paused or delayed: the phone would stay disconnected from the user's own devices. The Tailscale app must be installed and signed in. The app is not a VPN and transfers no data.

시연 영상: https://jeiel85.github.io/tail-keeper/foreground-service.mp4

## 권한 설명

- 배터리 제한 해제 요청: 절전이 서비스를 멈추면 앱의 하나뿐인 기능이 동작하지 않는다. 사용자가 설정 목록에서 직접 누를 때만 묻는다.
- 다른 앱 위에 표시: 화면에 띄우는 것은 없다. 절전으로 잠든 Tailscale을 뒤에서 깨울 때만 쓴다.

## 올리는 법

`play-publish` 스킬로 `app/build/outputs/bundle/playRelease/app-play-release.aab`를 비공개 테스트(`alpha`)에 올린다.

"디버그 기호가 업로드되지 않았다"는 경고는 그대로 둔다. 네이티브 코드는 Compose에 딸려 오는 `libandroidx.graphics.path.so` 하나뿐이고,
배포한 쪽에서 이미 기호를 벗겨 올릴 것이 없다. 심사를 막지 않는다.

## 진행 상태 (2027-01-01)

- Play 앱 ID `4973365217047914457`. 비공개 테스트(`alpha`)에 4 (0.2.0)가 게시됐고, 같은 날 5 (0.2.1)를 검토에 보냈다. 국가는 대한민국, 테스터는 `sitdory-tester` 그룹이다.
- 방침과 시연 영상은 `jeiel85.github.io` 저장소의 `tail-keeper/`에 있다. 바꾼 뒤에는 그 저장소에서 `gh workflow run update-portfolio.yml`을 돌려야 공개된다.
- 정식 출시는 하지 않았다.
