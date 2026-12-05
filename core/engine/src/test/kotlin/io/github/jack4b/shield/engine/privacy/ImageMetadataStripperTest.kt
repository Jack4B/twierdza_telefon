package io.github.jack4b.shield.engine.privacy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

class ImageMetadataStripperTest {

    /** Buduje minimalny poprawny JPEG z segmentem APP1 (EXIF z modelem aparatu i GPS) oraz komentarzem COM. */
    private fun buildTestJpegWithExifAndCom(): ByteArray {
        // Minimalny TIFF (Little Endian):
        // 0..7: "II", 42, IFD0 offset = 8
        // 8..49: IFD0 (3 wpisy: Make=0x010F, Model=0x0110, GPS IFD=0x8825) + nextIFD=0 (2 + 36 + 4 = 42 bajty → offset 50)
        // 50..59: "TestCam\0" (8 B)
        // 60..69: "PhoneX\0" (7 B)
        // 70..121: GPS IFD (4 wpisy: LatRef, Lat, LonRef, Lon) + nextIFD=0 (2 + 48 + 4 = 54 B → offset 124)
        // 124..147: Lat 52° 13' 48" (3 rationals = 24 B)
        // 148..171: Lon 21° 0' 42" (3 rationals = 24 B)
        val tiff = ByteArray(180)
        fun w16(o: Int, v: Int) { tiff[o] = (v and 0xFF).toByte(); tiff[o + 1] = ((v ushr 8) and 0xFF).toByte() }
        fun w32(o: Int, v: Int) {
            tiff[o] = (v and 0xFF).toByte(); tiff[o + 1] = ((v ushr 8) and 0xFF).toByte()
            tiff[o + 2] = ((v ushr 16) and 0xFF).toByte(); tiff[o + 3] = ((v ushr 24) and 0xFF).toByte()
        }
        tiff[0] = 'I'.code.toByte(); tiff[1] = 'I'.code.toByte()
        w16(2, 42); w32(4, 8)
        w16(8, 3)
        // Make
        w16(10, 0x010F); w16(12, 2); w32(14, 8); w32(18, 50)
        // Model
        w16(22, 0x0110); w16(24, 2); w32(26, 7); w32(30, 60)
        // GPS IFD pointer
        w16(34, 0x8825); w16(36, 4); w32(38, 1); w32(42, 70)
        "TestCam\u0000".toByteArray().copyInto(tiff, 50)
        "PhoneX\u0000".toByteArray().copyInto(tiff, 60)
        // GPS IFD at 70
        w16(70, 4)
        w16(72, 1); w16(74, 2); w32(76, 2); tiff[80] = 'N'.code.toByte()
        w16(84, 2); w16(86, 5); w32(88, 3); w32(92, 124)
        w16(96, 3); w16(98, 2); w32(100, 2); tiff[104] = 'E'.code.toByte()
        w16(108, 4); w16(110, 5); w32(112, 3); w32(116, 148)
        // Lat 52 13 48
        w32(124, 52); w32(128, 1); w32(132, 13); w32(136, 1); w32(140, 48); w32(144, 1)
        // Lon 21 0 42
        w32(148, 21); w32(152, 1); w32(156, 0); w32(160, 1); w32(164, 42); w32(168, 1)

        val exifPayload = "Exif\u0000\u0000".toByteArray() + tiff
        val comPayload = "Secret Comment".toByteArray()

        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(0xFF.toByte(), 0xD8.toByte())) // SOI
        // APP1 EXIF
        out.write(byteArrayOf(0xFF.toByte(), 0xE1.toByte()))
        val l1 = exifPayload.size + 2
        out.write(l1 ushr 8); out.write(l1 and 0xFF)
        out.write(exifPayload)
        // COM
        out.write(byteArrayOf(0xFF.toByte(), 0xFE.toByte()))
        val l2 = comPayload.size + 2
        out.write(l2 ushr 8); out.write(l2 and 0xFF)
        out.write(comPayload)
        // SOS + fake scan + EOI
        out.write(byteArrayOf(0xFF.toByte(), 0xDA.toByte(), 0x00, 0x04, 0x11, 0x22, 0x33, 0xFF.toByte(), 0xD9.toByte()))
        return out.toByteArray()
    }

    @Test
    fun `usuwa EXIF, GPS i komentarze z JPEG bez naruszania danych obrazu`() {
        val dirty = buildTestJpegWithExifAndCom()
        val result = ImageMetadataStripper.strip(dirty)

        assertEquals(ImageFormat.JPEG, result.summary.format)
        assertTrue(result.summary.hasGps)
        assertNotNull(result.summary.gpsCoordinates)
        assertTrue(result.summary.gpsCoordinates!!.startsWith("52.23"))
        assertEquals("TestCam PhoneX", result.summary.cameraLabel)
        assertTrue("EXIF" in result.summary.removedSections)
        assertTrue("GPS" in result.summary.removedSections)
        assertTrue("COM" in result.summary.removedSections)
        assertTrue(result.summary.bytesRemoved > 180)

        // Ponowne czyszczenie czystego pliku nie znajduje już żadnych metadanych!
        val second = ImageMetadataStripper.strip(result.cleanBytes)
        assertFalse(second.summary.hasGps)
        assertFalse(second.summary.hasMetadata)
        assertEquals(0, second.summary.bytesRemoved)
    }

    @Test
    fun `usuwa chunki tEXt i tIME z PNG zachowujac IHDR i IEND`() {
        fun chunk(type: String, data: ByteArray): ByteArray {
            val out = ByteArrayOutputStream()
            val n = data.size
            out.write(byteArrayOf((n ushr 24).toByte(), (n ushr 16).toByte(), (n ushr 8).toByte(), n.toByte()))
            out.write(type.toByteArray(Charsets.US_ASCII))
            out.write(data)
            out.write(byteArrayOf(0, 0, 0, 0)) // dummy CRC
            return out.toByteArray()
        }
        val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A) +
            chunk("IHDR", ByteArray(13)) +
            chunk("tEXt", "Author\u0000Jan Kowalski".toByteArray()) +
            chunk("tIME", ByteArray(7)) +
            chunk("IDAT", byteArrayOf(1, 2, 3, 4)) +
            chunk("IEND", ByteArray(0))

        val result = ImageMetadataStripper.strip(png)
        assertEquals(ImageFormat.PNG, result.summary.format)
        assertTrue("tEXt" in result.summary.removedSections)
        assertTrue("tIME" in result.summary.removedSections)
        assertFalse(ImageMetadataStripper.strip(result.cleanBytes).summary.hasMetadata)
    }
}
