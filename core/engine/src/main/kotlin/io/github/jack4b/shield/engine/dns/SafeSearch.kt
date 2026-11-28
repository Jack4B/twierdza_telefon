package io.github.jack4b.shield.engine.dns

/**
 * Wymuszanie bezpiecznego wyszukiwania przez DNS (oficjalne mechanizmy dostawców):
 * Google → forcesafesearch.google.com, Bing → strict.bing.com, YouTube → restrict.youtube.com (tryb ograniczony).
 * Adresy z dokumentacji Google/Microsoft; stałe (anycast).
 */
object SafeSearch {
    data class Target(val name: String, val v4: ByteArray, val v6: ByteArray?)

    private fun ip(vararg b: Int) = ByteArray(b.size) { b[it].toByte() }

    private val GOOGLE = Target(
        "forcesafesearch.google.com", ip(216, 239, 38, 120),
        ip(0x20, 0x01, 0x48, 0x60, 0x48, 0x02, 0x00, 0x32, 0, 0, 0, 0, 0, 0, 0x00, 0x78),
    )
    private val YOUTUBE = Target(
        "restrict.youtube.com", ip(216, 239, 38, 120),
        ip(0x20, 0x01, 0x48, 0x60, 0x48, 0x02, 0x00, 0x32, 0, 0, 0, 0, 0, 0, 0x00, 0x78),
    )
    private val BING = Target("strict.bing.com", ip(204, 79, 197, 220), null)

    private val GOOGLE_HOST = Regex("^(www\\.)?google\\.(com|[a-z]{2,3}|co\\.[a-z]{2}|com\\.[a-z]{2})$")
    private val YOUTUBE_HOSTS = setOf(
        "www.youtube.com", "youtube.com", "m.youtube.com", "youtubei.googleapis.com",
        "youtube.googleapis.com", "www.youtube-nocookie.com",
    )

    /** Dokąd przekierować zapytanie, albo `null`, gdy nazwa nie dotyczy wyszukiwarek. */
    fun target(host: String): Target? {
        val h = host.trimEnd('.').lowercase()
        return when {
            h in YOUTUBE_HOSTS -> YOUTUBE
            GOOGLE_HOST.matches(h) -> GOOGLE
            h == "www.bing.com" || h == "bing.com" -> BING
            else -> null
        }
    }
}
