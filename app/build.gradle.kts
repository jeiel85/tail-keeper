import java.util.Properties

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
}

// 키와 비밀번호는 저장소에 없다. 이 파일이 없는 곳(CI 등)에서는 서명하지 않은 APK가 나온다.
val signingFile = rootProject.file(".keystore/release-signing.properties")
val signing = Properties().apply { if (signingFile.exists()) signingFile.inputStream().use(::load) }

android {
  namespace = "com.jeiel85.tailkeeper"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    applicationId = "com.jeiel85.tailkeeper"
    minSdk = 33
    targetSdk = 36
    versionCode = 2
    versionName = "0.1.1"
  }

  signingConfigs {
    if (signingFile.exists()) create("release") {
      storeFile = signingFile.resolveSibling(signing.getProperty("keystorePath"))
      storePassword = signing.getProperty("storePassword")
      keyAlias = signing.getProperty("keyAlias")
      keyPassword = signing.getProperty("keyPassword")
    }
  }

  buildTypes {
    release {
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
      signingConfig = signingConfigs.findByName("release")
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }
  buildFeatures { compose = true }
}

dependencies {
  implementation(platform(libs.androidx.compose.bom))
  implementation(libs.androidx.activity.compose)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.kotlinx.coroutines.android)
  testImplementation(libs.junit)
}
