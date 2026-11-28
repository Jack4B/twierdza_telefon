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
    testImplementation(libs.kotlin.test)
    testImplementation(libs.junit)
}

tasks.withType<Test>().configureEach {
    // Przekazanie ścieżki do próbki feedu (opcjonalny test na prawdziwych danych).
    environment("OPENPHISH_SAMPLE", System.getenv("OPENPHISH_SAMPLE") ?: "")
    environment("URLHAUS_SAMPLE", System.getenv("URLHAUS_SAMPLE") ?: "")
    testLogging { showStandardStreams = true }
}
