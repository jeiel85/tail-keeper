import java.util.Properties

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
}

// 내보내는 곳마다 키가 다르다. 키와 비밀번호는 저장소에 없고, 파일이 없는 곳(CI 등)에서는 서명하지 않은 결과가 나온다.
val signingFiles = mapOf(
  "github" to rootProject.file(".keystore/release-signing.properties"),
  "play" to rootProject.file(".keystore/play-upload-signing.properties"),
)

android {
  namespace = "com.jeiel85.tailkeeper"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    applicationId = "com.jeiel85.tailkeeper"
    minSdk = 33
    targetSdk = 36
    versionCode = 4
    versionName = "0.2.0"
  }

  signingConfigs {
    for ((channel, file) in signingFiles) {
      if (!file.exists()) continue
      val signing = Properties().apply { file.inputStream().use(::load) }
      create(channel) {
        storeFile = file.resolveSibling(signing.getProperty("keystorePath"))
        storePassword = signing.getProperty("storePassword")
        keyAlias = signing.getProperty("keyAlias")
        keyPassword = signing.getProperty("keyPassword")
      }
    }
  }

  flavorDimensions += "channel"
  productFlavors {
    for (channel in signingFiles.keys) create(channel) {
      dimension = "channel"
      signingConfig = signingConfigs.findByName(channel)
    }
  }

  buildTypes {
    release {
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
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
