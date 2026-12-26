plugins {
    id("com.android.application")
    id("androidx.baselineprofile")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.Properties
import com.gxbriel.soundo.buildlogic.DownloadBundledYtDlpTask

val bundledYtDlpVersion = "2026.08.19"
val bundledYtDlpSha256 = "1fa6733c37ea6fb51c99ad8fe785e7b7e5f3246c9b980230329d4fb72ed8d4d6"
val ytdlpAndroidArtifactVersion = "0.18.1"

val localProperties = Properties().apply {
    val localPropertiesFile = rootProject.file("local.properties")
    if (localPropertiesFile.exists()) {
        localPropertiesFile.inputStream().use { load(it) }
    }
}

ksp {
    arg("room.schemaLocation", "${projectDir}/schemas")
    arg("room.incremental", "true")
    arg("room.expandProjection", "true")
}

android {
    namespace = "com.gxbriel.soundo"
    compileSdk = 36
    buildToolsVersion = "35.0.0"

    defaultConfig {
        applicationId = "com.gxbriel.soundo"
        minSdk = 24
        targetSdk = 36
        versionCode = 3
        versionName = "1.2"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        manifestPlaceholders["stalledAudioAuthority"] = if (providers.gradleProperty("isolatedSearchQa").isPresent)
            "com.gxbriel.soundo.searchqa.test.stalled-audio" else "com.gxbriel.soundo.test.stalled-audio"
        val soundCloudGatewayBaseUrl = providers.gradleProperty("soundcloudGatewayBaseUrl")
            .orElse(providers.environmentVariable("SOUNDCLOUD_GATEWAY_BASE_URL"))
            .orElse("")
            .get()
        buildConfigField("String", "SOUNDCLOUD_GATEWAY_BASE_URL", "\"${soundCloudGatewayBaseUrl}\"")
        val ytDlpDebug = providers.gradleProperty("ytdlpDebug")
            .orElse(providers.environmentVariable("YTDLP_DEBUG"))
            .orElse("false")
            .get()
            .equals("true", ignoreCase = true)
        buildConfigField("Boolean", "YTDLP_DEBUG", ytDlpDebug.toString())
        buildConfigField("String", "YTDLP_BUNDLED_VERSION", "\"$bundledYtDlpVersion\"")
        buildConfigField("String", "YTDLP_BUNDLED_SHA256", "\"$bundledYtDlpSha256\"")
        buildConfigField("String", "YTDLP_ANDROID_ARTIFACT_VERSION", "\"$ytdlpAndroidArtifactVersion\"")
        val soundCloudClientId = providers.gradleProperty("soundcloudClientId")
            .orElse(providers.environmentVariable("SOUNDCLOUD_CLIENT_ID"))
            .orElse(localProperties.getProperty("SOUNDCLOUD_CLIENT_ID").orEmpty())
            .orElse("")
            .get()
        buildConfigField("String", "SOUNDCLOUD_CLIENT_ID", "\"${soundCloudClientId}\"")
        val appMetricaApiKey = providers.gradleProperty("appmetricaApiKey")
            .orElse(providers.environmentVariable("APPMETRICA_API_KEY"))
            .orElse(localProperties.getProperty("APPMETRICA_API_KEY").orEmpty())
            .orElse("")
            .get()
        val enableAds = providers.gradleProperty("enableAds")
            .orElse(providers.environmentVariable("ENABLE_ADS"))
            .orElse("true")
            .get()
            .equals("true", ignoreCase = true)
        buildConfigField("Boolean", "ENABLE_ADS", enableAds.toString())
        val yookassaShopId = providers.gradleProperty("yookassaShopId")
            .orElse(providers.environmentVariable("YOOKASSA_SHOP_ID"))
            .orElse(localProperties.getProperty("YOOKASSA_SHOP_ID").orEmpty())
            .orElse("")
            .get()
        val yookassaClientKey = providers.gradleProperty("yookassaClientKey")
            .orElse(providers.environmentVariable("YOOKASSA_CLIENT_KEY"))
            .orElse(localProperties.getProperty("YOOKASSA_CLIENT_KEY").orEmpty())
            .orElse("")
            .get()
        val proBackendUrl = providers.gradleProperty("proBackendUrl")
            .orElse(providers.environmentVariable("PRO_BACKEND_URL"))
            .orElse(localProperties.getProperty("PRO_BACKEND_URL").orEmpty())
            .orElse("")
            .get()
        val proCheckoutMode = providers.gradleProperty("proCheckoutMode")
            .orElse(providers.environmentVariable("PRO_CHECKOUT_MODE"))
            .orElse(localProperties.getProperty("PRO_CHECKOUT_MODE").orEmpty())
            .orElse("smart")
            .get()
            .ifBlank { "smart" }
        buildConfigField("String", "YOOKASSA_SHOP_ID", "\"${yookassaShopId}\"")
        buildConfigField("String", "YOOKASSA_CLIENT_KEY", "\"${yookassaClientKey}\"")
        buildConfigField("String", "PRO_BACKEND_URL", "\"${proBackendUrl}\"")
        buildConfigField("String", "PRO_CHECKOUT_MODE", "\"${proCheckoutMode}\"")
        buildConfigField("String", "PRO_STAGING_CHECKOUT_TOKEN", "\"\"")
        buildConfigField("String", "YANDEX_AD_BANNER_MAIN", "\"R-M-19799207-1\"")
        buildConfigField("String", "YANDEX_AD_BANNER_LIBRARY", "\"R-M-19799207-2\"")
        buildConfigField("String", "YANDEX_AD_BANNER_PLAYER", "\"R-M-19799207-4\"")
        buildConfigField("String", "YANDEX_AD_INTERSTITIAL_DOWNLOAD", "\"R-M-19799207-3\"")
        buildConfigField("String", "APPMETRICA_API_KEY", "\"${appMetricaApiKey}\"")
        ndk {
            abiFilters.addAll(setOf("arm64-v8a", "armeabi-v7a", "x86_64"))
        }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    signingConfigs {
        create("release") {
            val releaseKeystorePath = providers.environmentVariable("RELEASE_KEYSTORE_PATH")
                .orElse(localProperties.getProperty("RELEASE_KEYSTORE_PATH").orEmpty()).get()
            val releaseKeystorePassword = providers.environmentVariable("RELEASE_KEYSTORE_PASSWORD")
                .orElse(localProperties.getProperty("RELEASE_KEYSTORE_PASSWORD").orEmpty()).get()
            val releaseKeyAlias = providers.environmentVariable("RELEASE_KEY_ALIAS")
                .orElse(localProperties.getProperty("RELEASE_KEY_ALIAS").orEmpty()).get()
            val releaseKeyPassword = providers.environmentVariable("RELEASE_KEY_PASSWORD")
                .orElse(localProperties.getProperty("RELEASE_KEY_PASSWORD").orEmpty()).get()
            if (releaseKeystorePath.isNotBlank()) {
                storeFile = rootProject.file(releaseKeystorePath)
                storePassword = releaseKeystorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        debug {
            // An isolated package for device QA when the user's production app is installed.
            if (providers.gradleProperty("isolatedSearchQa").isPresent) {
                applicationIdSuffix = ".searchqa"
                signingConfig = signingConfigs.getByName("debug")
            }
            buildConfigField("boolean", "LIBRARY_DIAGNOSTICS_ALLOWED", "true")
            // No ads in SoundCloud project
            val stagingCheckoutToken = providers.environmentVariable("PRO_STAGING_CHECKOUT_TOKEN").orElse("").get()
            buildConfigField("String", "PRO_STAGING_CHECKOUT_TOKEN", "\"${stagingCheckoutToken}\"")
        }
        release {
            buildConfigField("boolean", "LIBRARY_DIAGNOSTICS_ALLOWED", "false")
            isMinifyEnabled = true
            isShrinkResources = true
            isDebuggable = false
            isJniDebuggable = false
            signingConfig = signingConfigs.getByName("release")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        create("benchmark") {
            initWith(getByName("release"))
            buildConfigField("boolean", "LIBRARY_DIAGNOSTICS_ALLOWED", "true")
            applicationIdSuffix = ".benchmark"
            isDebuggable = false
            isJniDebuggable = false
            isProfileable = true
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += listOf("release")
        }
    }

    sourceSets {
        getByName("androidTest").assets.srcDir("$projectDir/schemas")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        jniLibs {
            useLegacyPackaging = true
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

composeCompiler {
    enableStrongSkippingMode = true
}

baselineProfile {
    mergeIntoMain = true
    saveInSrc = true
    filter {
        include("com.gxbriel.soundo.**")
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.10.01")

    baselineProfile(project(":benchmark"))

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.core:core-splashscreen:1.0.1")
    implementation("androidx.appcompat:appcompat:1.7.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.profileinstaller:profileinstaller:1.4.1")
    implementation("androidx.datastore:datastore-preferences:1.1.7")
    implementation("androidx.tracing:tracing-ktx:1.2.0")
    implementation("androidx.compose.runtime:runtime-tracing:1.0.0-beta01")
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("io.coil-kt.coil3:coil-compose:3.0.4")
    implementation("io.coil-kt.coil3:coil-network-okhttp:3.0.4")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")

    implementation("androidx.media3:media3-exoplayer:1.5.1")
    implementation("androidx.media3:media3-session:1.5.1")
    implementation("androidx.media3:media3-common:1.5.1")
    implementation("androidx.media3:media3-datasource-okhttp:1.5.1")

    implementation("io.github.junkfood02.youtubedl-android:library:$ytdlpAndroidArtifactVersion")
    implementation("io.github.junkfood02.youtubedl-android:ffmpeg:$ytdlpAndroidArtifactVersion")

    implementation("com.yandex.android:mobileads:8.7.1")
    implementation("io.appmetrica.analytics:analytics:8.3.0")
    implementation("ru.rustore.sdk:review:10.5.2")
    implementation("ru.yoomoney.sdk.kassa.payments:yookassa-android-sdk:8.4.0")

    implementation(composeBom)
    androidTestImplementation(composeBom)

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.material3:material3")

    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")

    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.7.0")
    androidTestImplementation("androidx.room:room-testing:2.6.1")
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20231013")
}

tasks.register<DownloadBundledYtDlpTask>("downloadBundledYtDlp") {
    bundledVersion.set(bundledYtDlpVersion)
    expectedSha256.set(bundledYtDlpSha256)
    outputFile.set(layout.projectDirectory.file("src/main/res/raw/ytdlp"))
}

tasks.matching { it.name.startsWith("preBuild") || it.name.startsWith("generate") }.configureEach {
    dependsOn("downloadBundledYtDlp")
}
