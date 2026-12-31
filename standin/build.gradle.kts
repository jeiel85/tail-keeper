// 시험용 Tailscale 대역. 에뮬레이터에만 깔고 어디에도 내보내지 않는다. 진짜 Tailscale의 코드는 들어 있지 않다.
plugins { alias(libs.plugins.android.application) }

android {
  namespace = "com.tailscale.ipn"
  compileSdk { version = release(36) { minorApiLevel = 1 } }
  defaultConfig {
    applicationId = "com.tailscale.ipn"
    minSdk = 33
    targetSdk = 36
    versionCode = 1
    versionName = "standin"
  }
}
