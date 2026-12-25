package hr.potjera.compose

import hr.potjera.Json
import java.util.Random

/** Pitanje iz baze (kviz_podaci.json). */
data class Pitanje(
    val id: String,
    val q: String,
    val a: String,
    val opts: List<String>
)

/** Pitanje spremno za igru: točno 3 opcije (A/B/C), [a] = indeks točnog odgovora (0..2). */
data class Pit(
    val id: String,
    val q: String,
    val opts: Array<String>,
    val a: Int
) {
    override fun equals(other: Any?): Boolean = other is Pit && other.id == id && other.q == q && other.a == a && other.opts.contentEquals(opts)
    override fun hashCode(): Int = id.hashCode() * 31 + q.hashCode()
}

object Pitanja {
    /** Učitava pitanja iz JSON-a; preskače neispravna (bez 3 opcije ili bez točnog odgovora među njima). */
    fun ucitaj(json: String): List<Pitanje> {
        val out = ArrayList<Pitanje>()
        val l = Json.list(Json.parse(json)) ?: return out
        for (o in l) {
            val m = Json.obj(o) ?: continue
            val id = Json.str(m, "id", "")
            val q = Json.str(m, "q", "")
            val a = Json.str(m, "a", "")
            val op = Json.list(m["opts"])
            if (op == null || q.isEmpty() || a.isEmpty()) continue
            val os = ArrayList<String>()
            for (x in op) if (x is String && !os.contains(x)) os.add(x)
            if (os.size < 3 || !os.contains(a)) continue
            out.add(Pitanje(id, q, a, os))
        }
        return out
    }

    /**
     * Bazen pitanja: nasumičan redoslijed bez ponavljanja, za svako pitanje 2 netočna + točan odgovor,
     * promiješano u A/B/C.
     */
    class Bazen(private val pitanja: List<Pitanje>, private val rnd: Random) {
        private var poredak = IntArray(pitanja.size)
        private var idx = 0

        init { noviPoredak() }

        fun velicina(): Int = pitanja.size

        private fun noviPoredak() {
            for (i in poredak.indices) poredak[i] = i
            for (i in poredak.size - 1 downTo 1) {
                val j = rnd.nextInt(i + 1)
                val t = poredak[i]; poredak[i] = poredak[j]; poredak[j] = t
            }
            idx = poredak.size
        }

        fun sljedece(): Pit? {
            if (pitanja.isEmpty()) return null
            repeat(60) {
                if (idx <= 0) noviPoredak()
                val p = pitanja[poredak[--idx]]
                val krivi = p.opts.filter { it != p.a }.toMutableList()
                if (krivi.size >= 2) {
                    krivi.shuffle(rnd)
                    val o3 = arrayOf(krivi[0], krivi[1], p.a)
                    for (i in o3.size - 1 downTo 1) {
                        val j = rnd.nextInt(i + 1)
                        val t = o3[i]; o3[i] = o3[j]; o3[j] = t
                    }
                    val aIdx = o3.indexOfFirst { it == p.a }
                    return Pit(p.id, p.q, o3, aIdx)
                }
            }
            return null
        }
    }
}
