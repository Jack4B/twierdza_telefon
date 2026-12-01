package io.github.jack4b.shield.desktop

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.use
import java.io.File
import java.nio.file.Files
import kotlin.test.Test

/** Każdy ekran składa się bez wyjątku (render poza ekranem, bez okna). */
class ScreensTest {
    private fun render(name: String, content: @Composable () -> Unit) {
        ImageComposeScene(1000, 1400) {
            MaterialTheme(colorScheme = darkColorScheme()) { Column { content() } }
        }.use { scene ->
            scene.render()
            val img = scene.render(1_000_000_000)
            File("build/screens").mkdirs()
            File("build/screens/$name.png").writeBytes(org.jetbrains.skia.EncodedImageFormat.PNG.let { img.encodeToData(it)!!.bytes })
        }
    }

    @Test
    fun `ekrany blokera`() {
        val dir = Files.createTempDirectory("tarcza").toFile()
        val store = Store(File(dir, "tarcza.json"))
        val b = Blocker(store, File(dir, "lists"), port = 0)
        render("ochrona-wyl") { ProtectionTab(b, protectionOn = false, busy = false, onToggle = {}, onOpenLists = {}) }
        render("ochrona-wl") { ProtectionTab(b, protectionOn = true, busy = false, onToggle = {}, onOpenLists = {}) }
        render("dziennik") { LogTab(b) }
        render("listy") { ListsTab(b) }
        render("reguly") { BlockerRules(b) }
        render("ustawienia") { SettingsTab(b) {} }
    }
}
