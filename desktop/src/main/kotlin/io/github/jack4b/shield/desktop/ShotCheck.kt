package io.github.jack4b.shield.desktop

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import io.github.jack4b.shield.engine.link.LinkExtractor
import io.github.jack4b.shield.engine.link.LinkReport
import io.github.jack4b.shield.engine.link.Verdict
import io.github.jack4b.shield.engine.message.MessageAnalyzer
import io.github.jack4b.shield.engine.message.MessageReport
import io.github.jack4b.shield.engine.message.ScreenshotText
import io.github.jack4b.shield.engine.security.UssdGuard
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO

/** Sprawdzany zrzut. Tylko w pamięci: obraz znika po zamknięciu Tarczy albo wczytaniu następnego. */
data class ShotState(
    val image: BufferedImage,
    val busy: Boolean = false,
    val text: String = "",
    val report: MessageReport? = null,
    val qr: String? = null,
    val qrLink: LinkReport? = null,
    val error: String? = null,
)

object Shot {
    /** Mniej liter niż tyle to szum, nie wiadomość (jak w telefonie). */
    private const val MIN_LETTERS = 12

    /** [qrLink] liczy się do oceny jak zwykły link: treść bywa niewinna, a groźny jest dopiero kod. */
    fun judge(m: AppModel, text: String, qrLink: LinkReport?): MessageReport =
        MessageAnalyzer(m.linkAnalyzer()).analyze(null, listOfNotNull(text, qrLink?.originalUrl).joinToString("\n"), m.store.messageRules("KEYWORD"), m.store.messageRules("TRUSTED_SENDER").toSet())

    /** Odczyt i ocena. Fałszywy e-mail często ma i tekst, i kod QR, dlatego czytane jest jedno i drugie. */
    fun check(m: AppModel, image: BufferedImage): ShotState {
        val qr = Ocr.qr(image)
        val read = runCatching { Ocr.read(image) }
        val text = ScreenshotText.clean(read.getOrDefault("")).takeIf { it.count(Char::isLetter) >= MIN_LETTERS }.orEmpty()
        val qrLink = qr?.let { LinkExtractor.extract(it).firstOrNull() }?.let { m.linkAnalyzer().analyze(it) }
        return ShotState(
            image = image, text = text, report = if (text.isEmpty()) null else judge(m, text, qrLink),
            qr = qr, qrLink = qrLink,
            error = when {
                read.isFailure -> "Odczyt tekstu nie działa na tym komputerze (${read.exceptionOrNull()?.message}). Przepisz wiadomość do zakładki „Wiadomość”."
                text.isEmpty() && qr == null -> "Nie ma tu czytelnego tekstu ani kodu QR. Zrób zrzut samej wiadomości, bez pomniejszania."
                else -> null
            },
        )
    }

    fun load(file: File): BufferedImage? = runCatching { ImageIO.read(file) }.getOrNull()

    private val IMAGE = setOf("png", "jpg", "jpeg", "bmp", "gif")
    fun isImage(file: File) = file.extension.lowercase() in IMAGE
}

@Composable
fun ShotCheck(m: AppModel) {
    val s = m.shot
    Tile {
        Text("Zrób zrzut wiadomości: Win + Shift + S, a potem Ctrl + V w Tarczy.", style = MaterialTheme.typography.titleMedium)
        Text("Tarcza odczyta tekst i kod QR na tym komputerze i oceni wiadomość razem z linkami. Obraz nie jest wysyłany ani zapisywany.", color = C.textVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TechButton("Wklej zrzut", Icons.Rounded.ContentPaste, filled = true, enabled = s?.busy != true) {
                if (!m.pasteImage()) m.message = AppModel.NO_IMAGE
            }
            TechButton("Wybierz obraz", Icons.Rounded.Image, enabled = s?.busy != true) {
                pickFile("Wybierz zrzut ekranu lub zdjęcie", save = false)?.let(m::checkImageFile)
            }
        }
    }
    if (s == null) return
    if (s.busy) {
        LinearProgressIndicator(Modifier.fillMaxWidth(), color = C.accent, trackColor = C.line)
        Text("Odczytuję tekst…", color = C.textVariant)
    }
    s.error?.let { Tile(border = C.warn.copy(alpha = 0.5f), tint = C.warn) { Text(it) } }
    s.qr?.let { QrTile(m, it, s.qrLink) }
    s.report?.let { MessageResult(m, it) }

    // Obraz obok tekstu: jedna źle odczytana litera w adresie zmienia ocenę, więc trzeba móc porównać.
    val bitmap = remember(s.image) { s.image.toComposeImageBitmap() }
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Tile(Modifier.weight(1f)) {
            TechLabel("twój zrzut")
            Image(bitmap, "Sprawdzany zrzut ekranu", Modifier.fillMaxWidth().heightIn(max = 420.dp), alignment = Alignment.TopStart, contentScale = ContentScale.Inside)
        }
        if (s.report != null) Tile(Modifier.weight(1f)) {
            var edited by remember(s) { mutableStateOf(s.text) }
            TechLabel("odczytany tekst")
            TechField(edited, { edited = it }, "Odczytany tekst", singleLine = false, minHeight = 160)
            Text("Odczyt może pomylić pojedyncze litery. Porównaj adres linku z obrazem i popraw go, jeśli się różni.", style = MaterialTheme.typography.bodySmall, color = C.muted)
            TechButton("Sprawdź ponownie", Icons.Rounded.Search, enabled = edited.isNotBlank() && edited != s.text) {
                m.shot = s.copy(text = edited, report = Shot.judge(m, edited, s.qrLink))
            }
        }
    }
}

@Composable
private fun QrTile(m: AppModel, text: String, link: LinkReport?) {
    val ussd = UssdGuard.inspect(text)
    val st = when {
        ussd != null || link?.verdict == Verdict.DANGEROUS -> Status.DANGER
        link?.verdict == Verdict.SUSPICIOUS -> Status.WARN
        else -> Status.OFF
    }
    Tile(border = if (st == Status.OFF) C.line else st.color.copy(alpha = 0.5f), tint = st.color.takeIf { st != Status.OFF }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                TechLabel("kod qr na zrzucie", color = if (st == Status.OFF) C.muted else st.color)
                SelectionContainer { Text(text, style = T.mono, maxLines = 4) }
                Text(
                    when {
                        ussd != null -> "Ten kod zmienia ustawienia telefonu${ussd.forwardingTarget?.let { " i przekierowuje Twoje połączenia na $it" }.orEmpty()}. Nie skanuj go."
                        link?.verdict == Verdict.DANGEROUS -> "Prowadzi do groźnej strony. Nie skanuj go telefonem."
                        link?.verdict == Verdict.SUSPICIOUS -> "Prowadzi do podejrzanej strony. Lepiej go nie skanować."
                        link != null -> "Prowadzi do strony, w której Tarcza nie widzi nic groźnego."
                        else -> "To nie jest link. Tarcza nic nie otwiera."
                    },
                    color = C.textVariant,
                )
            }
            if (link != null) TechButton("Sprawdź link", Icons.Rounded.Link) { m.check = CheckRequest.Link(link.originalUrl) }
        }
    }
}
