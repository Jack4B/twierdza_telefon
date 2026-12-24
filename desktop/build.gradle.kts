import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose.multiplatform)
}

// Wersja Windows niezależna od Androida (desktop/version.txt) — zmiana tylko w Windows nie wymaga nowego APK.
val appVersion: String = rootProject.file("desktop/version.txt").readText().trim()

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
    implementation(libs.bouncycastle.pkix)
    implementation(libs.jna.platform)
    implementation(libs.kotlinx.coroutines.core)
    testImplementation(kotlin("test"))
}

// Test zgodności kopii: prawdziwe BackupCrypto z aplikacji na Androida (czysty JVM) wkompilowane do testów Windows.
// Jedyna zmiana: teksty z zasobów Androida (AppText.get(R.string.x)) → "x". Logika szyfrowania — bajt w bajt ta sama.
val phoneBackupCrypto by tasks.registering {
    val src = rootProject.file("app/src/main/java/io/github/jack4b/shield/data/backup/BackupCrypto.kt")
    val out = layout.buildDirectory.dir("generated/phoneBackupCrypto")
    inputs.file(src)
    outputs.dir(out)
    doLast {
        val text = src.readText().replace(
            Regex("""io\.github\.jack4b\.shield\.data\.AppText\.get\(io\.github\.jack4b\.shield\.R\.string\.(\w+)\)"""), "\"$1\"",
        )
        check("AppText" !in text && "R.string" !in text) { "BackupCrypto.kt z telefonu odwołuje się do Androida — zaktualizuj phoneBackupCrypto" }
        out.get().file("BackupCrypto.kt").asFile.apply { parentFile.mkdirs() }.writeText(text)
    }
}
kotlin.sourceSets.named("test") { kotlin.srcDir(phoneBackupCrypto) }

// Testy zależne od Windows działają tylko w jobie wydania — bez pełnego komunikatu w logu nie da się ich naprawić.
tasks.withType<Test>().configureEach {
    testLogging { exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
}

// Czcionki jak w telefonie (Space Grotesk, JetBrains Mono — OFL 1.1) — z zasobów aplikacji, bez kopii w repozytorium.
tasks.processResources {
    from(rootProject.file("app/src/main/res/font")) { into("font") }
}

tasks.jar {
    manifest { attributes("Implementation-Version" to appVersion) }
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
