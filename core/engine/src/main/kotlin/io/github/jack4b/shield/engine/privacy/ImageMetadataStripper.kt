package io.github.jack4b.shield.engine.privacy

import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets

/** Format obrazu obsłużony bezstratnie w silniku. */
enum class ImageFormat { JPEG, PNG, UNKNOWN }

/** Podsumowanie wykrytych i usuniętych metadanych ze zdjęcia. */
data class MetadataSummary(
    val format: ImageFormat,
    val hasGps: Boolean = false,
    val gpsCoordinates: String? = null,
    val cameraMake: String? = null,
    val cameraModel: String? = null,
    val dateTime: String? = null,
    val software: String? = null,
    val removedSections: List<String> = emptyList(),
    val bytesRemoved: Int = 0,
) {
    val hasMetadata: Boolean
        get() = hasGps || cameraMake != null || cameraModel != null || dateTime != null || software != null || removedSections.isNotEmpty()

    val cameraLabel: String?
        get() = listOfNotNull(cameraMake?.trim()?.takeIf(String::isNotBlank), cameraModel?.trim()?.takeIf(String::isNotBlank))
            .distinct()
            .joinToString(" ")
            .takeIf(String::isNotBlank)
}

/** Wynik czyszczenia metadanych: czyste bajty (bez straty jakości pikseli) + raport. */
data class StripResult(
    val cleanBytes: ByteArray,
    val summary: MetadataSummary,
)

/**
 * Bezstratny silnik inspekcji i usuwania metadanych EXIF, GPS, XMP, IPTC i komentarzy ze zdjęć JPEG oraz PNG.
 * Działa w 100% offline na surowych segmentach binarnych — nie rekompresuje pikseli JPEG/PNG.
 */
object ImageMetadataStripper {

    private val PNG_SIG = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
    private val PNG_STRIP_CHUNKS = setOf("eXIf", "tEXt", "iTXt", "zTXt", "tIME")

    fun detectFormat(bytes: ByteArray): ImageFormat = when {
        bytes.size >= 2 && (bytes[0].toInt() and 0xFF) == 0xFF && (bytes[1].toInt() and 0xFF) == 0xD8 -> ImageFormat.JPEG
        bytes.size >= 8 && PNG_SIG.indices.all { bytes[it] == PNG_SIG[it] } -> ImageFormat.PNG
        else -> ImageFormat.UNKNOWN
    }

    /** Usuwa wszystkie prywatne metadane ze zdjęcia (JPEG/PNG bezstratnie) i zwraca raport. */
    fun strip(bytes: ByteArray): StripResult = when (detectFormat(bytes)) {
        ImageFormat.JPEG -> stripJpeg(bytes)
        ImageFormat.PNG -> stripPng(bytes)
        ImageFormat.UNKNOWN -> StripResult(bytes, MetadataSummary(ImageFormat.UNKNOWN))
    }

    private fun stripJpeg(data: ByteArray): StripResult {
        val out = ByteArrayOutputStream(data.size)
        out.write(0xFF)
        out.write(0xD8) // SOI

        var pos = 2
        val removed = linkedSetOf<String>()
        var bytesRemoved = 0
        var parsedExif = ExifDetails()

        while (pos + 1 < data.size) {
            if ((data[pos].toInt() and 0xFF) != 0xFF) {
                // Reszta strumienia (uszkodzony lub już dane skanu)
                out.write(data, pos, data.size - pos)
                break
            }
            while (pos < data.size && (data[pos].toInt() and 0xFF) == 0xFF) pos++
            if (pos >= data.size) break
            val marker = data[pos++].toInt() and 0xFF

            // Start of Scan (SOS) — kopiujemy nagłówek i cały strumień obrazu do końca (w tym EOI)
            if (marker == 0xDA) {
                out.write(0xFF)
                out.write(marker)
                out.write(data, pos, data.size - pos)
                break
            }
            // EOI lub markery bez długości (RST0-7, TEM)
            if (marker == 0xD9 || marker == 0x01 || marker in 0xD0..0xD7) {
                out.write(0xFF)
                out.write(marker)
                if (marker == 0xD9) break
                continue
            }
            if (pos + 2 > data.size) break
            val segLen = ((data[pos].toInt() and 0xFF) shl 8) or (data[pos + 1].toInt() and 0xFF)
            if (segLen < 2 || pos + segLen > data.size) {
                out.write(0xFF)
                out.write(marker)
                out.write(data, pos, data.size - pos)
                break
            }
            val payloadStart = pos + 2
            val payloadLen = segLen - 2

            val shouldStrip = when {
                marker == 0xE1 -> { // APP1: EXIF lub XMP
                    if (startsWithAscii(data, payloadStart, payloadLen, "Exif\u0000\u0000")) {
                        removed += "EXIF"
                        val details = parseExifTiff(data, payloadStart + 6, payloadLen - 6)
                        parsedExif = parsedExif.merge(details)
                    } else if (startsWithAscii(data, payloadStart, payloadLen, "http://ns.adobe.com/xap/")) {
                        removed += "XMP"
                    } else {
                        removed += "APP1"
                    }
                    true
                }
                marker == 0xED -> { removed += "IPTC"; true } // APP13
                marker == 0xFE -> { removed += "COM"; true } // Komentarz JPEG
                marker == 0xE2 -> {
                    // Zachowaj profil kolorów ICC_PROFILE, usuń inne APP2 (np. MPF/miniaturki)
                    val isIcc = startsWithAscii(data, payloadStart, payloadLen, "ICC_PROFILE\u0000")
                    if (!isIcc) removed += "APP2"
                    !isIcc
                }
                marker in 0xE3..0xEF -> {
                    // APP3..APP15 (Meta, Samsung/Xiaomi/Apple maker tags, Adobe, Ducky)
                    removed += "APP${marker - 0xE0}"
                    true
                }
                else -> false
            }

            if (shouldStrip) {
                bytesRemoved += segLen + 2
            } else {
                out.write(0xFF)
                out.write(marker)
                out.write(data, pos, segLen)
            }
            pos += segLen
        }

        if (parsedExif.hasGps) removed += "GPS"

        return StripResult(
            cleanBytes = out.toByteArray(),
            summary = MetadataSummary(
                format = ImageFormat.JPEG,
                hasGps = parsedExif.hasGps,
                gpsCoordinates = parsedExif.gpsCoordinates,
                cameraMake = parsedExif.make,
                cameraModel = parsedExif.model,
                dateTime = parsedExif.dateTime,
                software = parsedExif.software,
                removedSections = removed.toList(),
                bytesRemoved = bytesRemoved,
            ),
        )
    }

    private fun stripPng(data: ByteArray): StripResult {
        val out = ByteArrayOutputStream(data.size)
        out.write(PNG_SIG)
        var pos = 8
        val removed = linkedSetOf<String>()
        var bytesRemoved = 0
        var parsedExif = ExifDetails()

        while (pos + 12 <= data.size) {
            val len = u32be(data, pos)
            val totalChunk = 12L + len.toLong()
            if (len < 0 || pos + totalChunk > data.size) {
                out.write(data, pos, data.size - pos)
                break
            }
            val type = String(data, pos + 4, 4, StandardCharsets.US_ASCII)
            if (type in PNG_STRIP_CHUNKS) {
                removed += type
                bytesRemoved += totalChunk.toInt()
                if (type == "eXIf") {
                    parsedExif = parsedExif.merge(parseExifTiff(data, pos + 8, len))
                }
            } else {
                out.write(data, pos, totalChunk.toInt())
            }
            pos += totalChunk.toInt()
            if (type == "IEND") break
        }

        if (parsedExif.hasGps) removed += "GPS"

        return StripResult(
            cleanBytes = out.toByteArray(),
            summary = MetadataSummary(
                format = ImageFormat.PNG,
                hasGps = parsedExif.hasGps,
                gpsCoordinates = parsedExif.gpsCoordinates,
                cameraMake = parsedExif.make,
                cameraModel = parsedExif.model,
                dateTime = parsedExif.dateTime,
                software = parsedExif.software,
                removedSections = removed.toList(),
                bytesRemoved = bytesRemoved,
            ),
        )
    }

    private data class ExifDetails(
        val hasGps: Boolean = false,
        val gpsCoordinates: String? = null,
        val make: String? = null,
        val model: String? = null,
        val dateTime: String? = null,
        val software: String? = null,
    ) {
        fun merge(other: ExifDetails) = ExifDetails(
            hasGps = hasGps || other.hasGps,
            gpsCoordinates = gpsCoordinates ?: other.gpsCoordinates,
            make = make ?: other.make,
            model = model ?: other.model,
            dateTime = dateTime ?: other.dateTime,
            software = software ?: other.software,
        )
    }

    /** Lekki parser nagłówka TIFF/EXIF (IFD0, ExifIFD, GPS IFD) — wyciąga model, datę i współrzędne GPS do raportu. */
    private fun parseExifTiff(data: ByteArray, base: Int, len: Int): ExifDetails {
        if (len < 8 || base < 0 || base + len > data.size) return ExifDetails()
        val littleEndian = when {
            data[base] == 'I'.code.toByte() && data[base + 1] == 'I'.code.toByte() -> true
            data[base] == 'M'.code.toByte() && data[base + 1] == 'M'.code.toByte() -> false
            else -> return ExifDetails()
        }
        fun r16(off: Int): Int {
            val i = base + off
            if (off < 0 || off + 2 > len) return 0
            return if (littleEndian) {
                (data[i].toInt() and 0xFF) or ((data[i + 1].toInt() and 0xFF) shl 8)
            } else {
                ((data[i].toInt() and 0xFF) shl 8) or (data[i + 1].toInt() and 0xFF)
            }
        }
        fun r32(off: Int): Int {
            val i = base + off
            if (off < 0 || off + 4 > len) return 0
            return if (littleEndian) {
                (data[i].toInt() and 0xFF) or
                    ((data[i + 1].toInt() and 0xFF) shl 8) or
                    ((data[i + 2].toInt() and 0xFF) shl 16) or
                    ((data[i + 3].toInt() and 0xFF) shl 24)
            } else {
                ((data[i].toInt() and 0xFF) shl 24) or
                    ((data[i + 1].toInt() and 0xFF) shl 16) or
                    ((data[i + 2].toInt() and 0xFF) shl 8) or
                    (data[i + 3].toInt() and 0xFF)
            }
        }
        fun readAscii(count: Int, valueFieldOff: Int): String? {
            if (count <= 0 || count > 256) return null
            val start = if (count <= 4) valueFieldOff else r32(valueFieldOff)
            if (start < 0 || start + count > len) return null
            return String(data, base + start, count, StandardCharsets.UTF_8)
                .trimEnd('\u0000', ' ')
                .trim()
                .takeIf(String::isNotEmpty)
        }
        fun readRational3(off: Int): Double? {
            if (off < 0 || off + 24 > len) return null
            fun rat(o: Int): Double {
                val num = r32(o).toLong() and 0xFFFFFFFFL
                val den = r32(o + 4).toLong() and 0xFFFFFFFFL
                return if (den == 0L) 0.0 else num.toDouble() / den.toDouble()
            }
            val d = rat(off)
            val m = rat(off + 8)
            val s = rat(off + 16)
            return d + m / 60.0 + s / 3600.0
        }

        if (r16(2) != 42) return ExifDetails()
        val ifd0 = r32(4)
        if (ifd0 < 8 || ifd0 + 2 > len) return ExifDetails()

        var make: String? = null
        var model: String? = null
        var dateTime: String? = null
        var software: String? = null
        var gpsIfdOff = -1
        var exifIfdOff = -1

        val count0 = r16(ifd0).coerceAtMost(128)
        for (i in 0 until count0) {
            val e = ifd0 + 2 + i * 12
            if (e + 12 > len) break
            val tag = r16(e)
            val type = r16(e + 2)
            val cnt = r32(e + 4)
            when (tag) {
                0x010F -> if (type == 2) make = readAscii(cnt, e + 8)
                0x0110 -> if (type == 2) model = readAscii(cnt, e + 8)
                0x0131 -> if (type == 2) software = readAscii(cnt, e + 8)
                0x0132 -> if (type == 2) dateTime = readAscii(cnt, e + 8)
                0x8769 -> exifIfdOff = r32(e + 8)
                0x8825 -> gpsIfdOff = r32(e + 8)
            }
        }

        if (exifIfdOff in 8 until (len - 2)) {
            val cntE = r16(exifIfdOff).coerceAtMost(128)
            for (i in 0 until cntE) {
                val e = exifIfdOff + 2 + i * 12
                if (e + 12 > len) break
                val tag = r16(e)
                val type = r16(e + 2)
                val cnt = r32(e + 4)
                if (tag == 0x9003 && type == 2) {
                    readAscii(cnt, e + 8)?.let { dateTime = it }
                }
            }
        }

        var hasGps = false
        var gpsCoords: String? = null
        if (gpsIfdOff in 8 until (len - 2)) {
            val cntG = r16(gpsIfdOff).coerceAtMost(64)
            var latRef: String? = null
            var lonRef: String? = null
            var lat: Double? = null
            var lon: Double? = null
            for (i in 0 until cntG) {
                val e = gpsIfdOff + 2 + i * 12
                if (e + 12 > len) break
                val tag = r16(e)
                val type = r16(e + 2)
                val cnt = r32(e + 4)
                when (tag) {
                    1 -> if (type == 2) latRef = readAscii(cnt, e + 8)
                    2 -> if (type == 5 && cnt >= 3) lat = readRational3(r32(e + 8))
                    3 -> if (type == 2) lonRef = readAscii(cnt, e + 8)
                    4 -> if (type == 5 && cnt >= 3) lon = readRational3(r32(e + 8))
                }
            }
            if (lat != null && lon != null) {
                hasGps = true
                val signedLat = if (latRef.equals("S", true)) -lat else lat
                val signedLon = if (lonRef.equals("W", true)) -lon else lon
                gpsCoords = "%.5f, %.5f".format(java.util.Locale.US, signedLat, signedLon)
            } else if (cntG > 0) {
                hasGps = true
            }
        }

        return ExifDetails(hasGps, gpsCoords, make, model, dateTime, software)
    }

    private fun startsWithAscii(data: ByteArray, offset: Int, len: Int, prefix: String): Boolean {
        if (len < prefix.length || offset + prefix.length > data.size) return false
        for (i in prefix.indices) {
            if ((data[offset + i].toInt() and 0xFF) != prefix[i].code) return false
        }
        return true
    }

    private fun u32be(b: ByteArray, off: Int): Int =
        ((b[off].toInt() and 0xFF) shl 24) or
            ((b[off + 1].toInt() and 0xFF) shl 16) or
            ((b[off + 2].toInt() and 0xFF) shl 8) or
            (b[off + 3].toInt() and 0xFF)
}
