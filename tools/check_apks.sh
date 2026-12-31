#!/usr/bin/env bash
# CI의 기기 점검에만 쓰는 APK를 만든다. 한 번 쓰고 버리는 키로 서명한다. 사용: check_apks.sh <담을 폴더>
set -euo pipefail
out=$1; mkdir -p "$out"
tools=$(ls -d "$ANDROID_HOME"/build-tools/36* | sort -V | tail -1)
keytool -genkeypair -keystore "$out/k.jks" -storepass checkonly -alias k -keyalg RSA -dname CN=check -validity 2
sign() {
  "$tools/zipalign" -f 4 "$1" "$2"
  "$tools/apksigner" sign --ks "$out/k.jks" --ks-pass pass:checkonly "$2"
}
release=app/build/outputs/apk/github/release/app-github-release-unsigned.apk
sign "$release" "$out/app.apk"
# 그림 하나를 못 쓰게 만든 판. 그림을 못 읽어도 앱이 떠야 한다.
python3 - "$release" "$out/broken.apk" <<'PY'
import pathlib, sys, zipfile
art = pathlib.Path("app/src/main/res/drawable-nodpi/tunnel_car.webp").read_bytes()
hits = 0
with zipfile.ZipFile(sys.argv[1]) as old, zipfile.ZipFile(sys.argv[2], "w") as new:
    for info in old.infolist():
        data = old.read(info)
        if data == art:
            data, hits = b"broken", hits + 1
        new.writestr(info, data)
assert hits == 1, f"앞차 그림을 {hits}번 찾음"
PY
sign "$out/broken.apk" "$out/app-broken-art.apk"
cp standin/build/outputs/apk/debug/standin-debug.apk "$out/standin.apk"
rm "$out/k.jks" "$out/broken.apk"
ls -l "$out"
