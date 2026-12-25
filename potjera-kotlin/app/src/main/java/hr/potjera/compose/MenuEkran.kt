package hr.potjera.compose

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/**
 * Glavni izbornik — 4 načina igre:
 *  1) 🎯 Igraj sam protiv Lovca (solo, AI Lovac)
 *  2) 📺 Igraj s ekipom (TV + mobiteli) — ovaj uređaj je TV ekran i poslužitelj
 *  3) 🙋 Pridruži se igri (kao igrač) — mobitel se spaja na igru (Wi-Fi ili internet)
 *  4) 🌐 TV ekran s interneta (server) — TV ekran za igru hostanu u oblaku
 */
@Composable
fun MenuEkran(
    tv: Boolean,
    onSolo: () -> Unit,
    onDvoboj: () -> Unit,
    onHost: () -> Unit,
    onJoin: () -> Unit,
    onRemote: () -> Unit
) {
    val f = if (tv) 1.3f else 1f
    val frPrva = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        if (tv) {
            delay(80)
            try { frPrva.requestFocus() } catch (_: Exception) { }
        }
    }

    StudioPozadina(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = (18 * f).dp, vertical = (18 * f).dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            PotjeraLogo(f, velicina = 40f)
            Spacer(Modifier.height((2 * f).dp))
            Text(
                "KVIZ U STILU SHOWA  ·  ODABERI NAČIN IGRE",
                color = PlavaSvijetla,
                fontSize = (13.5f * f).sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (1.5f * f).sp,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height((16 * f).dp))

            if (tv) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy((8 * f).dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy((8 * f).dp)
                    ) {
                        Karta(
                            "🎯 Igraj sam protiv Lovca",
                            "1 igrač na uređaju protiv AI Lovca — pojedinačno, ploča i završna potjera.",
                            f, Modifier.weight(1f), frPrva, onSolo
                        )
                        Karta(
                            "⚔️ Dvoboj — igrač protiv igrača",
                            "2–4 igrača na TV-u, bez Lovca: svi odgovaraju na isto pitanje (prvi odgovor → ostali imaju 5 s), 30 pitanja, ploča 0–30 pokazuje ko je u vodstvu.",
                            f, Modifier.weight(1f), null, onDvoboj
                        )
                        Karta(
                            "📺 Igraj s ekipom (TV + mobiteli)",
                            "TV ekran: 1–4 natjecatelja + Lovac (ili AI) pridružuju se sa svojih mobitela.",
                            f, Modifier.weight(1f), null, onHost
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy((8 * f).dp)
                    ) {
                        Karta(
                            "🙋 Pridruži se igri (kao igrač)",
                            "Mobitel kao igrač u tuđoj ekipnoj igri — sama nađe igru na Wi-Fi mreži.",
                            f, Modifier.weight(1f), null, onJoin
                        )
                        Karta(
                            "🌐 TV ekran s interneta",
                            "Igra hostana na serveru (internet) — upiši adresu servera, ovaj uređaj je TV ekran.",
                            f, Modifier.weight(1f), null, onRemote
                        )
                    }
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy((10 * f).dp)
                ) {
                    Karta(
                        "🎯 Igraj sam protiv Lovca",
                        "1 igrač na uređaju protiv AI Lovca — pojedinačno, ploča i završna potjera. Ne treba internet ni drugi uređaj.",
                        f, Modifier.fillMaxWidth(), null, onSolo
                    )
                    Karta(
                        "⚔️ Dvoboj — igrač protiv igrača (bez Lovca)",
                        "2–4 igrača bez Lovca: svi odgovaraju na isto pitanje u isto vrijeme (kad prvi odgovori, ostali imaju 5 s). Igra ima 30 pitanja, svaki točan odgovor = +1 polje na ploči (0–30), a pobjednik je igrač s najviše točnih odgovora.",
                        f, Modifier.fillMaxWidth(), null, onDvoboj
                    )
                    Karta(
                        "📺 Igraj s ekipom (TV + mobiteli)",
                        "Ovaj uređaj je TV ekran. 1–4 natjecatelja i Lovac (ili AI) pridružuju se sa svojih mobitela preko web preglednika — na istom Wi-Fi-ju. Poveznica i kod sobe pišu na ekranu.",
                        f, Modifier.fillMaxWidth(), null, onHost
                    )
                    Karta(
                        "🙋 Pridruži se igri (kao igrač)",
                        "Već netko vodi ekipnu igru na TV ekranu ili serveru? Pridruži se s ovog mobitela — igra se sama nađe na Wi-Fi mreži ili upiši adresu/link i kod sobe.",
                        f, Modifier.fillMaxWidth(), null, onJoin
                    )
                    Karta(
                        "🌐 TV ekran s interneta (server)",
                        "Ako je igra hostana na internetu (npr. Render ili VPS), upiši adresu servera — ovaj uređaj postaje TV ekran s pitanjima, QR kodom i glasom.",
                        f, Modifier.fillMaxWidth(), null, onRemote
                    )
                }
            }

            Spacer(Modifier.height((16 * f).dp))
            Text(
                if (tv) "Računalo ne mora biti upaljeno — aplikacija sama vodi igru."
                else "Aplikacija sama vodi igru — računalo ne mora biti upaljeno.\nU ekipnom načinu mobiteli se spajaju preko poveznice/QR-a s TV ekrana, a preko interneta preko servera.",
                color = Prigusen, fontSize = (12.5f * f).sp, textAlign = TextAlign.Center, lineHeight = (16 * f).sp
            )
        }
    }
}
