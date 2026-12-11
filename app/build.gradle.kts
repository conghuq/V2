import com.google.gms.googleservices.GoogleServicesPlugin.MissingGoogleServicesStrategy

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.google.services)
}

/**
 * Release signing is optional: CI and contributors build debug APKs, and only a maintainer with the
 * upload keystore should produce a signed release. Failing the whole build when credentials are
 * missing (the previous behaviour: `storePassword = System.getenv(...)` returned null) made
 * `assembleRelease` unusable, so it is now skipped with a warning instead.
 *
 * Values are read through `providers` so the configuration cache stays valid.
 */
val releaseKeystorePath: String? =
  providers.environmentVariable("KEYSTORE_PATH").orNull
    ?: providers.gradleProperty("echocap.keystorePath").orNull
val releaseStorePassword: String? =
  providers.environmentVariable("STORE_PASSWORD").orNull
    ?: providers.gradleProperty("echocap.storePassword").orNull
val releaseKeyPassword: String? =
  providers.environmentVariable("KEY_PASSWORD").orNull
    ?: providers.gradleProperty("echocap.keyPassword").orNull
val releaseKeyAlias: String =
  providers.environmentVariable("KEY_ALIAS").orNull ?: "upload"
val releaseKeystoreFile = releaseKeystorePath?.let { file(it) }
val hasReleaseSigning =
  releaseKeystoreFile != null && releaseKeystoreFile.exists() &&
    !releaseStorePassword.isNullOrBlank() && !releaseKeyPassword.isNullOrBlank()

val appVersionCode = providers.gradleProperty("echocap.versionCode").orNull?.toIntOrNull() ?: 1
val appVersionName = providers.gradleProperty("echocap.versionName").orNull ?: "1.0"
val r8Enabled = providers.gradleProperty("echocap.enableR8").orNull?.toBoolean() ?: false

android {
  namespace = "com.example"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    applicationId = "com.aistudio.echocap.vxqrmk"
    minSdk = 24
    targetSdk = 36
    versionCode = appVersionCode
    versionName = appVersionName

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
  }

  signingConfigs {
    if (hasReleaseSigning) {
      create("release") {
        storeFile = releaseKeystoreFile
        storePassword = releaseStorePassword
        keyAlias = releaseKeyAlias
        keyPassword = releaseKeyPassword
      }
    }
  }

  buildTypes {
    release {
      isCrunchPngs = false
      // R8 stays off until the keep rules below are validated on a release build; enable with
      // -Pechocap.enableR8=true and run a full manual QA pass (Vosk JNI + Room reflection).
      isMinifyEnabled = r8Enabled
      isShrinkResources = isMinifyEnabled
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      signingConfig = if (hasReleaseSigning) signingConfigs.getByName("release") else null
    }
    debug {
      // Keep the production applicationId: google-services.json and the App Check registration are
      // bound to it, so a suffix silently breaks Firebase (and therefore all translation).
      versionNameSuffix = "-debug"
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
  testOptions { unitTests { isIncludeAndroidResources = true } }
  dependenciesInfo {
    includeInApk = false
    includeInBundle = true
  }
  packaging {
    resources {
      excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
  }
}

// Export Room schemas into app/schemas (committed) so schema changes are reviewable and always
// come with a migration.
ksp {
  arg("room.schemaLocation", "$projectDir/schemas")
}

googleServices { missingGoogleServicesStrategy = MissingGoogleServicesStrategy.WARN }

dependencies {
  implementation(platform(libs.androidx.compose.bom))
  implementation(platform(libs.firebase.bom))
  implementation(libs.androidx.activity.compose)
  implementation(libs.androidx.compose.material.icons.core)
  implementation(libs.androidx.compose.material.icons.extended)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.androidx.room.ktx)
  implementation(libs.androidx.room.runtime)
  implementation(libs.firebase.ai)
  implementation(libs.firebase.appcheck.recaptcha)
  implementation(libs.firebase.appcheck.debug)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  implementation(libs.okhttp)
  implementation(libs.vosk.android)

  // JVM unit tests: pure-Kotlin logic (resampler, mixer, SRT, language codes, zip extraction,
  // session bus). Keeping these Android-free is what lets `./gradlew test` run in a few seconds.
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  // Used by the Robolectric smoke test (resources / BuildConfig wiring).
  testImplementation(libs.robolectric)
  testImplementation(libs.androidx.core)
  testImplementation(libs.androidx.junit)
  testImplementation(libs.androidx.compose.ui.test.junit4)

  androidTestImplementation(platform(libs.androidx.compose.bom))
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  androidTestImplementation(libs.androidx.espresso.core)
  androidTestImplementation(libs.androidx.junit)
  androidTestImplementation(libs.androidx.runner)

  debugImplementation(libs.androidx.compose.ui.test.manifest)
  debugImplementation(libs.androidx.compose.ui.tooling)

  "ksp"(libs.androidx.room.compiler)
}
