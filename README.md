# 테일라이트

![후미등을 따라 달리는 밤 터널](store/feature.png)

안드로이드 폰에 상주하면서 Tailscale이 꺼지거나 통신이 안 되면 다시 켜는 앱. 루트·ADB·PC·시즈쿠가 필요 없다.
주로 쓰는 기기는 갤럭시 S24다. Tailscale Inc.와 관계없는 개인 앱이다.

윈도우용은 [tailscale-force-connect](https://github.com/jeiel85/tailscale-force-connect)다. 하는 일은 비슷하지만 저장소를 나눴다.
윈도우용은 설치·자동 업데이트가 그 저장소의 '최신 릴리스'를 받아 가므로, 같은 곳에 APK를 릴리스하면 윈도우 쪽 업데이트가 깨진다.
함께 쓰는 코드가 없고 라이선스도 다르다(윈도우용은 MIT, 이 앱은 모든 권리 보유).

## 하는 일

| 상황 | 동작 |
|---|---|
| 터널이 꺼짐 | 8초 뒤 켠다. 안 되면 간격을 늘려 가며 계속 시도한다. 2분 넘게 다섯 번 실패하면 한 번 알린다 |
| 켜져 있는데 고른 기기가 모두 답하지 않음 | 세 번 확인한 뒤 껐다 켠다. 두 번 해도 그대로면 상대가 꺼진 것으로 보고, 답이 올 때까지 다시 끊지 않는다 |
| 재부팅·앱 업데이트 | 이어서 지켜본다 |
| 잠금 해제·망 전환 | 기다리던 시간을 접고 바로 다시 본다 |
| 1시간 끄기(앱·알림·빠른 설정 타일) | Tailscale을 끄고 1시간 뒤 다시 켠다. 그 전에 직접 켜면 쉬기를 끝낸다 |
| 다른 VPN 사용 중, 인터넷 없음 | 건드리지 않고 기다린다 |
| 끝내 켜지지 않음 | 로그인 문제인지, Tailscale이 없는지, 밖에서 켤 입구가 없는 버전인지 가려서 알린다 |

핑은 화면이 켜져 있으면 5분, 꺼져 있으면 15분, 앱을 보고 있으면 10초마다 보낸다.

## 구조

상태 하나를 여러 곳(서비스·화면·알림·타일)이 함께 보고, 화면이 상태를 바꾸는 일은 서비스에 신호를 보내는 것뿐이라
**단방향 상태 흐름(MVVM 계열)**으로 만들었다. MVC는 화면 없이 도는 서비스가 주인공이라 컨트롤러 자리가 애매해 고르지 않았다.
화면이 하나라 별도 ViewModel을 두지 않고 `Store`의 `StateFlow`를 바로 본다.

- `core`: 판단. 안드로이드를 모르므로 기기 없이 시험한다. `Judge`(무엇을 할지), `Tailnet`(주소 구분), `Diary`(하루 기록 계산)
- `net`: 바깥과 닿는 곳. `NetWatch`(망 상태), `Peers`(핑·이름), `Tailscale`(연결·해제 신호)
- `service`: 상주. `KeeperService`(살피고 `Judge`의 결정을 실행), `Notices`, `KeeperTile`, `StartReceiver`
- `ui`: 화면. `TunnelView`가 같은 자리에서 그린 터널 그림(켜짐·정전·앞차·후미등 빛)을 `res/raw/tunnel.agsl` 셰이더로 섞고 흘려 상태를 보여 준다
- `Store`: 설정·기록 저장과 지금 상태

## Tailscale을 켜는 두 가지 방법

1. 브로드캐스트 `com.tailscale.ipn.CONNECT_VPN` → `IPNReceiver`
2. 화면 없는 액티비티 `com.tailscale.ipn.AutomationActivity`. 삼성 절전이 재운 앱은 1번으로 켜지지 않을 수 있어 Tailscale이 따로 만든 입구다.
   뒤에서 액티비티를 열려면 '다른 앱 위에 표시' 권한이 필요하다.

첫 시도는 1번, 다음은 2번으로 번갈아 한다. 둘 다 Tailscale 소스에서 확인한 공개 진입점이며, 이름이 바뀌면 `net/Tailscale.kt`만 고친다.

## 빌드

```powershell
.\gradlew :app:testGithubDebugUnitTest :app:assembleGithubRelease :app:bundlePlayRelease
```

CI(`.github/workflows/check.yml`)는 릴리스 APK를 에뮬레이터에 깔고 `tools/device.py`로 상태마다 돌려 본다.
Tailscale 자리에는 `standin` 모듈을 쓴다. 같은 이름과 입구를 가진 시험용 대역이고, 진짜 VPN 터널을 만들어 핑에 답한다.
답을 안 하거나 켜지지 않는 고장도 흉내 낸다. 에뮬레이터에만 깔고 내보내지 않는다.

장면은 기기 없이 볼 수 있다. 상태마다 한 칸이고, 적지 않은 값은 ‘연결됨’과 같다.

```powershell
python tools\preview.py 나올파일.png 405x878 uGo=0 uWave=5,uLead=0
```

장면 그림의 원본은 `art/plates`에 있다. 고친 뒤 `python tools\plates.py`를 돌리면 앱이 쓰는 그림 네 장이 다시 나온다.

내보내는 곳마다 빌드와 키가 다르다. 기능은 같다.

| 채널 | 결과 | 서명 정보 |
|---|---|---|
| GitHub | APK | `.keystore/release-signing.properties` |
| Google Play | AAB | `.keystore/play-upload-signing.properties` |

`.keystore`는 git에 올리지 않는다. 파일이 없으면 서명하지 않은 결과가 나온다.
서명이 달라 GitHub 판과 Play 판은 서로 덮어 설치할 수 없다. 옮기려면 지우고 다시 설치한다.
Play에 내는 순서와 신고 내용은 [docs/PLAY_RELEASE.md](docs/PLAY_RELEASE.md)에 있다.

## 한계

- 로그인이나 키가 만료되면 켤 수 없어 알리기만 한다.
- 재부팅한 뒤에는 잠금을 한 번 풀어야 지켜보기 시작한다. Tailscale 1.106.7의 수신부와 VPN 서비스가 직접 부팅(Direct Boot)을
  지원하지 않는다고 적혀 있어 그 전에는 뜨지 못한다. 그래서 이 앱만 먼저 띄우지 않는다.
- 안드로이드 설정에서 이 앱을 '강제 중지'하면 앱을 다시 열 때까지 멈춘다.
