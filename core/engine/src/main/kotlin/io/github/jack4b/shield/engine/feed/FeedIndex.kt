package io.github.jack4b.shield.engine.feed

import io.github.jack4b.shield.engine.link.DomainReputation
import io.github.jack4b.shield.engine.link.ParsedUrl
import io.github.jack4b.shield.engine.link.ReputationHit
import io.github.jack4b.shield.engine.link.hostCandidates

/**
 * Wpis feedu. [path] = `null` → blokowany cały host (i jego subdomeny);
 * w innym wypadku tylko adresy zaczynające się od tej ścieżki (hostingi współdzielone).
 */
data class FeedEntry(val host: String, val path: String?)

object FeedEntries {

    /**
     * Hosty, na których różni ludzie publikują pod jednym adresem — tu blokujemy ścieżkę, nie host.
     * (Subdomeny użytkowników, np. `ktos.blogspot.com`, są osobnymi hostami i blokowane w całości.)
     */
    val SHARED_HOSTS = setOf(
        "docs.google.com", "sites.google.com", "drive.google.com", "forms.gle", "storage.googleapis.com",
        "firebasestorage.googleapis.com", "script.google.com", "github.com", "raw.githubusercontent.com",
        "gist.github.com", "gitlab.com", "bitbucket.org", "dropbox.com", "www.dropbox.com", "dl.dropboxusercontent.com",
        "onedrive.live.com", "1drv.ms", "forms.office.com", "ipfs.io", "cloudflare-ipfs.com", "linktr.ee",
        "t.me", "telegra.ph", "discord.com", "cdn.discordapp.com", "pastebin.com", "notion.so", "www.canva.com",
        "canva.com", "s3.amazonaws.com", "web.archive.org", "translate.google.com", "bit.ly", "tinyurl.com",
        "www.google.com", "google.com", "www.youtube.com", "youtube.com", "mega.nz", "mediafire.com", "www.mediafire.com",
    )

    /** Platformy hostingowe — nigdy nie blokujemy ich w całości (tylko konkretne subdomeny). */
    val PLATFORM_DOMAINS = setOf(
        "blogspot.com", "github.io", "pages.dev", "workers.dev", "weebly.com", "web.app", "firebaseapp.com",
        "netlify.app", "vercel.app", "wixsite.com", "herokuapp.com", "azurewebsites.net", "glitch.me",
        "ngrok-free.app", "ngrok.io", "000webhostapp.com", "godaddysites.com", "square.site", "webflow.io",
        "framer.app", "carrd.co", "start.page", "wordpress.com", "tumblr.com", "appspot.com", "onrender.com",
    )

    private val DOMAIN = Regex("^[a-z0-9]([a-z0-9-]*[a-z0-9])?(\\.[a-z0-9]([a-z0-9-]*[a-z0-9])?)+$")

    /** Domena (lub IP) z listy domen → blokada całego hosta. `null` dla śmieci i platform. */
    fun fromDomain(raw: String): FeedEntry? {
        val host = raw.trim().trimEnd('.').lowercase().removePrefix("*.").removePrefix("www.")
        if (host.isEmpty() || host in PLATFORM_DOMAINS || host in SHARED_HOSTS) return null
        if (!DOMAIN.matches(host)) return null
        return FeedEntry(host, null)
    }

    /** Zamienia URL z feedu na wpis indeksu. `null` dla śmieci i hostów zbyt ogólnych. */
    fun fromUrl(raw: String): FeedEntry? {
        val url = ParsedUrl.parse(raw.trim()) ?: return null
        if (url.rawHost.isEmpty()) return null
        val host = url.hostKey.removePrefix("www.").takeIf { '.' in it || it.startsWith("[") } ?: return null
        val fullHost = url.hostKey
        if (host in PLATFORM_DOMAINS) return null
        return if (fullHost in SHARED_HOSTS || host in SHARED_HOSTS) {
            val path = url.path.trimEnd('/').ifEmpty { return null } // goły host współdzielony — pomijamy
            FeedEntry(fullHost.removePrefix("www."), path.lowercase())
        } else {
            FeedEntry(host, null)
        }
    }
}

/** Reguła dopasowania wspólna dla indeksu w pamięci i wyszukiwania w bazie. */
object FeedMatcher {

    /** Hosty do sprawdzenia dla [host]: on sam i domeny nadrzędne (bez `www.`). */
    fun candidates(host: String): List<String> = hostCandidates(host.lowercase().removePrefix("www.")).toList()

    /**
     * Czy wpis ([entryHost], [entryPath]) pasuje do adresu ([host], [path]).
     * Wpis bez ścieżki → host i subdomeny. Wpis ze ścieżką → tylko dokładnie ten host i ścieżki od tego prefiksu
     * (na granicy segmentu).
     */
    fun matches(entryHost: String, entryPath: String?, host: String, path: String): Boolean {
        val h = host.lowercase().removePrefix("www.")
        if (entryPath == null) return h == entryHost || h.endsWith(".$entryHost")
        if (h != entryHost) return false
        val p = path.lowercase()
        return p == entryPath || p.startsWith(entryPath) && (entryPath.endsWith('/') || p[entryPath.length] in "/?#")
    }
}

/**
 * Indeks feedów w pamięci (HashMap host → wpisy). Kilkadziesiąt tysięcy wpisów = kilka MB,
 * wyszukiwanie O(liczba poziomów domeny) — offline i natychmiast.
 */
class FeedIndex private constructor(
    private val byHost: Map<String, List<Pair<String?, String>>>,
    val size: Int,
) : DomainReputation {

    override fun lookup(host: String, path: String): ReputationHit? {
        for (candidate in FeedMatcher.candidates(host)) {
            val entries = byHost[candidate] ?: continue
            for ((prefix, source) in entries) {
                if (FeedMatcher.matches(candidate, prefix, host, path)) return ReputationHit.Blocked(source)
            }
        }
        return null
    }

    class Builder {
        private val map = HashMap<String, MutableList<Pair<String?, String>>>()
        private var count = 0

        fun add(entry: FeedEntry, source: String): Builder = apply {
            val list = map.getOrPut(entry.host) { mutableListOf() }
            if (list.none { it.first == entry.path }) {
                list += entry.path to source
                count++
            }
        }

        fun build() = FeedIndex(map, count)
    }

    companion object {
        val EMPTY: FeedIndex = Builder().build()
    }
}
