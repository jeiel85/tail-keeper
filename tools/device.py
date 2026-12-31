"""에뮬레이터에 릴리스 APK와 Tailscale 대역(standin)을 깔고, 상태마다 앱이 제대로 움직이는지 본다. CI에서 돌린다.
쓰는 법: python tools/device.py <APK 폴더> <화면을 담을 폴더> revive|quiet|stuck
진짜 Tailscale이 깔린 기기에서는 시작하지 않는다."""
import pathlib, re, subprocess, sys, time

APKS, OUT, PART = pathlib.Path(sys.argv[1]), pathlib.Path(sys.argv[2]), sys.argv[3]
APP, TS = "com.jeiel85.tailkeeper", "com.tailscale.ipn"
START = time.time()


def adb(*args, check=True):
    r = subprocess.run(["adb", *args], capture_output=True, timeout=120)
    text = r.stdout.decode("utf8", "replace")
    if check and r.returncode:
        raise SystemExit(f"adb {' '.join(args)} 실패: {text} {r.stderr.decode('utf8', 'replace')}")
    return text


def sh(command, check=True):
    return adb("shell", command, check=check)


def say(text):
    print(f"{time.time() - START:6.1f}s  {text}", flush=True)


def notice():
    """상주 알림의 제목과 글. 앱 화면과 같은 말을 쓴다."""
    for record in sh("dumpsys notification --noredact").split("NotificationRecord(")[1:]:
        found = dict(re.findall(r"android\.(title|text)=\w+ \((.*)\)", record))
        # 안드로이드 16은 알림을 저절로 묶으면서 같은 앱 이름의 빈 기록을 앞에 둔다.
        if f"pkg={APP} " in record and " id=1 " in record and "title" in found:
            return found["title"], found.get("text", "")
    return "", ""


def fail(why):
    shot("fail")
    (OUT / "notification.txt").write_text(sh("dumpsys notification --noredact", check=False), encoding="utf8")
    raise SystemExit(why)


def wait(title, seconds, text=""):
    began = time.time()
    while time.time() - began < seconds:
        now = notice()
        if now[0] == title and text in now[1]:
            say(f"{title} · {now[1]}  ({time.time() - began:.1f}초 만에)")
            return
        time.sleep(0.5)
    fail(f"{seconds}초 안에 '{title} {text}'이(가) 되지 않음. 지금: {notice()}")


def shot(name):
    png = subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True, timeout=60).stdout
    (OUT / f"{name}.png").write_bytes(png)


def screen():
    for _ in range(8):
        if "dumped to" in sh("uiautomator dump /sdcard/ui.xml", check=False):
            return sh("cat /sdcard/ui.xml")
        time.sleep(1)
    raise SystemExit("화면을 읽지 못함")


def press(where, seen):
    m = re.search(where + r'[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', seen)
    if m:
        x1, y1, x2, y2 = map(int, m.groups())
        sh(f"input tap {(x1 + x2) // 2} {(y1 + y2) // 2}")
    return bool(m)


def tap(text):
    for _ in range(10):
        seen = screen()
        # 에뮬레이터가 켜지면서 런처가 멈췄다는 창을 띄우기도 한다. '기다리기'를 눌러 치운다.
        if 'resource-id="android:id/aerr_wait"' in seen:
            say("시스템 창을 치움: " + ", ".join(re.findall(r'text="([^"]*(?:respond|응답)[^"]*)"', seen)))
            press('resource-id="android:id/aerr_wait"', seen)
        elif press(f'text="{re.escape(text)}"', seen):
            return
        time.sleep(1)
    fail(f"'{text}'을(를) 찾지 못함")


def mode(name=""):
    sh(f"am broadcast -n {TS}/.IPNReceiver -a MODE --es mode '{name}'")


def tailscale(action):
    sh(f"am broadcast -n {TS}/.IPNReceiver -a {TS}.{action}_VPN")


def open_app():
    sh(f"am start -W -n {APP}/.ui.MainActivity")


def reopen():
    """앱을 완전히 가렸다가 다시 연다. 앱을 열면 서비스가 바로 다시 살핀다."""
    sh("input keyevent KEYCODE_HOME")
    for _ in range(60):
        # 화면이 느리면 홈을 누른 뒤에도 한참 앞에 남아 있다. 그때 다시 열면 연 것이 아니다.
        seen = re.search(rf"Hist[^\n]*{APP}/[\s\S]*?\bstate=(\w+)", sh("dumpsys activity activities"))
        if seen and seen.group(1) == "STOPPED":
            return open_app()
        time.sleep(0.5)
    fail("홈을 눌러도 앱이 뒤로 가지 않음")


def turn(sideways):
    sh(f"settings put system accelerometer_rotation 0; settings put system user_rotation {int(sideways)}")
    time.sleep(5)


def frames(seconds):
    sh(f"dumpsys gfxinfo {APP} reset")
    time.sleep(seconds)
    return int(re.search(r"Total frames rendered: (\d+)", sh(f"dumpsys gfxinfo {APP}")).group(1))


def set_up():
    OUT.mkdir(parents=True, exist_ok=True)
    seen = sh(f"dumpsys package {TS} | grep versionName", check=False)
    if seen.strip() and "standin" not in seen:
        raise SystemExit("진짜 Tailscale이 깔린 기기다. 여기서는 시험하지 않는다.")
    adb("install", "-r", str(APKS / "standin.apk"))
    adb("install", "-r", str(APKS / "app.apk"))
    sh(f"pm grant {APP} android.permission.POST_NOTIFICATIONS; appops set {APP} SYSTEM_ALERT_WINDOW allow; "
       f"appops set {TS} ACTIVATE_VPN allow; dumpsys deviceidle whitelist +{APP}; dumpsys deviceidle whitelist +{TS}; "
       # 이 앱이 멈춘 것은 창이 아니라 끝에서 로그로 본다.
       "settings put global hide_error_dialogs 1; svc power stayon true; wm size 720x1560; wm density 300; input keyevent 82")
    turn(sideways=False)


def begin():
    open_app()
    tap("Tailscale 지켜보기")


def revive():
    begin()
    wait("연결됨", 40)
    tap("닫기")
    time.sleep(8)
    shot("1-connected")
    turn(sideways=True)
    shot("2-connected-wide")
    lively = frames(5)
    sh("cmd thermalservice override-status 3")
    time.sleep(12)
    calm = frames(5)
    sh("cmd thermalservice reset")
    say(f"5초 동안 그린 횟수: 평소 {lively}, 뜨거울 때 {calm}")
    if calm > 12:  # 1초마다 바뀌는 연결 시간만 남아야 한다
        raise SystemExit("뜨거워도 장면을 계속 그린다")
    turn(sideways=False)

    say("빠른 설정 타일")
    tile = f"{APP}/.service.KeeperTile"

    def click(title):
        # 느린 에뮬레이터는 타일을 만드는 데 10초 넘게 걸리고, 그 전에 누른 것은 버린다.
        for _ in range(4):
            sh(f"cmd statusbar click-tile {tile}")
            began = time.time()
            while time.time() - began < 15:
                if notice()[0] == title:
                    return say(f"타일을 눌러 {title}")
                time.sleep(0.5)
        fail(f"타일을 눌러도 '{title}'이(가) 되지 않음. 지금: {notice()}")

    sh(f"cmd statusbar add-tile {tile}; cmd statusbar expand-settings")
    time.sleep(4)
    click("쉬는 중")
    time.sleep(3)
    click("연결됨")
    sh("cmd statusbar collapse")

    say("브로드캐스트를 못 받는 Tailscale을 뒤에서 깨우기")
    sh("input keyevent KEYCODE_HOME")
    mode("deaf")
    tailscale("DISCONNECT")
    wait("끊김", 20)
    wait("다시 켜는 중", 20)
    wait("연결됨", 40)
    log = sh("logcat -d -s Standin")
    if "CONNECT_VPN mode=deaf" not in log.split("DISCONNECT_VPN mode=deaf")[-1]:
        raise SystemExit("AutomationActivity로 켜진 것이 아니다")

    say("다른 VPN")
    open_app()
    mode("other")
    tailscale("DISCONNECT")
    tailscale("CONNECT")
    wait("다른 VPN 사용 중", 20)
    time.sleep(6)
    shot("3-other-vpn")
    mode()
    tailscale("DISCONNECT")
    wait("연결됨", 40)

    say("인터넷 없음")
    sh("svc wifi disable; svc data disable")
    wait("인터넷 없음", 40)
    time.sleep(6)
    shot("4-offline")
    sh("svc wifi enable; svc data enable")
    wait("연결됨", 60)


def quiet():
    begin()
    wait("연결됨", 40)
    tap("100.101.102.1")
    wait("연결됨", 30, "100.101.102.1 응답")
    tap("닫기")
    mode("silent")
    wait("다시 켜는 중", 120)
    wait("응답 없음", 90)
    time.sleep(6)
    shot("5-quiet")
    mode()
    wait("연결됨", 60, "100.101.102.1 응답")

    say("그림이 깨진 앱")
    adb("install", "-r", str(APKS / "app-broken-art.apk"))
    sh("logcat -c")
    open_app()
    time.sleep(6)
    shot("6-broken-art")
    if "장면을 그리지 않음" not in sh("logcat -d -s TunnelView"):
        raise SystemExit("그림이 깨지지 않았다. 시험이 잘못됐다")
    if "지난 24시간" not in screen():
        raise SystemExit("그림이 없을 때 글과 단추가 보이지 않는다")


def stuck():
    mode("stuck")
    begin()
    tap("닫기")
    wait("끊김", 20)
    time.sleep(4)
    shot("7-down")
    # 에뮬레이터는 망이 가끔 흔들린다. 그때마다 다시 켜 보더라도 끝내 불러야 한다.
    wait("켜지지 않음", 240, "로그인을 확인하세요")
    time.sleep(3)
    shot("8-needs-you")

    say("입구가 없어진 Tailscale")
    adb("root")
    adb("wait-for-device")
    say(sh(f"pm disable {TS}/.IPNReceiver; pm disable {TS}/.AutomationActivity").strip())
    reopen()
    wait("켜지지 않음", 20, "이 앱이 켤 수 없습니다")
    time.sleep(3)
    shot("9-closed")
    adb("uninstall", TS)
    reopen()
    wait("켜지지 않음", 20, "없거나 사용 중지")


set_up()
{"revive": revive, "quiet": quiet, "stuck": stuck}[PART]()
crash = adb("logcat", "-d", "-b", "crash")
if APP in crash:
    raise SystemExit(crash)
if f"ANR in {APP}" in adb("logcat", "-d"):
    raise SystemExit("앱이 멈춘 적이 있다(ANR)")
say("모두 통과")
