import com.google.gms.googleservices.GoogleServicesPlugin.MissingGoogleServicesStrategy

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.secrets)
  alias(libs.plugins.google.services)
}

android {
  namespace = "com.example"
  compileSdk { version = release(37) { minorApiLevel = 0 } }

  defaultConfig {
    applicationId = "com.aistudio.kromareverse.vkqmtr"
    minSdk = 24
    targetSdk = 37
    // Release workflow overrides VERSION_NAME / VERSION_CODE from the git tag (e.g. v2.0.0 -> 2.0.0 / 20000).
    versionCode = System.getenv("VERSION_CODE")?.toIntOrNull() ?: 1
    versionName = System.getenv("VERSION_NAME")?.takeIf { it.isNotBlank() } ?: "1.0"

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

    // Auto-update configuration. The public key is not secret and is embedded in the APK;
    // the release workflow extracts it from the release keystore so metadata signatures can be verified.
    val updateRepoOwner = (System.getenv("UPDATE_REPO_OWNER") ?: "vandarin200-sys").trim()
    val updateRepoName = (System.getenv("UPDATE_REPO_NAME") ?: "KromaReverse").trim()
    val updatePublicKeyBase64 = (project.findProperty("updatePublicKeyBase64")?.toString()
      ?: System.getenv("UPDATE_PUBLIC_KEY_BASE64")
      ?: "").trim().replace("\\", "").replace("\"", "")
    buildConfigField("String", "UPDATE_REPO_OWNER", "\"$updateRepoOwner\"")
    buildConfigField("String", "UPDATE_REPO_NAME", "\"$updateRepoName\"")
    buildConfigField("String", "UPDATE_PUBLIC_KEY_BASE64", "\"$updatePublicKeyBase64\"")
  }

  // Do not remove or modify these signingConfigs. They are necessary for building, installing,
  // and updating Android apps in AI Studio.
  signingConfigs {
    create("release") {
      val keystorePath = System.getenv("KEYSTORE_PATH") ?: "${rootDir}/my-upload-key.jks"
      storeFile = file(keystorePath)
      storePassword = System.getenv("STORE_PASSWORD")
      keyAlias = "upload"
      keyPassword = System.getenv("KEY_PASSWORD")
    }
    create("debugConfig") {
      storeFile = file("${rootDir}/debug.keystore")
      storePassword = "android"
      keyAlias = "androiddebugkey"
      keyPassword = "android"
    }
  }

  buildTypes {
    release {
      isCrunchPngs = false
      isMinifyEnabled = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("release")
    }
    debug {
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("debugConfig")
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }
  buildFeatures {
    compose = true
    buildConfig = true
  }
  testOptions {
    unitTests {
      isIncludeAndroidResources = true
      // Robolectric downloads Android SDK jars at test runtime using HttpURLConnection,
      // bypassing Gradle's repository/proxy configuration. Use Maven Central's canonical
      // endpoint instead of repo1.maven.org to avoid intermittent CI connection failures.
      all {
        it.systemProperty("robolectric.dependency.repo.url", "https://repo.maven.apache.org/maven2")
        it.systemProperty("robolectric.dependency.repo.id", "central")
      }
    }
  }
  // Unified pixel runtime is pure Rust (`libkroma_core_rs.so` + `libkroma_remove_rs.so` +
  // `libkroma_update_rs.so`). C++ via NDK is used only for the small auto-update helper
  // (`libkroma_update_jni.so`), enabled with `-PenableUpdateCpp=true` (release workflow does this).
  // Legacy C++20 pixel engine (`src/main/cpp/kroma_native.cpp`) stays disabled by default and is
  // only compiled when explicitly requested with `-PenableNativeCpp=true`.
  val buildLegacyNativeCpp = project.findProperty("enableNativeCpp")?.toString()?.equals("true", ignoreCase = true) == true
  val buildUpdateNativeCpp = project.findProperty("enableUpdateCpp")?.toString()?.equals("true", ignoreCase = true) == true ||
    System.getenv("ENABLE_UPDATE_CPP")?.equals("true", ignoreCase = true) == true

  if (buildLegacyNativeCpp || buildUpdateNativeCpp) {
    ndkVersion = System.getenv("ANDROID_NDK_VERSION")?.takeIf { it.isNotBlank() } ?: "27.2.12479018"
    defaultConfig {
      externalNativeBuild {
        cmake {
          cppFlags += listOf("-std=c++20", "-O3")
          arguments += "-DKROMA_BUILD_UPDATE_HELPER=${if (buildUpdateNativeCpp) "ON" else "OFF"}"
          arguments += "-DKROMA_BUILD_LEGACY_CPP=${if (buildLegacyNativeCpp) "ON" else "OFF"}"
        }
      }
      ndk {
        abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64")
      }
    }
    externalNativeBuild {
      cmake {
        path = file("src/main/cpp/CMakeLists.txt")
        version = "3.22.1"
      }
    }
  }

  dependenciesInfo {
    includeInApk = false
    includeInBundle = true
  }
}

// Configure the Secrets Gradle Plugin to use .env and .env.example files
// to match the convention used in Web projects.
secrets {
  propertiesFileName = ".env"
  defaultPropertiesFileName = ".env.example"
  ignoreList.add("FIREBASE_APPCHECK_DEBUG_TOKEN")
}

googleServices { missingGoogleServicesStrategy = MissingGoogleServicesStrategy.WARN }

// Some unused dependencies are commented out below instead of being removed.
// This makes it easy to add them back in the future if needed.
dependencies {
  implementation(platform(libs.androidx.compose.bom))
  implementation(platform(libs.firebase.bom))
  // implementation(libs.accompanist.permissions)
  implementation(libs.androidx.activity.compose)
  // implementation(libs.androidx.camera.camera2)
  // implementation(libs.androidx.camera.core)
  // implementation(libs.androidx.camera.lifecycle)
  // implementation(libs.androidx.camera.view)
  implementation(libs.androidx.compose.material.icons.core)
  implementation(libs.androidx.compose.material.icons.extended)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.core.ktx)
  // implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  // implementation(libs.androidx.navigation.compose)
  // implementation(libs.androidx.room.ktx)
  // implementation(libs.androidx.room.runtime)
  // implementation(libs.coil.compose)
  // implementation(libs.converter.moshi)
  // implementation(libs.firebase.ai)
  // Uncomment to use Firestore:
  // implementation(libs.firebase.firestore)

  // Uncomment ALL FOUR of the following dependencies together to use Firebase Auth and Google
  // Sign-In via Credential Manager:
  // implementation(libs.firebase.auth)
  // implementation(libs.androidx.credentials)
  // implementation(libs.androidx.credentials.play.services)
  // implementation(libs.googleid)
  // implementation(libs.firebase.appcheck.recaptcha)
  // implementation(libs.firebase.appcheck.debug)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  implementation(libs.onnxruntime.android)
  implementation(libs.androidx.work.runtime.ktx)
  // implementation(libs.logging.interceptor)
  // implementation(libs.moshi.kotlin)
  // implementation(libs.okhttp)
  // implementation(libs.play.services.location)
  // implementation(libs.retrofit)
  testImplementation(libs.androidx.compose.ui.test.junit4)
  testImplementation(libs.androidx.core)
  testImplementation(libs.androidx.junit)
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.robolectric)
  androidTestImplementation(platform(libs.androidx.compose.bom))
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  androidTestImplementation(libs.androidx.espresso.core)
  androidTestImplementation(libs.androidx.junit)
  androidTestImplementation(libs.androidx.runner)
  debugImplementation(libs.androidx.compose.ui.test.manifest)
  debugImplementation(libs.androidx.compose.ui.tooling)
  // "ksp"(libs.androidx.room.compiler)
  // "ksp"(libs.moshi.kotlin.codegen)
}
