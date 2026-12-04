package io.github.jack4b.shield.engine.call

/**
 * Gotowe zestawy prefiksów. To heurystyki — domyślnie tylko WYCISZAJĄ (połączenie widać, można odebrać),
 * a kontakty, zaufane numery i powtórne połączenie zawsze mają pierwszeństwo.
 */
enum class PrefixPack(val prefixes: List<String>) {
    /**
     * Wangiri („jeden sygnał i rozłączenie”, żebyś oddzwonił na drogi numer): sieci satelitarne
     * i międzynarodowe (+870, +881–883, +979 — taryfy premium) oraz kierunki najczęściej
     * spotykane w tych kampaniach.
     */
    WANGIRI(
        listOf(
            "+870", "+881", "+882", "+883", "+979",
            "+222", "+224", "+225", "+232", "+235", "+237", "+242", "+243", "+252", "+269",
            "+675", "+677", "+678", "+682", "+688",
        ),
    ),

    /** Polskie numery VoIP (zakres 39) — w praktyce głównie call center i telemarketing. */
    PL_VOIP(listOf("+4839")),

    /** Polskie numery o podwyższonej opłacie (70x) — kosztowne połączenia i naciągacze. */
    PL_PREMIUM(listOf("+4870")),
    ;

    /** Najdłuższy pasujący prefiks; kierunek kraju użytkownika nigdy nie jest traktowany jako „podejrzany”. */
    fun match(number: String, homeCountryCode: String): String? =
        prefixes.filter { number.startsWith(it) && (this == PL_VOIP || this == PL_PREMIUM || !it.startsWith("+$homeCountryCode")) }
            .maxByOrNull { it.length }

    companion object {
        fun forPrefix(prefix: String): PrefixPack? = entries.firstOrNull { prefix in it.prefixes }
    }
}
