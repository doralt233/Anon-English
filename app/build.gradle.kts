import java.security.KeyStore
import java.security.MessageDigest
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

val writing = Properties().apply {
    rootProject.file("writing.properties").takeIf { it.isFile }?.inputStream()?.use { load(it) }
}
val mockWriting = !writing.getProperty("MOCK", "true").trim().equals("false", ignoreCase = true)
fun setting(name: String): String {
    val value = if (mockWriting) "" else writing.getProperty(name, "").trim()
    require(value.none { it.isISOControl() })
    return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
}

// Both assistants use the original 1.0.0 test certificate on this machine.
val standardKey = file(providers.environmentVariable("ANON_SIGNING_FILE")
    .orElse(System.getProperty("user.home") + "/.config/anon-english/standard.keystore").get())
val standardFingerprint = "e8d8eaf7a5777b8b483f456b7bb6c4def7e4be06ca606563f75b800f391bd5a0"
if (standardKey.isFile) {
    val store = KeyStore.getInstance(standardKey, "android".toCharArray())
    val certificate = requireNotNull(store.getCertificate("androiddebugkey"))
    val fingerprint = MessageDigest.getInstance("SHA-256").digest(certificate.encoded)
        .joinToString("") { "%02x".format(it) }
    require(fingerprint == standardFingerprint) { "Anon English 签名与 v1.0.0 不一致，已停止构建。" }
}

android {
    namespace = "com.anonenglish.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.anonenglish.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 21
        versionName = "1.4.0"
        buildConfigField("boolean", "MOCK_WRITING", mockWriting.toString())
        for (key in listOf("BASE_URL", "API_KEY", "MODEL")) {
            buildConfigField("String", "WRITING_$key", setting(key))
        }
    }
    signingConfigs {
        val debugKey = getByName("debug")
        if (standardKey.isFile) debugKey.storeFile = standardKey
        create("standard") {
            initWith(debugKey)
            // AGP must fail validateSigningDevice if the official local key is missing.
            storeFile = standardKey
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android.txt"),
                "proguard-rules.pro"
            )
        }
        create("device") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("standard")
            matchingFallbacks += "release"
        }
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    lint {
        // Release verification runs :app:lintDebug explicitly (a strict superset of lintVitalDevice).
        checkReleaseBuilds = false
        checkDependencies = false
        checkTestSources = false
        ignoreTestSources = true
        abortOnError = true
    }
    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all { test ->
            val requestedForks = providers.gradleProperty("anonTestForks").orNull?.toIntOrNull()
            val defaultForks = minOf(2, (Runtime.getRuntime().availableProcessors() / 2).coerceAtLeast(1))
            test.maxParallelForks = (requestedForks ?: defaultForks).coerceAtLeast(1)
            test.jvmArgs(
                "-XX:TieredStopAtLevel=1",
                "-XX:CICompilerCount=2",
                "-XX:ParallelGCThreads=2",
                "-XX:ConcGCThreads=1"
            )
            test.systemProperty(
                "anon.screenshots",
                providers.gradleProperty("anon.screenshots")
                    .orElse(providers.systemProperty("anon.screenshots"))
                    .orElse("false")
                    .get()
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

ksp { arg("room.schemaLocation", "$projectDir/schemas") }

dependencies {
    implementation("androidx.media3:media3-exoplayer:1.5.1")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.6.3")

    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.10.0")
    implementation("androidx.navigation:navigation-compose:2.8.5")

    val lifecycle = "2.8.7"
    implementation("androidx.lifecycle:lifecycle-runtime-compose:$lifecycle")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:$lifecycle")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:$lifecycle")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    val room = "2.6.1"
    implementation("androidx.room:room-runtime:$room")
    implementation("androidx.room:room-ktx:$room")
    ksp("androidx.room:room-compiler:$room")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation(composeBom)
    testImplementation("androidx.test.ext:junit:1.2.1")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}


// Keep heavy CPU/memory tasks (KSP, Kotlin compile, unit tests, R8, Android Lint) strictly
// serialized so --max-workers=2 never stacks memory, while letting testDebugUnitTest use
// maxParallelForks=2 cleanly on its own.
abstract class HeavyVerificationGate : org.gradle.api.services.BuildService<org.gradle.api.services.BuildServiceParameters.None>

val heavyVerificationGate = gradle.sharedServices.registerIfAbsent(
    "heavyVerificationGate",
    HeavyVerificationGate::class.java
) {
    maxParallelUsages.set(1)
}

tasks.configureEach {
    if (name == "testDebugUnitTest" ||
        (name.startsWith("ksp") && name.endsWith("Kotlin")) ||
        (name.startsWith("compile") && name.endsWith("Kotlin")) ||
        (name.startsWith("minify") && name.endsWith("WithR8")) ||
        name.startsWith("lintAnalyze") ||
        name.startsWith("lintVitalAnalyze")
    ) {
        usesService(heavyVerificationGate)
    }
}

// Unit/Android tests declare no KSP processors; skip empty test KSP frontends.
tasks.matching {
    it.name.startsWith("ksp") && (it.name.contains("UnitTest") || it.name.contains("AndroidTest"))
}.configureEach {
    enabled = false
}

// Restoring this task from Gradle's build cache loses Kotlin's local incremental state.
// Keep up-to-date checks and incremental compilation on the persistent daily mirror.
if (providers.gradleProperty("anonDaily").isPresent) {
    tasks.matching { it.name == "compileDebugKotlin" }.configureEach {
        outputs.doNotCacheIf("Keep local Kotlin incremental state") { true }
    }
}
