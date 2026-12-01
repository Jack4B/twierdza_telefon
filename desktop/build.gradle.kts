import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose.multiplatform)
}

// Wersja jak w aplikacji na Androida (jedno źródło: app/build.gradle.kts).
val appVersion: String = Regex("versionName = \"([0-9.]+)\"")
    .find(rootProject.file("app/build.gradle.kts").readText())?.groupValues?.get(1) ?: "1.0.0"

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

dependencies {
    implementation(project(":core:engine"))
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)
    implementation(libs.org.json)
    implementation(libs.kotlinx.coroutines.core)
    testImplementation(kotlin("test"))
}

// Czcionki jak w telefonie (Space Grotesk, JetBrains Mono — OFL 1.1) — z zasobów aplikacji, bez kopii w repozytorium.
tasks.processResources {
    from(rootProject.file("app/src/main/res/font")) { into("font") }
}

compose.desktop {
    application {
        mainClass = "io.github.jack4b.shield.desktop.MainKt"
        nativeDistributions {
            targetFormats(TargetFormat.Msi)
            packageName = "Tarcza"
            packageVersion = appVersion
            description = "Tarcza – bloker reklam i zagrożeń, sprawdzanie linków, wiadomości i plików"
            vendor = "Jack4B"
            copyright = "GPL-3.0-or-later"
            licenseFile.set(rootProject.file("LICENSE"))
            includeAllModules = true
            windows {
                menu = true
                menuGroup = "Tarcza"
                shortcut = true
                dirChooser = true
                perUserInstall = true
                iconFile.set(project.file("icons/tarcza.ico"))
                // Stały identyfikator — nowa wersja instalatora aktualizuje poprzednią zamiast instalować obok.
                upgradeUuid = "3f2c9b7e-6a41-4d8e-9c55-1b7e2f0a8d34"
            }
        }
    }
}
