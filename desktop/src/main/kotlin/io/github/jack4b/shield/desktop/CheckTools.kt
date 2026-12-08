package io.github.jack4b.shield.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.jack4b.shield.engine.call.CallVerdictLevel
import io.github.jack4b.shield.engine.call.CombinedCallReputation
import io.github.jack4b.shield.engine.call.NumberInfo
import io.github.jack4b.shield.engine.call.PhoneNumberInfo
import io.github.jack4b.shield.engine.call.PhoneNumbers
import io.github.jack4b.shield.engine.call.PolishCallReputation
import kotlinx.coroutines.launch
import java.util.Locale

// ================================================================ Numer telefonu (offline UKE + polskie bazy spamu)

@Composable
internal fun PhoneCheck(m: AppModel, seed: String) {
    var input by remember(seed) { mutableStateOf(seed) }
    var normalized by remember(seed) { mutableStateOf<String?>(null) }
    var info by remember(seed) { mutableStateOf<NumberInfo?>(null) }
    var invalid by remember(seed) { mutableStateOf(false) }
    var online by remember(seed) { mutableStateOf<CombinedCallReputation?>(null) }
    var onlineBusy by remember(seed) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun analyzeOffline() {
        val raw = input.trim()
        if (raw.isEmpty()) return
        val n = PhoneNumbers.normalize(raw)
        if (n == null || n.count(Char::isDigit) < 4) {
            normalized = null
            info = null
            invalid = true
            online = null
            return
        }
        normalized = n
        info = PhoneNumberInfo.describe(n)
        invalid = false
        online = null
    }

    LaunchedEffect(seed) { if (seed.isNotBlank()) analyzeOffline() }

    TechField(
        input,
        { input = it },
        "Wpisz lub wklej numer telefonu, np. +48 732 201 234 albo 500 600 700",
        leading = Icons.Rounded.Phone,
        mono = true,
        onSubmit = ::analyzeOffline,
    ) {
        if (input.isNotEmpty()) IconTile(Icons.Rounded.Close, "Wyczyść") { input = ""; normalized = null; info = null; online = null; invalid = false }
        IconTile(Icons.Rounded.ContentPaste, "Wklej ze schowka") { Clipboard.text()?.let { input = it.trim(); analyzeOffline() } }
        TechButton("Sprawdź", filled = true, enabled = input.isNotBlank()) { analyzeOffline() }
    }

    if (invalid) {
        Tile { Text("To nie wygląda na poprawny numer telefonu. Podaj np. 9 cyfr albo numer z kodem kraju (+48…).", color = C.textVariant) }
        return
    }

    val num = normalized ?: return
    val inf = info ?: return
    val natPl = PolishCallReputation.nationalPl(num)
    val offlineStatus = when {
        inf.kind == NumberInfo.Kind.PREMIUM || inf.kind == NumberInfo.Kind.SATELLITE -> Status.DANGER
        inf.kind == NumberInfo.Kind.VOIP || inf.voipPool -> Status.WARN
        else -> Status.ACCENT
    }

    Tile(border = offlineStatus.color.copy(alpha = 0.45f), tint = offlineStatus.color) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TechLabel("${offlineStatus.glyph} identyfikacja offline (uke / itu-t)", Modifier.weight(1f), color = offlineStatus.color)
            TechLabel(kindLabelPl(inf.kind))
        }
        SelectionContainer {
            Text(PhoneNumbers.format(num), style = MaterialTheme.typography.headlineMedium, color = C.text)
        }
        val facts = buildList {
            inf.region?.let { add("Strefa numeracyjna: $it") }
            inf.countryIso?.let { iso ->
                val country = runCatching { Locale("", iso).getDisplayCountry(PL) }.getOrNull().orEmpty().ifBlank { iso.uppercase() }
                add("Kraj: $country (+${inf.countryCode})")
            }
            inf.carrierHint?.let { add("Pierwotna pula UKE: $it") }
            if (inf.voipPool) add("Uwaga: pula hurtowa VoIP / call-center — często wykorzystywana w telemarketingu i kampaniach masowych.")
            if (inf.kind == NumberInfo.Kind.PREMIUM) add("Numer o podwyższonej opłacie (70x) — oddzwonienie może być bardzo kosztowne!")
            if (inf.kind == NumberInfo.Kind.SATELLITE) add("Numer satelitarny / międzynarodowy — częsty w oszustwach wangiri (nie oddzwaniaj!).")
        }
        facts.forEach { Text("· $it", color = C.textVariant, style = MaterialTheme.typography.bodyMedium) }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            TechButton(
                if (onlineBusy) "Sprawdzam polskie bazy…" else "Sprawdź online (OdebraćTelefon · Nieznany-Numer · Tellows)",
                Icons.Rounded.Cloud,
                filled = true,
                enabled = !onlineBusy,
            ) {
                onlineBusy = true
                scope.launch {
                    online = DesktopOnlineChecks.checkPhoneReputation(num, m.store)
                    onlineBusy = false
                }
            }
            if (natPl != null) {
                TechButton("Zgłoś spam (PhoneBlock)", Icons.Rounded.OpenInNew) {
                    openUrl("https://phoneblock.net/phoneblock/nums/${num.removePrefix("+")}")
                }
            }
        }
    }

    if (onlineBusy) LinearProgressIndicator(Modifier.fillMaxWidth(), color = C.accent, trackColor = C.line)

    online?.let { rep ->
        val st = when (rep.level) {
            CallVerdictLevel.SPAM -> Status.DANGER
            CallVerdictLevel.SUSPICIOUS -> Status.WARN
            CallVerdictLevel.SAFE -> Status.ON
            CallVerdictLevel.NEUTRAL -> Status.OFF
        }
        Tile(border = st.color.copy(alpha = 0.5f), tint = st.color) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TechLabel("${st.glyph} wynik z polskich baz opinii", Modifier.weight(1f), color = st.color)
                if (rep.totalReports > 0) Badge("${rep.totalReports} zgłoszeń", st.color, st.container)
            }
            Text(
                when (rep.level) {
                    CallVerdictLevel.SPAM -> "Uwaga — potwierdzony spam / oszustwo"
                    CallVerdictLevel.SUSPICIOUS -> "Podejrzany numer — negatywne opinie"
                    CallVerdictLevel.SAFE -> "Pozytywne opinie — wygląda bezpiecznie"
                    CallVerdictLevel.NEUTRAL -> if (rep.sources.isEmpty()) "Brak odpowiedzi z baz (lub numer zagraniczny)" else "Brak zgłoszeń spamu w polskich bazach"
                },
                style = MaterialTheme.typography.headlineSmall,
                color = st.color,
            )
            rep.primaryCategory?.let { Text("Kategoria: $it", color = C.text) }
            rep.operatorHint?.let { Text("Operator wg baz: $it", color = C.textVariant, style = MaterialTheme.typography.bodySmall) }
        }

        if (rep.sources.isNotEmpty()) {
            SectionHeader("źródła · ${rep.sources.size}")
            GroupCard(
                rows = rep.sources.map { src ->
                    {
                        val sc = when (src.level) {
                            CallVerdictLevel.SPAM -> Triple("spam", C.danger, C.dangerContainer)
                            CallVerdictLevel.SUSPICIOUS -> Triple("uwaga", C.warn, C.warnContainer)
                            CallVerdictLevel.SAFE -> Triple("ok", C.safe, C.safeContainer)
                            CallVerdictLevel.NEUTRAL -> Triple("brak", C.textVariant, C.unknownContainer)
                        }
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Box(Modifier.width(64.dp)) { Badge(sc.first, sc.second, sc.third) }
                            Column(Modifier.weight(1f)) {
                                Text(src.sourceName, style = MaterialTheme.typography.titleSmall)
                                val sub = buildList {
                                    src.score?.let { add("ocena Tellows $it/9") }
                                    if (src.negativeCount > 0) add("${src.negativeCount} negatywnych")
                                    if (src.positiveCount > 0) add("${src.positiveCount} pozytywnych")
                                    if (src.searches > 0) add("${fmt(src.searches)} wyszukań")
                                    src.category?.let { add(it) }
                                }.joinToString(" · ").ifEmpty { "brak zgłoszeń" }
                                Text(sub, style = MaterialTheme.typography.bodySmall, color = C.textVariant)
                            }
                        }
                    }
                },
            )
        }

        if (rep.comments.isNotEmpty()) {
            SectionHeader("ostatnie komentarze użytkowników")
            GroupCard(
                rows = rep.comments.map { comment ->
                    {
                        Text(
                            "„$comment”",
                            style = MaterialTheme.typography.bodyMedium,
                            color = C.textVariant,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp),
                        )
                    }
                },
            )
        }
    }
}

private fun kindLabelPl(k: NumberInfo.Kind): String = when (k) {
    NumberInfo.Kind.MOBILE -> "komórkowy pl"
    NumberInfo.Kind.LANDLINE -> "stacjonarny pl"
    NumberInfo.Kind.VOIP -> "voip (39)"
    NumberInfo.Kind.TOLL_FREE -> "bezpłatny 800"
    NumberInfo.Kind.SHARED_COST -> "infolinia 801/804"
    NumberInfo.Kind.PREMIUM -> "premium 70x"
    NumberInfo.Kind.SHORT -> "numer skrócony"
    NumberInfo.Kind.DOMESTIC -> "krajowy"
    NumberInfo.Kind.FOREIGN -> "zagraniczny"
    NumberInfo.Kind.SATELLITE -> "satelitarny / wangiri"
    NumberInfo.Kind.UNKNOWN -> "nieznany"
}

// ================================================================ Hasło / Wyciek (HIBP k-anonymity, tylko 5 znaków SHA-1)

@Composable
internal fun PasswordCheck() {
    var pwd by remember { mutableStateOf("") }
    var breachCount by remember { mutableStateOf<Long?>(null) }
    var breachError by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    Text(
        "Lokalna ocena siły hasła działa w 100% offline. Opcjonalne sprawdzenie wycieków (Have I Been Pwned) wysyła WYŁĄCZNIE pierwsze 5 znaków skrótu SHA-1 (k-anonimowość) — Twoje hasło nigdy nie opuszcza komputera.",
        color = C.textVariant,
    )

    TechField(
        pwd,
        { pwd = it; breachCount = null; breachError = null },
        "Wpisz hasło do sprawdzenia (nie jest nigdzie zapisywane)",
        leading = Icons.Rounded.Key,
        mono = true,
        password = true,
    ) {
        if (pwd.isNotEmpty()) IconTile(Icons.Rounded.Close, "Wyczyść") { pwd = ""; breachCount = null; breachError = null }
        TechButton(
            if (busy) "Sprawdzam…" else "Sprawdź wycieki (HIBP)",
            Icons.Rounded.Shield,
            filled = true,
            enabled = pwd.isNotEmpty() && !busy,
        ) {
            busy = true
            breachError = null
            scope.launch {
                DesktopOnlineChecks.checkPasswordBreach(pwd).fold(
                    onSuccess = { breachCount = it },
                    onFailure = { breachError = it.message ?: "Błąd połączenia z HIBP" },
                )
                busy = false
            }
        }
    }

    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth(), color = C.accent, trackColor = C.line)

    if (pwd.isNotEmpty()) {
        val st = DesktopOnlineChecks.evaluatePasswordStrength(pwd)
        val status = when (st.score) {
            0, 1 -> Status.DANGER
            2 -> Status.WARN
            else -> Status.ON
        }
        Tile(border = status.color.copy(alpha = 0.45f), tint = status.color) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TechLabel("${status.glyph} ocena offline", Modifier.weight(1f), color = status.color)
                TechLabel("${st.length} znaków · ~${st.entropyBits} bitów entropii")
            }
            Text(st.label, style = MaterialTheme.typography.headlineSmall, color = status.color)
            SegmentBar(5, { i -> if (i <= st.score) status.color else C.line })
            st.tips.forEach { Text("· $it", color = C.textVariant, style = MaterialTheme.typography.bodySmall) }
        }
    }

    breachError?.let { err ->
        Tile(border = C.warn.copy(alpha = 0.5f), tint = C.warn) {
            TechLabel("▲ nie udało się sprawdzić wycieku", color = C.warn)
            Text(err, color = C.textVariant)
        }
    }

    breachCount?.let { n ->
        val safe = n == 0L
        val st = if (safe) Status.ON else Status.DANGER
        Tile(border = st.color.copy(alpha = 0.5f), tint = st.color) {
            TechLabel("${st.glyph} baza wycieków have i been pwned (k-anonimowość)", color = st.color)
            Text(
                if (safe) "Nie znaleziono w znanych wyciekach danych"
                else "Uwaga! To hasło pojawiło się w wyciekach ${fmt(n)} razy",
                style = MaterialTheme.typography.headlineSmall,
                color = st.color,
            )
            Text(
                if (safe) "Hasło nie występuje w publicznych bazach przejętych haseł. Pamiętaj, aby nie używać tego samego hasła w dwóch serwisach."
                else "To hasło jest znane cyberprzestępcom i trafia do słowników ataków. Zmień je jak najszybciej (szczególnie w bankowości i poczcie) i włącz 2FA.",
                color = C.textVariant,
            )
        }
    }

    // ---- Walidator numeru konta NRB / IBAN (ochrona przed podmianą schowka)
    SectionHeader("walidator konta bankowego nrb / iban (offline)")
    var ibanInput by remember { mutableStateOf("") }
    TechField(
        ibanInput,
        { ibanInput = it },
        "Wklej 26 cyfr polskiego NRB lub międzynarodowy IBAN (wykrywa podmianę przez malware)",
        leading = Icons.Rounded.Shield,
        mono = true,
    ) {
        if (ibanInput.isNotEmpty()) IconTile(Icons.Rounded.Close, "Wyczyść") { ibanInput = "" }
        IconTile(Icons.Rounded.ContentPaste, "Wklej ze schowka") { Clipboard.text()?.let { ibanInput = it.trim() } }
    }
    if (ibanInput.isNotBlank()) {
        val v = io.github.jack4b.shield.engine.security.IbanValidator.validate(ibanInput)
        val st = if (v.valid) Status.ON else Status.DANGER
        Tile(border = st.color.copy(alpha = 0.5f), tint = st.color) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TechLabel("${st.glyph} walidacja iso 13616 (mod 97)", Modifier.weight(1f), color = st.color)
                if (v.countryCode.isNotEmpty()) Badge(v.countryCode, st.color, st.container)
            }
            Text(
                if (v.valid) "Poprawny numer rachunku" else when (v.reason) {
                    io.github.jack4b.shield.engine.security.IbanValidation.Reason.TOO_SHORT -> "Numer jest za krótki"
                    io.github.jack4b.shield.engine.security.IbanValidation.Reason.WRONG_LENGTH -> "Nieprawidłowa długość dla kraju ${v.countryCode}"
                    io.github.jack4b.shield.engine.security.IbanValidation.Reason.BAD_CHECKSUM -> "Błędna suma kontrolna — uwaga na literówkę lub podmianę konta!"
                    else -> "Nieprawidłowy format numeru rachunku"
                },
                style = MaterialTheme.typography.headlineSmall,
                color = st.color,
            )
            if (v.formatted.isNotEmpty()) SelectionContainer { Text(v.formatted, style = T.mono, color = C.text) }
            v.bankName?.let { Text("Bank (wg kodu NBP): $it", color = C.textVariant) }
        }
    }
}

// ================================================================ Czyszczenie EXIF / GPS ze zdjęć (bezstratnie, offline)

@Composable
internal fun ExifStripCheck(m: AppModel) {
    var selectedFile by remember { mutableStateOf<java.io.File?>(null) }
    var result by remember { mutableStateOf<io.github.jack4b.shield.engine.privacy.StripResult?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    fun inspectFile(f: java.io.File) {
        selectedFile = f
        error = null
        result = runCatching {
            val bytes = f.readBytes()
            io.github.jack4b.shield.engine.privacy.ImageMetadataStripper.strip(bytes)
        }.getOrElse {
            error = it.message ?: "Nie udało się odczytać pliku"
            null
        }
    }

    Text(
        "Bezstratne usuwanie metadanych EXIF, współrzędnych GPS, modelu aparatu i daty ze zdjęć JPEG i PNG (100% offline, bez utraty jakości obrazu). Idealne przed wysłaniem zdjęcia na OLX, Vinted lub komunikator.",
        color = C.textVariant,
    )

    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        TechButton("Wybierz zdjęcie (JPEG / PNG)", Icons.Rounded.Search, filled = true) {
            pickFile("Wybierz zdjęcie do oczyszczenia z EXIF/GPS", save = false)?.let(::inspectFile)
        }
        val f = selectedFile
        val r = result
        if (f != null && r != null && r.summary.format != io.github.jack4b.shield.engine.privacy.ImageFormat.UNKNOWN) {
            TechButton("Zapisz czyste zdjęcie…", Icons.Rounded.Shield, filled = true, color = C.safe) {
                val base = f.nameWithoutExtension
                val ext = f.extension.ifBlank { if (r.summary.format == io.github.jack4b.shield.engine.privacy.ImageFormat.PNG) "png" else "jpg" }
                pickFile("Zapisz oczyszczone zdjęcie", save = true, suggested = "${base}_clean.$ext")?.let { out ->
                    runCatching {
                        out.writeBytes(r.cleanBytes)
                        m.message = "Zapisano czyste zdjęcie bez metadanych: ${out.name}"
                    }.onFailure { m.message = "Błąd zapisu: ${it.message}" }
                }
            }
        }
    }

    error?.let { err ->
        Tile(border = C.danger.copy(alpha = 0.5f), tint = C.danger) {
            TechLabel("● błąd odczytu", color = C.danger)
            Text(err, color = C.textVariant)
        }
    }

    val r = result ?: return
    val s = r.summary
    val st = when {
        s.format == io.github.jack4b.shield.engine.privacy.ImageFormat.UNKNOWN -> Status.WARN
        s.hasGps -> Status.DANGER
        s.hasMetadata -> Status.WARN
        else -> Status.ON
    }
    Tile(border = st.color.copy(alpha = 0.5f), tint = st.color) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TechLabel("${st.glyph} analiza metadanych (${s.format.name.lowercase()})", Modifier.weight(1f), color = st.color)
            selectedFile?.let { TechLabel(it.name) }
        }
        Text(
            when {
                s.format == io.github.jack4b.shield.engine.privacy.ImageFormat.UNKNOWN -> "Nieobsługiwany format — wybierz zdjęcie JPEG lub PNG"
                s.hasGps -> "Uwaga! Zdjęcie zawiera lokalizację GPS"
                s.hasMetadata -> "Wykryto metadane EXIF / XMP (${fmt(s.bytesRemoved)} B do usunięcia)"
                else -> "Zdjęcie jest już czyste — brak ukrytych metadanych"
            },
            style = MaterialTheme.typography.headlineSmall,
            color = st.color,
        )
        s.gpsCoordinates?.let { Text("· Współrzędne GPS: $it", color = C.danger) }
        s.cameraLabel?.let { Text("· Urządzenie / aparat: $it", color = C.textVariant) }
        s.dateTime?.let { Text("· Data wykonania: $it", color = C.textVariant) }
        s.software?.let { Text("· Oprogramowanie: $it", color = C.textVariant) }
        if (s.removedSections.isNotEmpty()) {
            Text("· Sekcje do usunięcia: ${s.removedSections.joinToString(", ")} (${fmt(s.bytesRemoved)} B)", color = C.textVariant)
        }
    }
}
