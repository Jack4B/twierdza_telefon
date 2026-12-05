package io.github.jack4b.shield.engine.backup

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/** Gotowe 1-tap profile ochrony Tarczy 2.0. */
enum class ProtectionProfile {
    /** Codzienny: zbalansowana ochrona reklam, bezpieczeństwa, banków i połączeń. */
    DAILY,

    /** Maksymalna prywatność: rozszerzone listy, NRD, DNS Rebinding, blokada nowych aplikacji, Clean View bez JS. */
    MAX_PRIVACY,

    /** Podróż / Publiczne Wi-Fi: strażnik Wi-Fi, szyfrowany DoH, DNS Rebinding, NRD, ostrzeżenia Anti-Vishing. */
    TRAVEL,
}

/** Kompaktowy zestaw ustawień i reguł do przenoszenia kodem QR (bez kluczy API i bez historii). */
data class QrConfigPayload(
    val profile: ProtectionProfile = ProtectionProfile.DAILY,
    val upstream: String = "QUAD9",
    val encryptedDns: Boolean = true,
    val dnsRebindingGuard: Boolean = true,
    val blockNewApps: Boolean = false,
    val publicWifiGuard: Boolean = true,
    val cleanViewNoJs: Boolean = false,
    val antiVishingAlert: Boolean = true,
    val lists: List<String> = emptyList(),
    val blockedDomains: List<String> = emptyList(),
    val allowedDomains: List<String> = emptyList(),
    val callBlockedNumbers: List<String> = emptyList(),
    val callTrustedNumbers: List<String> = emptyList(),
    val messageKeywords: List<String> = emptyList(),
)

/**
 * Koder/dekoder konfiguracji Tarczy do kodu QR (`tarcza-qr:v1:<base64url(gzip(json))>`).
 * Umożliwia błyskawiczne przeniesienie profilu i reguł (np. konfiguracja telefonu dla rodziców)
 * w 100% offline i bez przekazywania kluczy API czy haseł.
 */
object QrConfigCodec {
    const val PREFIX = "tarcza-qr:v1:"
    private const val MAX_ITEMS_PER_LIST = 25

    fun isQrConfig(text: String): Boolean = text.trim().startsWith(PREFIX)

    fun encode(payload: QrConfigPayload): String {
        val json = buildJsonObject {
            put("p", payload.profile.name)
            put("u", payload.upstream)
            put("doh", payload.encryptedDns)
            put("reb", payload.dnsRebindingGuard)
            put("bna", payload.blockNewApps)
            put("wfg", payload.publicWifiGuard)
            put("njs", payload.cleanViewNoJs)
            put("vsh", payload.antiVishingAlert)
            put("l", strArray(payload.lists.take(MAX_ITEMS_PER_LIST)))
            put("bd", strArray(payload.blockedDomains.take(MAX_ITEMS_PER_LIST)))
            put("ad", strArray(payload.allowedDomains.take(MAX_ITEMS_PER_LIST)))
            put("cb", strArray(payload.callBlockedNumbers.take(MAX_ITEMS_PER_LIST)))
            put("ct", strArray(payload.callTrustedNumbers.take(MAX_ITEMS_PER_LIST)))
            put("mk", strArray(payload.messageKeywords.take(MAX_ITEMS_PER_LIST)))
        }.toString()

        val gz = ByteArrayOutputStream().use { bos ->
            GZIPOutputStream(bos).use { it.write(json.toByteArray(Charsets.UTF_8)) }
            bos.toByteArray()
        }
        return PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(gz)
    }

    fun decode(text: String): QrConfigPayload? = runCatching {
        val trimmed = text.trim()
        if (!trimmed.startsWith(PREFIX)) return null
        val b64 = trimmed.removePrefix(PREFIX)
        val compressed = Base64.getUrlDecoder().decode(b64)
        if (compressed.size > 8_192) return null
        val raw = GZIPInputStream(ByteArrayInputStream(compressed)).use { gis ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(1024)
            var total = 0
            while (true) {
                val n = gis.read(buf)
                if (n < 0) break
                total += n
                if (total > 32_768) return null // Ochrona przed bombą GZIP
                out.write(buf, 0, n)
            }
            out.toString(Charsets.UTF_8.name())
        }
        val obj = Json.parseToJsonElement(raw).jsonObject
        QrConfigPayload(
            profile = obj["p"]?.jsonPrimitive?.content?.let { runCatching { ProtectionProfile.valueOf(it) }.getOrNull() } ?: ProtectionProfile.DAILY,
            upstream = obj["u"]?.jsonPrimitive?.content ?: "QUAD9",
            encryptedDns = obj["doh"]?.jsonPrimitive?.booleanOrNull ?: true,
            dnsRebindingGuard = obj["reb"]?.jsonPrimitive?.booleanOrNull ?: true,
            blockNewApps = obj["bna"]?.jsonPrimitive?.booleanOrNull ?: false,
            publicWifiGuard = obj["wfg"]?.jsonPrimitive?.booleanOrNull ?: true,
            cleanViewNoJs = obj["njs"]?.jsonPrimitive?.booleanOrNull ?: false,
            antiVishingAlert = obj["vsh"]?.jsonPrimitive?.booleanOrNull ?: true,
            lists = readStrList(obj, "l"),
            blockedDomains = readStrList(obj, "bd"),
            allowedDomains = readStrList(obj, "ad"),
            callBlockedNumbers = readStrList(obj, "cb"),
            callTrustedNumbers = readStrList(obj, "ct"),
            messageKeywords = readStrList(obj, "mk"),
        )
    }.getOrNull()

    private fun strArray(items: List<String>): JsonArray = buildJsonArray {
        items.forEach { add(JsonPrimitive(it)) }
    }

    private fun readStrList(obj: JsonObject, key: String): List<String> =
        obj[key]?.jsonArray?.mapNotNull { runCatching { it.jsonPrimitive.content }.getOrNull() }.orEmpty()
}
