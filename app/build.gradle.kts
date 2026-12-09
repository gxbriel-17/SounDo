plugins {
    id("com.android.application")
    id("androidx.baselineprofile")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.net.URI
import java.net.URL
import java.net.HttpURLConnection
import java.io.File
import java.security.MessageDigest
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Properties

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
        versionCode = 2
        versionName = "1.1"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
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
        buildConfigField("String", "YOOKASSA_SHOP_ID", "\"${yookassaShopId}\"")
        buildConfigField("String", "YOOKASSA_CLIENT_KEY", "\"${yookassaClientKey}\"")
        buildConfigField("String", "PRO_BACKEND_URL", "\"${proBackendUrl}\"")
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
            val releaseKeystorePath = localProperties.getProperty("RELEASE_KEYSTORE_PATH").orEmpty()
            val releaseKeystorePassword = localProperties.getProperty("RELEASE_KEYSTORE_PASSWORD").orEmpty()
            val releaseKeyAlias = localProperties.getProperty("RELEASE_KEY_ALIAS").orEmpty()
            val releaseKeyPassword = localProperties.getProperty("RELEASE_KEY_PASSWORD").orEmpty()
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
            // No ads in SoundCloud project
        }
        release {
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
    implementation("androidx.datastore:datastore-preferences:1.1.1")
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

tasks.register("downloadBundledYtDlp") {
    val rawDir = file("src/main/res/raw")
    val outputFile = file("src/main/res/raw/ytdlp")
    fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(16 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString(separator = "") { byte -> "%02x".format(byte.toInt() and 0xff) }
    }
    outputs.file(outputFile)
    outputs.upToDateWhen { false }
    doLast {
        rawDir.mkdirs()
        if (outputFile.exists() && sha256(outputFile).equals(bundledYtDlpSha256, ignoreCase = true)) {
            println("Verified bundled yt-dlp $bundledYtDlpVersion SHA-256=${bundledYtDlpSha256.uppercase()}")
            return@doLast
        }

        val tempFile = file("${outputFile.absolutePath}.download")
        try {
            val uri = URI("https://github.com/yt-dlp/yt-dlp/releases/download/$bundledYtDlpVersion/yt-dlp")
            val connection = uri.toURL().openConnection() as HttpURLConnection
            try {
                connection.instanceFollowRedirects = true
                connection.setRequestProperty("User-Agent", "Mozilla/5.0")
                connection.connectTimeout = 15000
                connection.readTimeout = 30000
                val status = connection.responseCode
                if (status !in 200..299) throw GradleException("Pinned yt-dlp download failed with HTTP $status")
                connection.inputStream.use { input ->
                    tempFile.outputStream().use { output -> input.copyTo(output) }
                }
            } finally {
                connection.disconnect()
            }

            val actualSha256 = sha256(tempFile)
            if (!actualSha256.equals(bundledYtDlpSha256, ignoreCase = true)) {
                throw GradleException("Pinned yt-dlp checksum mismatch: expected=$bundledYtDlpSha256 actual=$actualSha256")
            }
            Files.move(tempFile.toPath(), outputFile.toPath(), StandardCopyOption.REPLACE_EXISTING)
            println("Downloaded and verified yt-dlp $bundledYtDlpVersion SHA-256=${actualSha256.uppercase()}")
        } catch (e: Exception) {
            throw GradleException("Unable to provide verified yt-dlp $bundledYtDlpVersion (sha256=$bundledYtDlpSha256)", e)
        } finally {
            tempFile.delete()
        }
    }
}

tasks.matching { it.name.startsWith("preBuild") || it.name.startsWith("generate") }.configureEach {
    dependsOn("downloadBundledYtDlp")
}
