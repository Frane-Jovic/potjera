package hr.potjera.compose

import java.util.Locale

/**
 * Predobrada teksta prije TTS-a (hrvatski) — da glas prirodnije čita pitanja i odgovore:
 *  - akronimi i skraćenice: SAD → Sjedinjene Američke Države, EU → Europska unija, npr. → na primjer, km/h → kilometara na sat …
 *  - rimski brojevi: IV. → četvrti, XIX. stoljeće → devetnaesto stoljeće, u XIX. stoljeću → u devetnaestom stoljeću
 *  - desetljeća: 1990-ih → devedesetih
 *  - simboli: % → posto, € → eura, °C → stupnjeva Celzijusa
 *  - zagrade, crtice, trotočje → prirodna stanka (zarez); kose crte → razmak
 *  - čišćenje razmaka i interpunkcije
 *
 * Sve su funkcije čiste (bez Android ovisnosti) pa se lako testiraju JVM unit testovima.
 */
object TtsPretprocesor {

    private const val SLOVA = "A-Za-zŠĐČĆŽšđčćž"

    /** Redni brojevi za rimske brojeve — muški nominativ (osnova za ostale oblike). */
    private val RIMSKI: Map<String, String> = mapOf(
        "I" to "prvi", "II" to "drugi", "III" to "treći", "IV" to "četvrti", "V" to "peti",
        "VI" to "šesti", "VII" to "sedmi", "VIII" to "osmi", "IX" to "deveti", "X" to "deseti",
        "XI" to "jedanaesti", "XII" to "dvanaesti", "XIII" to "trinaesti", "XIV" to "četrnaesti",
        "XV" to "petnaesti", "XVI" to "šesnaesti", "XVII" to "sedamnaesti", "XVIII" to "osamnaesti",
        "XIX" to "devetnaesti", "XX" to "dvadeseti"
    )
    private val RIMSKI_REDOM: List<String> = RIMSKI.keys.sortedByDescending { it.length }

    /** Desetljeća: 1990-ih → devedesetih. */
    private val DESETLJECA: Map<Int, String> = mapOf(
        1920 to "dvadesetih", 1930 to "tridesetih", 1940 to "četrdesetih", 1950 to "pedesetih",
        1960 to "šezdesetih", 1970 to "sedamdesetih", 1980 to "osamdesetih", 1990 to "devedesetih",
        2000 to "dvijetisućitih", 2010 to "desetih", 2020 to "dvadesetih"
    )

    /** Akronimi (cijela riječ, osjetljivo na velika slova) — duži oblici prvo. */
    private val AKRONIMI: List<Pair<String, String>> = listOf(
        "UNESCO-a" to "Uneska",
        "UNESCO" to "Unesko",
        "SAD-a" to "Sjedinjenih Američkih Država",
        "SAD-u" to "Sjedinjenim Američkim Državama",
        "SAD-om" to "Sjedinjenim Američkim Državama",
        "SAD" to "Sjedinjene Američke Države",
        "EU-a" to "Europske unije",
        "EU-u" to "Europskoj uniji",
        "EU" to "Europska unija",
        "UN-a" to "Ujedinjenih naroda",
        "UN" to "Ujedinjeni narodi",
        "NATO-a" to "Nata",
        "NATO" to "Nato",
        "BiH" to "Bosna i Hercegovina",
        "RH" to "Republika Hrvatska",
        "SFRJ" to "es ef er je",
        "SSSR" to "es es es er",
        "km/h" to "kilometara na sat",
        "m/s" to "metara u sekundi"
    )

    /** Skraćenice (cijela riječ, neosjetljivo na velika/mala slova) — duže prvo. */
    private val SKRACENICE: List<Pair<String, String>> = listOf(
        "npr." to "na primjer",
        "tj." to "to jest",
        "itd." to "i tako dalje",
        "prof." to "profesor",
        "dr." to "doktor",
        "god." to "godine",
        "st." to "stoljeća",
        "sv." to "sveti",
        "ul." to "ulica",
        "br." to "broj"
    )

    /** Očisti tekst za TTS (akronimi, rimski brojevi, simboli, zagrade, stanke, razmaci). */
    fun ocisti(tekst: String): String {
        if (tekst.isBlank()) return ""
        var s = tekst.trim()

        // 1) Desetljeća: 1990-ih -> devedesetih
        s = Regex("""\b(19\d0|20[0-2]0)-ih\b""").replace(s) { m ->
            DESETLJECA[m.groupValues[1].toInt()] ?: m.value
        }

        // 2) Simboli i jedinice
        s = s.replace("km/h", "kilometara na sat", ignoreCase = true)
            .replace("m/s", "metara u sekundi", ignoreCase = true)
            .replace("°C", " stupnjeva Celzijusa")
            .replace("°", " stupnjeva")
            .replace("%", " posto")
            .replace("€", " eura")

        // 3) Akronimi (cijela riječ, osjetljivo na velika slova)
        for ((k, v) in AKRONIMI) {
            if (s.contains(k)) {
                s = Regex("(?<![$SLOVA])" + Regex.escape(k) + "(?![$SLOVA])").replace(s) { v }
            }
        }

        // 4) Skraćenice (cijela riječ, neosjetljivo na velika/mala slova; čuva veliko slovo na početku)
        for ((k, v) in SKRACENICE) {
            val re = Regex("(?<![$SLOVA])" + Regex.escape(k) + "(?![$SLOVA])", RegexOption.IGNORE_CASE)
            s = re.replace(s) { m ->
                if (m.value.firstOrNull()?.isUpperCase() == true) v.replaceFirstChar { it.uppercase() } else v
            }
        }

        // 5) Rimski brojevi: IV. -> četvrti (rod/padež prema sljedećoj riječi)
        val rimskaRe = Regex("(?<![$SLOVA])(" + RIMSKI_REDOM.joinToString("|") + ")\\.(?=\\s|$|[.,;:!?])")
        s = rimskaRe.replace(s) { m ->
            val osnova = RIMSKI[m.groupValues[1]] ?: return@replace m.value
            val ostatak = s.substring(m.range.last + 1).trimStart(' ', ',', ';', ':', '-')
            val w = ostatak.takeWhile { it.isLetter() }.lowercase(Locale.ROOT)
            var rod = 0 // 0 = muški, 1 = ženski, 2 = srednji
            var padez = 0 // 0 = nominativ, 1 = genitiv, 2 = lokativ, 3 = akuzativ, 4 = instrumental
            if (w.startsWith("stoljeć") || w.startsWith("tisućljeć") || w.startsWith("poglavlj") || w.startsWith("razdoblj")) {
                rod = 2
                padez = when {
                    w.endsWith("em") -> 4
                    w.endsWith("u") -> 2
                    w.endsWith("a") -> 1
                    else -> 0
                }
            } else if (w.startsWith("godin") || w.startsWith("dinastij") || w.startsWith("olimpijad")) {
                rod = 1
                padez = if (w.endsWith("u")) 3 else 1
            }
            var oblik = rimskiOblik(osnova, rod, padez)
            val zadnji = s.substring(0, m.range.first).trimEnd().lastOrNull()
            val naPocetku = zadnji == null || zadnji in charArrayOf('.', '!', '?', ';', ':', '(', '„', '“', '"')
            if (naPocetku) oblik = oblik.replaceFirstChar { it.uppercase() }
            oblik
        }

        // 6) Zagrade -> stanka (zarez)
        s = s.replace("(", ", ").replace(")", ", ")

        // 7) Crte, trotočje, kose crte -> stanke / razmaci
        s = s.replace("...", ", ").replace("…", ", ")
            .replace("—", ", ").replace("–", ", ")
            .replace(" - ", ", ")
            .replace("i/o", "ili")
            .replace("/", " ")

        // 8) Navodnici (TTS ih često čita kao smeće)
        s = s.replace(Regex("[„“”\"]"), "")

        // 9) Čišćenje razmaka i interpunkcije
        s = s.replace(Regex("\\s+"), " ")
        s = s.replace(Regex("\\s+([,.;:!?])"), "$1")
        s = s.replace(Regex(",\\s*,"), ",")
        s = s.replace(Regex(",\\s*([.;:!?])"), "$1")
        s = s.replace(Regex("([.!?;:])\\s*,"), "$1")
        s = s.replace(Regex("^[,;:\\-\\s]+"), "")
        s = s.replace(Regex("\\s*,\\s*$"), "")
        return s.trim()
    }

    /** Tekst pitanja spreman za čitanje. */
    fun pitanje(q: String): String = ocisti(q)

    /** Uvodna fraza za opciju: "Odgovor A. Zagreb" (čitati s kratkom pauzom između opcija). */
    fun opcija(slovo: String, tekst: String): String = "Odgovor $slovo. " + ocisti(tekst)

    /** Oblik rimskog rednog broja: rod (0 m, 1 f, 2 n) i padež (0 nom, 1 gen, 2 lok, 3 ak, 4 inst). */
    private fun rimskiOblik(osnova: String, rod: Int, padez: Int): String {
        val jeTreci = osnova.endsWith("ći")
        val korijen = if (jeTreci) osnova.dropLast(2) + "ć" else osnova.dropLast(1)
        return when (rod) {
            1 -> when (padez) {
                1, 2 -> korijen + "e"
                3 -> korijen + "u"
                4 -> korijen + "om"
                else -> korijen + "a"
            }
            2 -> when (padez) {
                1 -> korijen + "og"
                2 -> korijen + "om"
                4 -> korijen + "im"
                else -> korijen + "o"
            }
            else -> when (padez) {
                1 -> korijen + "og"
                2 -> korijen + "om"
                4 -> korijen + "im"
                else -> osnova
            }
        }
    }
}
