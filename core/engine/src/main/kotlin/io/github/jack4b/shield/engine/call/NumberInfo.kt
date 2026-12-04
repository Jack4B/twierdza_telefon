package io.github.jack4b.shield.engine.call

/** Co wiadomo o numerze bez internetu: rodzaj, region (strefa numeracyjna PL), kraj, pierwotna pula UKE. */
data class NumberInfo(
    val kind: Kind,
    /** Miasto strefy numeracyjnej dla polskich numerów stacjonarnych (np. „Warszawa”). */
    val region: String? = null,
    /** ISO 3166 kraju (małe litery) dla numerów zagranicznych, jeśli znany. */
    val countryIso: String? = null,
    /** Kod kraju bez „+” (np. „225”). */
    val countryCode: String? = null,
    /** Pierwotna pula operatora wg UKE (np. „3S / VoIP”, „Play”) — przydatne dla pul call-center. */
    val carrierHint: String? = null,
    /** Czy numer należy do znanej puli VoIP / call-center wg UKE. */
    val voipPool: Boolean = false,
) {
    enum class Kind {
        MOBILE,
        LANDLINE,
        VOIP,
        TOLL_FREE,
        SHARED_COST,
        /** Numery o podwyższonej opłacie (PL 70x) — oddzwonienie kosztuje. */
        PREMIUM,
        /** Numer skrócony / usługowy (np. 8080, 112). */
        SHORT,
        /** Numer krajowy w kraju, którego planu numeracji nie znamy szczegółowo. */
        DOMESTIC,
        FOREIGN,
        /** Sieci satelitarne i międzynarodowe (+870, +881–883) oraz +979 — typowe dla wangiri. */
        SATELLITE,
        UNKNOWN,
    }
}

/**
 * Identyfikacja numeru offline — plan numeracji PL (UKE: strefy numeracyjne, zakresy komórkowe,
 * 39 VoIP, 70x, 800/801/804, charakterystyczne pule VoIP/call-center) i kody krajów ITU-T E.164.
 */
object PhoneNumberInfo {

    fun describe(number: String, homeCountryCode: String = PhoneNumbers.DEFAULT_COUNTRY_CODE): NumberInfo {
        if (!number.startsWith("+")) return NumberInfo(NumberInfo.Kind.SHORT)
        val digits = number.drop(1)
        val cc = CallingCodes.match(digits) ?: return NumberInfo(NumberInfo.Kind.UNKNOWN)
        if (cc in CallingCodes.SATELLITE) return NumberInfo(NumberInfo.Kind.SATELLITE, countryCode = cc)
        if (cc != homeCountryCode) return NumberInfo(NumberInfo.Kind.FOREIGN, countryIso = CallingCodes.iso(cc), countryCode = cc)
        val national = digits.drop(cc.length)
        if (cc != "48") return NumberInfo(NumberInfo.Kind.DOMESTIC, countryCode = cc)
        return polish(national)
    }

    private fun polish(n: String): NumberInfo {
        if (n.length != 9) return NumberInfo(NumberInfo.Kind.UNKNOWN, countryCode = "48")
        val two = n.take(2)
        val three = n.take(3)
        val pool = PolishUkeCarriers.lookup(n)
        return when {
            three == "800" -> NumberInfo(NumberInfo.Kind.TOLL_FREE, countryCode = "48")
            three == "801" || three == "804" -> NumberInfo(NumberInfo.Kind.SHARED_COST, countryCode = "48")
            three in PREMIUM -> NumberInfo(NumberInfo.Kind.PREMIUM, countryCode = "48")
            two == "39" -> NumberInfo(NumberInfo.Kind.VOIP, countryCode = "48", carrierHint = pool?.operator, voipPool = true)
            two in MOBILE -> NumberInfo(NumberInfo.Kind.MOBILE, countryCode = "48", carrierHint = pool?.operator, voipPool = pool?.voipOrBulk == true)
            two in AREAS -> NumberInfo(NumberInfo.Kind.LANDLINE, region = AREAS[two], countryCode = "48", carrierHint = pool?.operator, voipPool = pool?.voipOrBulk == true)
            else -> NumberInfo(NumberInfo.Kind.UNKNOWN, countryCode = "48")
        }
    }

    private val PREMIUM = setOf("700", "701", "703", "704", "705", "706", "707", "708")
    private val MOBILE = setOf("45", "50", "51", "53", "57", "60", "66", "69", "72", "73", "78", "79", "88")

    /** 49 stref numeracyjnych (numer kierunkowy → miasto strefy). */
    private val AREAS = mapOf(
        "12" to "Kraków", "13" to "Krosno", "14" to "Tarnów", "15" to "Tarnobrzeg", "16" to "Przemyśl",
        "17" to "Rzeszów", "18" to "Nowy Sącz", "22" to "Warszawa", "23" to "Ciechanów", "24" to "Płock",
        "25" to "Siedlce", "29" to "Ostrołęka", "32" to "Katowice", "33" to "Bielsko-Biała", "34" to "Częstochowa",
        "41" to "Kielce", "42" to "Łódź", "43" to "Sieradz", "44" to "Piotrków Trybunalski", "46" to "Skierniewice",
        "48" to "Radom", "52" to "Bydgoszcz", "54" to "Włocławek", "55" to "Elbląg", "56" to "Toruń",
        "58" to "Gdańsk", "59" to "Słupsk", "61" to "Poznań", "62" to "Kalisz", "63" to "Konin",
        "65" to "Leszno", "67" to "Piła", "68" to "Zielona Góra", "71" to "Wrocław", "74" to "Wałbrzych",
        "75" to "Jelenia Góra", "76" to "Legnica", "77" to "Opole", "81" to "Lublin", "82" to "Chełm",
        "83" to "Biała Podlaska", "84" to "Zamość", "85" to "Białystok", "86" to "Łomża", "87" to "Suwałki",
        "89" to "Olsztyn", "91" to "Szczecin", "94" to "Koszalin", "95" to "Gorzów Wielkopolski",
    )
}

/** Kody krajów ITU-T E.164 → ISO 3166 (pierwszy kraj dla kodów współdzielonych, np. +1 → US). */
object CallingCodes {
    val SATELLITE = setOf("870", "881", "882", "883", "979")

    private val CODES: Map<String, String> = buildMap {
        val raw = """
            1 us|7 ru|20 eg|27 za|30 gr|31 nl|32 be|33 fr|34 es|36 hu|39 it|40 ro|41 ch|43 at|44 gb|45 dk|46 se|47 no|48 pl|49 de
            51 pe|52 mx|53 cu|54 ar|55 br|56 cl|57 co|58 ve|60 my|61 au|62 id|63 ph|64 nz|65 sg|66 th|81 jp|82 kr|84 vn|86 cn
            90 tr|91 in|92 pk|93 af|94 lk|95 mm|98 ir
            211 ss|212 ma|213 dz|216 tn|218 ly|220 gm|221 sn|222 mr|223 ml|224 gn|225 ci|226 bf|227 ne|228 tg|229 bj|230 mu
            231 lr|232 sl|233 gh|234 ng|235 td|236 cf|237 cm|238 cv|239 st|240 gq|241 ga|242 cg|243 cd|244 ao|245 gw|246 io
            248 sc|249 sd|250 rw|251 et|252 so|253 dj|254 ke|255 tz|256 ug|257 bi|258 mz|260 zm|261 mg|262 re|263 zw|264 na
            265 mw|266 ls|267 bw|268 sz|269 km|290 sh|291 er|297 aw|298 fo|299 gl
            350 gi|351 pt|352 lu|353 ie|354 is|355 al|356 mt|357 cy|358 fi|359 bg|370 lt|371 lv|372 ee|373 md|374 am|375 by
            376 ad|377 mc|378 sm|380 ua|381 rs|382 me|383 xk|385 hr|386 si|387 ba|389 mk|420 cz|421 sk|423 li
            500 fk|501 bz|502 gt|503 sv|504 hn|505 ni|506 cr|507 pa|508 pm|509 ht|590 gp|591 bo|592 gy|593 ec|594 gf|595 py
            596 mq|597 sr|598 uy|599 cw
            670 tl|672 nf|673 bn|674 nr|675 pg|676 to|677 sb|678 vu|679 fj|680 pw|681 wf|682 ck|683 nu|685 ws|686 ki|687 nc
            688 tv|689 pf|690 tk|691 fm|692 mh
            850 kp|852 hk|853 mo|855 kh|856 la|880 bd|886 tw
            960 mv|961 lb|962 jo|963 sy|964 iq|965 kw|966 sa|967 ye|968 om|970 ps|971 ae|972 il|973 bh|974 qa|975 bt|976 mn
            977 np|992 tj|993 tm|994 az|995 ge|996 kg|998 uz
        """.trimIndent()
        raw.lines().flatMap { it.split('|') }.map { it.trim() }.filter { it.isNotEmpty() }.forEach {
            val (code, iso) = it.split(' ')
            put(code, iso)
        }
    }

    /** Najdłuższy pasujący kod kraju dla cyfr numeru (bez „+”). */
    fun match(digits: String): String? =
        (3 downTo 1).asSequence().map { digits.take(it) }.firstOrNull { it.length <= digits.length && (it in CODES || it in SATELLITE) }

    fun iso(code: String): String? = CODES[code]
}
