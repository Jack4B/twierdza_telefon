package io.github.jack4b.shield.engine.scan

/**
 * Które pliki z pilnowanego folderu sprawdzać automatycznie online (1.1.0). Darmowy VirusTotal to 500 zapytań dziennie,
 * więc zdjęcia, filmy i muzyka (zwykle nieszkodliwe, a liczne) są pomijane — sprawdzane są pakiety aplikacji,
 * archiwa, pliki wykonywalne i skrypty oraz dokumenty, w których bywa złośliwa zawartość (makra, PDF).
 * Nowe aplikacje (instalacje i aktualizacje) są sprawdzane zawsze.
 */
object OnlineCheckPolicy {
    private val ANDROID = setOf("apk", "apks", "xapk", "apkm", "aab", "dex")
    private val RISKY = ANDROID + setOf(
        // archiwa
        "zip", "rar", "7z", "tar", "gz", "tgz", "bz2", "xz", "cab", "iso", "img",
        // wykonywalne i skrypty
        "exe", "msi", "dll", "scr", "bat", "cmd", "com", "ps1", "vbs", "vbe", "js", "jse", "wsf", "hta", "jar", "lnk",
        "sh", "elf", "bin", "so", "dmg", "pkg", "deb", "rpm", "appimage",
        // dokumenty z makrami i PDF
        "pdf", "doc", "docm", "xls", "xlsm", "xlsb", "ppt", "pptm", "rtf", "one", "html", "htm", "svg",
    )

    private fun ext(name: String) = name.substringAfterLast('.', "").lowercase()

    /** Pakiet aplikacji na Androida (Koodous zna tylko takie). */
    fun isAndroidPackage(name: String): Boolean = ext(name) in ANDROID

    /** Czy plik z folderu warto sprawdzić online automatycznie. Plik bez rozszerzenia też (bywa nim ELF / skrypt). */
    fun worthChecking(name: String): Boolean {
        val e = ext(name)
        return e.isEmpty() || e in RISKY
    }
}
