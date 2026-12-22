import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.jvm)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    // Parsowanie odpowiedzi API feedów (czysty Kotlin, bez Androida).
    implementation(libs.kotlinx.serialization.json)
    // Lokalny urząd certyfikacji X.509v3 z Name Constraints (wspólny dla Androida i Windows).
    implementation(libs.bouncycastle.pkix)
    testImplementation(libs.kotlin.test)
    testImplementation(libs.junit)
    // Ten sam dostawca szyfrów co w Androidzie (test WireGuarda).
    testImplementation(libs.conscrypt)
}

tasks.withType<Test>().configureEach {
    // Przekazanie ścieżki do próbki feedu (opcjonalny test na prawdziwych danych).
    environment("OPENPHISH_SAMPLE", System.getenv("OPENPHISH_SAMPLE") ?: "")
    environment("URLHAUS_SAMPLE", System.getenv("URLHAUS_SAMPLE") ?: "")
    environment("KADHOSTS_SAMPLE", System.getenv("KADHOSTS_SAMPLE") ?: "")
    environment("HAGEZI_SAMPLE", System.getenv("HAGEZI_SAMPLE") ?: "")
    environment("ADBLOCK_SAMPLE", System.getenv("ADBLOCK_SAMPLE") ?: "")
    environment("WG_INTEROP", System.getenv("WG_INTEROP") ?: "")
    testLogging { showStandardStreams = true }
}
