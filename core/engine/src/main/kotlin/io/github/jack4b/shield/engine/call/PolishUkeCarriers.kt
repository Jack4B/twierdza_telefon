package io.github.jack4b.shield.engine.call

/**
 * Charakterystyczne polskie przydziały numeracji wg Tablic Zagospodarowania Numeracji UKE (numeracja.uke.gov.pl).
 * Uwaga: z powodu przenoszenia numerów (MNP) oznacza pierwotną pulę UKE — w przypadku operatorów hurtowych
 * VoIP i call-center (3S, FCN, Datera, Tide Software, HaloNet) numery bardzo rzadko są przenoszone do osób prywatnych.
 */
object PolishUkeCarriers {

    data class PoolInfo(
        val operator: String,
        /** Czy to pula kojarzona głównie z telefonią VoIP / call-center / hurtowym ruchem masowym. */
        val voipOrBulk: Boolean = false,
    )

    /**
     * Rozpoznaje pierwotną pulę UKE dla 9-cyfrowego polskiego numeru krajowego.
     * Zwraca `null`, gdy zakres jest ogólny lub nieznany.
     */
    fun lookup(national9: String): PoolInfo? {
        if (national9.length != 9 || !national9.all(Char::isDigit)) return null
        // Najpierw najdłuższe (4-5 cyfrowe) charakterystyczne pule hurtowe / VoIP / MVNO
        for (len in 5 downTo 3) {
            EXACT_POOLS[national9.take(len)]?.let { return it }
        }
        if (national9.startsWith("39")) return PoolInfo("VoIP (UKE 39)", voipOrBulk = true)
        return null
    }

    /**
     * Parser otwartych plików CSV z Tablic Zagospodarowania Numeracji UKE (TZN PLMN / PSTN / VoIP).
     * Akceptuje linie `operator;prefiks_od;prefiks_do` albo `prefiks;operator`.
     */
    fun parseUkeCsv(csv: String): Map<String, String> = buildMap {
        csv.lineSequence().forEach { raw ->
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) return@forEach
            val sep = if (';' in line) ';' else ','
            val cols = line.split(sep).map { it.trim().trim('"') }
            if (cols.size < 2) return@forEach
            val p0 = cols[0].filter(Char::isDigit)
            val p1 = cols[1].filter(Char::isDigit)
            when {
                p0.length in 3..7 && cols[1].any(Char::isLetter) -> put(p0, cols[1].take(40))
                p1.length in 3..7 && cols[0].any(Char::isLetter) -> put(p1, cols[0].take(40))
            }
        }
    }

    // Wybrane charakterystyczne bloki UKE (pierwotne przydziały: operatorzy VoIP/hurtowi i najpopularniejsze prefiksy PL)
    private val EXACT_POOLS: Map<String, PoolInfo> = mapOf(
        // Bloki intensywnie używane przez call-center / VoIP / centralki wirtualne (UKE TZN)
        "73220" to PoolInfo("3S / VoIP", voipOrBulk = true),
        "73221" to PoolInfo("3S / VoIP", voipOrBulk = true),
        "7322" to PoolInfo("3S / Play Biznes", voipOrBulk = true),
        "7320" to PoolInfo("3S / Play Biznes", voipOrBulk = true),
        "7321" to PoolInfo("3S / Play Biznes", voipOrBulk = true),
        "4590" to PoolInfo("Tide / hurtowy VoIP", voipOrBulk = true),
        "4591" to PoolInfo("Tide / hurtowy VoIP", voipOrBulk = true),
        "4592" to PoolInfo("FCN / hurtowy VoIP", voipOrBulk = true),
        "4595" to PoolInfo("Datera / VoIP", voipOrBulk = true),
        "5390" to PoolInfo("Play / wirtualny VoIP", voipOrBulk = true),
        "5391" to PoolInfo("Play / wirtualny VoIP", voipOrBulk = true),
        "7290" to PoolInfo("Lycamobile / MVNO", voipOrBulk = false),
        "532" to PoolInfo("Play / MVNO"),
        "533" to PoolInfo("Play / Premium Mobile"),
        "534" to PoolInfo("Play"),
        "535" to PoolInfo("Play"),
        "570" to PoolInfo("Play / Orange"),
        "571" to PoolInfo("Play"),
        "572" to PoolInfo("Orange"),
        "573" to PoolInfo("Play"),
        "574" to PoolInfo("T-Mobile"),
        "575" to PoolInfo("Plus / MVNO"),
        "576" to PoolInfo("Play"),
        "577" to PoolInfo("Orange"),
        "730" to PoolInfo("Play"),
        "731" to PoolInfo("Play"),
        "733" to PoolInfo("Play"),
        "734" to PoolInfo("Play"),
        "735" to PoolInfo("Play"),
        "736" to PoolInfo("Plus / Aero2"),
        "737" to PoolInfo("Play"),
        "739" to PoolInfo("Play"),
        "450" to PoolInfo("Play / MVNO"),
        "451" to PoolInfo("Orange / MVNO"),
        "452" to PoolInfo("T-Mobile / MVNO"),
        "453" to PoolInfo("Plus / MVNO"),
        "500" to PoolInfo("Orange"),
        "501" to PoolInfo("Orange"),
        "502" to PoolInfo("Orange"),
        "503" to PoolInfo("Orange"),
        "504" to PoolInfo("Orange"),
        "505" to PoolInfo("Orange"),
        "506" to PoolInfo("Orange"),
        "507" to PoolInfo("Orange"),
        "508" to PoolInfo("Orange"),
        "509" to PoolInfo("Orange"),
        "510" to PoolInfo("Orange"),
        "511" to PoolInfo("Orange"),
        "512" to PoolInfo("Orange"),
        "513" to PoolInfo("Orange"),
        "514" to PoolInfo("Orange"),
        "515" to PoolInfo("Orange"),
        "516" to PoolInfo("Orange"),
        "517" to PoolInfo("Orange"),
        "518" to PoolInfo("Orange"),
        "519" to PoolInfo("Orange"),
        "600" to PoolInfo("T-Mobile"),
        "601" to PoolInfo("Plus"),
        "602" to PoolInfo("T-Mobile"),
        "603" to PoolInfo("Plus"),
        "604" to PoolInfo("T-Mobile"),
        "605" to PoolInfo("Plus"),
        "606" to PoolInfo("T-Mobile"),
        "607" to PoolInfo("Plus"),
        "608" to PoolInfo("T-Mobile"),
        "609" to PoolInfo("Plus"),
        "660" to PoolInfo("T-Mobile"),
        "661" to PoolInfo("Plus"),
        "662" to PoolInfo("T-Mobile"),
        "663" to PoolInfo("Plus"),
        "664" to PoolInfo("T-Mobile"),
        "665" to PoolInfo("Plus"),
        "666" to PoolInfo("T-Mobile"),
        "667" to PoolInfo("Plus"),
        "668" to PoolInfo("T-Mobile"),
        "669" to PoolInfo("Plus"),
        "690" to PoolInfo("Plus / Aero2"),
        "691" to PoolInfo("Plus"),
        "692" to PoolInfo("T-Mobile"),
        "693" to PoolInfo("Plus"),
        "694" to PoolInfo("T-Mobile"),
        "695" to PoolInfo("Plus"),
        "696" to PoolInfo("T-Mobile"),
        "697" to PoolInfo("Plus"),
        "698" to PoolInfo("T-Mobile"),
        "699" to PoolInfo("Plus"),
        "720" to PoolInfo("Plus"),
        "721" to PoolInfo("Plus"),
        "722" to PoolInfo("Plus"),
        "723" to PoolInfo("Plus"),
        "724" to PoolInfo("Play"),
        "725" to PoolInfo("Plus"),
        "726" to PoolInfo("Plus"),
        "727" to PoolInfo("Plus"),
        "728" to PoolInfo("Orange"),
        "780" to PoolInfo("Orange"),
        "781" to PoolInfo("Plus"),
        "782" to PoolInfo("Plus"),
        "783" to PoolInfo("Plus"),
        "784" to PoolInfo("T-Mobile"),
        "785" to PoolInfo("Plus"),
        "786" to PoolInfo("T-Mobile"),
        "787" to PoolInfo("Orange"),
        "788" to PoolInfo("T-Mobile"),
        "789" to PoolInfo("Orange"),
        "790" to PoolInfo("Play"),
        "791" to PoolInfo("Play"),
        "792" to PoolInfo("Play"),
        "793" to PoolInfo("Play"),
        "794" to PoolInfo("Play"),
        "795" to PoolInfo("Play"),
        "796" to PoolInfo("Play"),
        "797" to PoolInfo("Orange"),
        "798" to PoolInfo("Orange"),
        "799" to PoolInfo("Play"),
        "880" to PoolInfo("T-Mobile"),
        "881" to PoolInfo("T-Mobile"),
        "882" to PoolInfo("T-Mobile"),
        "883" to PoolInfo("T-Mobile"),
        "884" to PoolInfo("T-Mobile"),
        "885" to PoolInfo("Plus"),
        "886" to PoolInfo("T-Mobile"),
        "887" to PoolInfo("T-Mobile"),
        "888" to PoolInfo("T-Mobile"),
        "889" to PoolInfo("T-Mobile"),
    )
}
