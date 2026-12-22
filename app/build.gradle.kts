import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.roborazzi)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
}

// Podpis wydania z pliku keystore.properties (poza repozytorium, .gitignore):
// storeFile=/ścieżka/do/tarcza-release.jks, storePassword=…, keyAlias=…, keyPassword=…
// Bez pliku build release jest niepodpisany — tak buduje F-Droid (podpisuje sam albo porównuje z podpisem autora).
val releaseKeystore: Properties? = rootProject.file("keystore.properties").takeIf { it.exists() }?.let { f ->
    Properties().apply { f.inputStream().use { load(it) } }
}

android {
    namespace = "io.github.jack4b.shield"
    compileSdk = 36

    defaultConfig {
        applicationId = "io.github.jack4b.shield"
        minSdk = 29
        targetSdk = 36
        versionCode = 95
        versionName = "6.1.0"
        // Telefony są na ARM; bez bibliotek x86 APK jest o ok. 6 MB mniejszy.
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
    }

    signingConfigs {
        releaseKeystore?.let { p ->
            create("release") {
                storeFile = file(p.getProperty("storeFile"))
                storePassword = p.getProperty("storePassword")
                keyAlias = p.getProperty("keyAlias")
                keyPassword = p.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        // Do testów na telefonie: kod jak w release (R8, ~5,7 MB), podpis kluczem debug.
        // Osobny applicationId — można mieć obok wersji z F-Droid. NIE do dystrybucji.
        create("preview") {
            initWith(getByName("release"))
            applicationIdSuffix = ".preview"
            versionNameSuffix = "-preview"
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += "release"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
        aidl = true
    }

    // F-Droid / reproducible builds: bez blobu z metadanymi zależności podpisanego kluczem Google.
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    // Schematy Room dostępne w testach migracji (Robolectric czyta assety wariantu; release ich nie zawiera).
    sourceSets.getByName("debug").assets.srcDir("$projectDir/schemas")

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all {
                it.systemProperty("robolectric.pixelCopyRenderMode", "hardware")
                // Opcjonalny test na żywo (LiveFeedTest) — domyślnie pomijany.
                it.environment("LIVE_FEEDS", System.getenv("LIVE_FEEDS") ?: "")
                it.environment("URLHAUS_KEY", System.getenv("URLHAUS_KEY") ?: "")
                it.testLogging.showStandardStreams = true
                // Szybszy przebieg lokalnie: `-PtestForks=3` (klasy testów równolegle). Bez parametru jak dotąd: jeden proces.
                it.maxParallelForks = providers.gradleProperty("testForks").map(String::toInt).getOrElse(1)
            }
        }
    }

    // Lista języków dla „Język aplikacji” w ustawieniach systemu (Android 13+) — z folderów values-*.
    androidResources {
        generateLocaleConfig = true
    }

    packaging {
        // Biblioteki odczytu tekstu spakowane w APK: pobieranie mniejsze o ok. 7 MB.
        jniLibs.useLegacyPackaging = true
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
        resources.excludes += "/META-INF/versions/9/OSGI-INF/MANIFEST.MF"
    }
}

room {
    // Schematy w repo — migracje i reproducible builds.
    schemaDirectory("$projectDir/schemas")
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(project(":core:engine"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.security.crypto)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.zxing.core)
    implementation(libs.tesseract4android)
    implementation(libs.shizuku.api)
    implementation(libs.shizuku.provider)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons.extended)
    implementation(libs.compose.ui.tooling.preview)
    debugImplementation(libs.compose.ui.tooling)

    testImplementation(libs.junit)
    testImplementation(libs.kotlin.test)
    // Zrzuty ekranu na JVM (Robolectric + Roborazzi): ./gradlew :app:recordRoborazziDebug
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.room.testing)
    testImplementation(libs.androidx.test.junit)
    testImplementation(libs.compose.ui.test.junit4)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.roborazzi.junit.rule)
    debugImplementation(libs.compose.ui.test.manifest)
}
