package hr.potjera.compose

import org.junit.Assert.assertEquals
import org.junit.Test

/** Testovi predobrade teksta za TTS (akronimi, rimski brojevi, simboli, stanke). */
class TtsPretprocesorTest {

    @Test
    fun akronimiIJedinice() {
        assertEquals("U Sjedinjenim Američkim Državama živi", TtsPretprocesor.ocisti("U SAD-u živi..."))
        assertEquals("Sjedinjene Američke Države su savezna država.", TtsPretprocesor.ocisti("SAD su savezna država."))
        assertEquals("Europska unija i Nato i Unesko.", TtsPretprocesor.ocisti("EU i NATO i UNESCO."))
        assertEquals("Europske unije.", TtsPretprocesor.ocisti("EU-a."))
        assertEquals("Brzo je 120 kilometara na sat.", TtsPretprocesor.ocisti("Brzo je 120 km/h."))
        assertEquals("To je 50 posto i 20 eura.", TtsPretprocesor.ocisti("To je 50% i 20 €."))
        assertEquals("Voda se smrzava na 0 stupnjeva Celzijusa.", TtsPretprocesor.ocisti("Voda se smrzava na 0°C."))
    }

    @Test
    fun skracenice() {
        assertEquals("Na primjer Zagreb.", TtsPretprocesor.ocisti("Npr. Zagreb."))
        assertEquals("To jest glavni grad.", TtsPretprocesor.ocisti("Tj. glavni grad."))
        assertEquals("to jest glavni grad.", TtsPretprocesor.ocisti("tj. glavni grad."))
        assertEquals("i tako dalje", TtsPretprocesor.ocisti("itd."))
        assertEquals("20. stoljeća", TtsPretprocesor.ocisti("20. st."))
        assertEquals("profesor i doktor", TtsPretprocesor.ocisti("prof. i dr."))
    }

    @Test
    fun desetljeća() {
        assertEquals("Moda devedesetih.", TtsPretprocesor.ocisti("Moda 1990-ih."))
        assertEquals("Početak dvijetisućitih.", TtsPretprocesor.ocisti("Početak 2000-ih."))
        assertEquals("osamdesetih.", TtsPretprocesor.ocisti("1980-ih."))
    }

    @Test
    fun rimskiBrojevi() {
        assertEquals("Ivan četvrti", TtsPretprocesor.ocisti("Ivan IV."))
        assertEquals("U devetnaestom stoljeću.", TtsPretprocesor.ocisti("U XIX. stoljeću."))
        assertEquals("Devetnaesto stoljeće.", TtsPretprocesor.ocisti("XIX. stoljeće."))
        assertEquals("Iz devetnaestog stoljeća.", TtsPretprocesor.ocisti("Iz XIX. stoljeća."))
        assertEquals("Drugi svjetski rat.", TtsPretprocesor.ocisti("II. svjetski rat."))
        assertEquals("Treći dio.", TtsPretprocesor.ocisti("III. dio."))
        assertEquals("Dvadesete godine.", TtsPretprocesor.ocisti("XX. godine."))
        assertEquals("Prvo poglavlje.", TtsPretprocesor.ocisti("I. poglavlje."))
        assertEquals("Petnaesto stoljeće.", TtsPretprocesor.ocisti("XV. stoljeće."))
    }

    @Test
    fun zagradeCrticeTrotočje() {
        assertEquals("Zagreb, glavni grad, je najveći grad.", TtsPretprocesor.ocisti("Zagreb (glavni grad) je najveći grad."))
        assertEquals("Crveno, plavo i zeleno.", TtsPretprocesor.ocisti("Crveno — plavo i zeleno."))
        assertEquals("Čekaj, sad.", TtsPretprocesor.ocisti("Čekaj... sad."))
        assertEquals("A ili B.", TtsPretprocesor.ocisti("A i/o B."))
        assertEquals("Rijeka Zagreb.", TtsPretprocesor.ocisti("Rijeka / Zagreb."))
        assertEquals("Rekao je da je gotovo.", TtsPretprocesor.ocisti("Rekao je „da” je gotovo."))
    }

    @Test
    fun opcija() {
        assertEquals("Odgovor A. Sjedinjene Američke Države", TtsPretprocesor.opcija("A", "SAD"))
        assertEquals("Odgovor B. Zagreb.", TtsPretprocesor.opcija("B", "Zagreb."))
        assertEquals("Odgovor C. U devetnaestom stoljeću.", TtsPretprocesor.opcija("C", "U XIX. stoljeću."))
    }

    @Test
    fun praznoINeobicniRazmaci() {
        assertEquals("", TtsPretprocesor.ocisti("   "))
        assertEquals("", TtsPretprocesor.pitanje(""))
        assertEquals("Koji je glavni grad Hrvatske?", TtsPretprocesor.ocisti("  Koji   je  glavni grad Hrvatske?  "))
    }

    @Test
    fun neDiraRijecSlicnuAkronimu() {
        // "sad" (vrijeme) i "Europa" ne smiju se mijenjati
        assertEquals("Sad je Europa na redu.", TtsPretprocesor.ocisti("Sad je Europa na redu."))
    }
}
