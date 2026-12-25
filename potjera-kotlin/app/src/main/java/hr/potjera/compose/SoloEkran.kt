package hr.potjera.compose

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/** Solo igra: 0 = početni ekran, 1 = igra, 2 = kraj. */
@Composable
fun SoloEkran(st: SoloStanje, tv: Boolean, onNazad: () -> Unit) {
    LaunchedEffect(Unit) { st.ucitaj() }
    DisposableEffect(Unit) { onDispose { st.zaustavi() } }
    StudioPozadina(Modifier.fillMaxSize()) {
        when (st.strana) {
            0 -> SoloPocetak(st, tv, onNazad)
            1 -> SoloIgraEkran(st, tv)
            else -> SoloKrajEkran(st, tv, onNazad)
        }
    }
}

// ============================================================
//  POČETNI EKRAN
// ============================================================
@Composable
private fun SoloPocetak(st: SoloStanje, tv: Boolean, onNazad: () -> Unit) {
    val f = if (tv) 1.35f else 1f
    val frIgraj = remember { FocusRequester() }
    LaunchedEffect(st.ucitano) {
        if (tv && st.ucitano) {
            delay(80)
            try { frIgraj.requestFocus() } catch (_: Exception) { }
        }
    }
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding((14 * f).dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PotjeraLogo(0.82f * f)
            Spacer(Modifier.weight(1f))
            val oblik = RoundedCornerShape(6.dp)
            Box(
                modifier = Modifier
                    .clip(oblik)
                    .background(Color(0xFF0A1438))
                    .border(1.5.dp, Color(0xFF7FA8FF), oblik)
                    .padding(horizontal = (9 * f).dp, vertical = (3 * f).dp)
            ) {
                Text("SOLO", color = PlavaSvijetla, fontWeight = FontWeight.Bold, fontSize = (12 * f).sp, letterSpacing = (1.5f * f).sp)
            }
        }
        Spacer(Modifier.height((8 * f).dp))
        Text("🎯 SAM PROTIV LOVCA", color = Tekst, fontWeight = FontWeight.Black, fontSize = (24 * f).sp, letterSpacing = (0.5f * f).sp)
        Spacer(Modifier.height((4 * f).dp))
        Text(
            "Ti i AI Lovac — cijela Potjera na tvom uređaju. Bez interneta i bez drugih igrača.",
            color = Prigusen, fontSize = (14.5f * f).sp, lineHeight = (18 * f).sp
        )
        Spacer(Modifier.height((12 * f).dp))

        Text("LOVAC (AI) — TEŽINA", color = PlavaSvijetla, fontWeight = FontWeight.Bold, fontSize = (12 * f).sp, letterSpacing = (1 * f).sp)
        Spacer(Modifier.height((5 * f).dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy((5 * f).dp)) {
            for (i in 0..3) {
                val aktivan = st.tezina == i
                Gumb(
                    tekst = SoloIgra.TEZ_NAZIV[i],
                    onClick = { st.odaberiTezinu(i) },
                    modifier = Modifier.weight(1f),
                    pozadina = if (aktivan) Color(0xFF1E4FD8) else Color(0xD00E1F52),
                    okvir = if (aktivan) Zlato else Color(0xFF3456A8),
                    bojaTeksta = if (aktivan) Zlato else Tekst,
                    velicina = (13 * f).sp, paddingV = (10 * f).dp, paddingH = (4 * f).dp
                )
            }
        }
        Spacer(Modifier.height((10 * f).dp))

        Text("TEMPO", color = PlavaSvijetla, fontWeight = FontWeight.Bold, fontSize = (12 * f).sp, letterSpacing = (1 * f).sp)
        Spacer(Modifier.height((5 * f).dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy((5 * f).dp)) {
            val opcije = listOf("Službeni 60 / 120 s", "Brzi 30 / 60 s")
            for (i in 0..1) {
                val aktivan = st.brzi == (i == 1)
                Gumb(
                    tekst = opcije[i],
                    onClick = { st.odaberiTempo(i == 1) },
                    modifier = Modifier.weight(1f),
                    pozadina = if (aktivan) Color(0xFF1E4FD8) else Color(0xD00E1F52),
                    okvir = if (aktivan) Zlato else Color(0xFF3456A8),
                    bojaTeksta = if (aktivan) Zlato else Tekst,
                    velicina = (13 * f).sp, paddingV = (10 * f).dp, paddingH = (4 * f).dp
                )
            }
        }
        Spacer(Modifier.height((8 * f).dp))

        // Kvačica: čitanje pitanja naglas
        val interC = remember { MutableInteractionSource() }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().clickable(
                interactionSource = interC, indication = null
            ) { st.citaj = !st.citaj }
        ) {
            Checkbox(
                checked = st.citaj,
                onCheckedChange = { st.citaj = it },
                colors = CheckboxDefaults.colors(checkedColor = Zelena, uncheckedColor = Prigusen, checkmarkColor = Tekst)
            )
            Text("🔊 Čitaj pitanja naglas (hrvatski glas)", color = Tekst, fontSize = (14.5f * f).sp)
        }

        // Kvačica: čitanje ponuđenih odgovora (A / B / C)
        val interO = remember { MutableInteractionSource() }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().clickable(
                interactionSource = interO, indication = null
            ) { if (st.citaj) st.citajOpcije = !st.citajOpcije }
        ) {
            Checkbox(
                checked = st.citajOpcije && st.citaj,
                onCheckedChange = { st.citajOpcije = it },
                enabled = st.citaj,
                colors = CheckboxDefaults.colors(checkedColor = Zelena, uncheckedColor = Prigusen, checkmarkColor = Tekst)
            )
            Text("Čitaj i ponuđene odgovore (A / B / C)", color = if (st.citaj) Tekst else Prigusen, fontSize = (14.5f * f).sp)
        }
        Spacer(Modifier.height((8 * f).dp))

        val tekstGumba = when {
            st.greska != null -> "Greška: ${st.greska}"
            !st.ucitano -> "Učitavanje pitanja…"
            else -> "▶ IGRAJ"
        }
        Gumb(
            tekst = tekstGumba,
            onClick = { st.igraj() },
            modifier = Modifier.fillMaxWidth().focusRequester(frIgraj),
            pozadina = Zlato, okvir = Zlato, bojaTeksta = Tamno,
            velicina = (20 * f).sp, paddingV = (14 * f).dp,
            omogucen = st.ucitano && st.greska == null
        )
        Spacer(Modifier.height((12 * f).dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape((12 * f).dp))
                .background(Color(0x99101E4E))
                .border(1.dp, Color(0xFF2E4F9E), RoundedCornerShape((12 * f).dp))
                .padding((12 * f).dp)
        ) {
            Text(
                "1️⃣ Pojedinačno (60 s): svaki točan odgovor = 500 €.\n" +
                    "2️⃣ Ponuda Lovca: niža ponuda = 4 koraka prednosti, osvojeni iznos = 3, viša ponuda = 2.\n" +
                    "3️⃣ Ploča: ti i Lovac odgovarate na isto pitanje — tko prvi odgovori, drugi ima 5 s. Točan = +1 polje; izlaz je polje 7. Ako te Lovac stigne — ispadaš.\n" +
                    "4️⃣ Završna potjera: ti 120 s (koraci = 1 + točni), zatim Lovac 120 s juri do tvog broja koraka. Na svaki njegov promašaj imaš 5 s i Lovac gubi 1 korak.",
                color = Prigusen, fontSize = (12.5f * f).sp, lineHeight = (16 * f).sp
            )
        }
        Spacer(Modifier.height((12 * f).dp))
        Gumb(
            tekst = "🏠 Glavna stranica",
            onClick = onNazad,
            modifier = Modifier.fillMaxWidth(),
            pozadina = Color(0xD00E1F52), okvir = Color(0xFF3456A8), bojaTeksta = Tekst,
            velicina = (16 * f).sp, paddingV = (11 * f).dp
        )
        Spacer(Modifier.height((10 * f).dp))
    }
}

// ============================================================
//  EKRAN IGRE
// ============================================================
@Composable
private fun SoloIgraEkran(st: SoloStanje, tv: Boolean) {
    val f = if (tv) 1.35f else 1f
    var sada by remember { mutableLongStateOf(SystemClock.uptimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            sada = SystemClock.uptimeMillis()
            delay(100)
        }
    }

    val preostalo: Long = if (st.timerKraj > 0) ((st.timerKraj - sada + 999) / 1000).coerceAtLeast(0) else -1
    val timerSakriven = st.timerKraj <= 0 || (preostalo <= 0 && st.timerSakrij)
    val timerTekst = if (timerSakriven) "--:--" else vrijemeTekst(preostalo)
    val timerBoja = when {
        timerSakriven -> Prigusen
        st.timerKraj - sada <= 5000 -> Color(0xFFFF6B6B)
        else -> Tekst
    }
    val fazaNaslov = when (st.faza) {
        SoloIgra.POJED -> "1️⃣ POJEDINAČNA IGRA"
        SoloIgra.PONUDA -> "2️⃣ PONUDA LOVCA"
        SoloIgra.PLOCA_PITANJA, SoloIgra.PLOCA_REVEAL, SoloIgra.PLOCA_ISHOD -> "3️⃣ PLOČA POTJERE"
        SoloIgra.EKIPA, SoloIgra.EKIPA_ISHOD -> "4️⃣ ZAVRŠNA POTJERA — EKIPA"
        SoloIgra.LOVAC_PITANJE, SoloIgra.LOVAC_PUSHBACK, SoloIgra.LOVAC_REVEAL -> "4️⃣ ZAVRŠNA POTJERA — LOVAC"
        else -> ""
    }

    val igra = st.igra
    val ekipaTocnih = igra?.ekipaTocnih ?: 0
    val koraciPrikaz = when {
        st.faza == SoloIgra.EKIPA -> 1 + ekipaTocnih
        st.koraci > 0 -> st.koraci
        else -> igra?.koraci ?: 0
    }
    val iznosTekst = when (st.faza) {
        SoloIgra.POJED -> SoloIgra.novac(st.pojedTocnih * SoloIgra.POENI)
        SoloIgra.PONUDA -> SoloIgra.novac(if (st.ponuda.odabran >= 0) st.ulog else st.pojedTocnih * SoloIgra.POENI)
        else -> SoloIgra.novac(st.ulog)
    }
    // ---- 3D studio: način, naslov i podtekst za veliki ekran ----
    val nacin3d = when (st.faza) {
        SoloIgra.PLOCA_PITANJA, SoloIgra.PLOCA_REVEAL, SoloIgra.PLOCA_ISHOD -> Nacin3D.PLOCA
        SoloIgra.EKIPA, SoloIgra.EKIPA_ISHOD,
        SoloIgra.LOVAC_PITANJE, SoloIgra.LOVAC_PUSHBACK, SoloIgra.LOVAC_REVEAL -> Nacin3D.LJESTVICA
        else -> Nacin3D.EKRAN
    }
    val naslov3d = when (st.faza) {
        SoloIgra.POJED -> "1. POJEDINAČNA IGRA"
        SoloIgra.PONUDA -> "2. PONUDA LOVCA"
        SoloIgra.PLOCA_PITANJA, SoloIgra.PLOCA_REVEAL, SoloIgra.PLOCA_ISHOD -> "3. PLOČA POTJERE"
        SoloIgra.EKIPA, SoloIgra.EKIPA_ISHOD -> "4. ZAVRŠNA POTJERA — EKIPA"
        SoloIgra.LOVAC_PITANJE, SoloIgra.LOVAC_PUSHBACK, SoloIgra.LOVAC_REVEAL -> "4. ZAVRŠNA POTJERA — LOVAC"
        else -> "POTJERA"
    }
    val pod3d = when (st.faza) {
        SoloIgra.POJED -> "${st.pojedTocnih} točnih"
        SoloIgra.PONUDA -> "osvojeno u pojedinačnoj igri"
        SoloIgra.PLOCA_PITANJA, SoloIgra.PLOCA_REVEAL, SoloIgra.PLOCA_ISHOD -> "TI: ${st.plocaIg}  ·  LOVAC: ${st.plocaLov}  ·  IZLAZ: 7"
        SoloIgra.EKIPA, SoloIgra.EKIPA_ISHOD -> "KORACI: $koraciPrikaz"
        else -> "TI: $koraciPrikaz  ·  LOVAC: ${st.lovPoz}"
    }
    val stanje3d = Stanje3D(
        nacin = nacin3d,
        naslov = naslov3d,
        iznos = iznosTekst,
        pod = pod3d,
        igPoz = st.plocaIg,
        lovPoz = st.plocaLov,
        lovacPoz = if (st.faza == SoloIgra.EKIPA || st.faza == SoloIgra.EKIPA_ISHOD) 0 else st.lovPoz,
        koraci = koraciPrikaz.coerceAtLeast(1)
    )

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding((12 * f).dp)
    ) {
        // Zaglavlje: neon logo + gumb za utišavanje + timer kutija
        Row(verticalAlignment = Alignment.CenterVertically) {
            PotjeraLogo(0.74f * f)
            Spacer(Modifier.weight(1f))
            Gumb(
                tekst = if (st.citaj) "🔊" else "🔇",
                onClick = { st.citaj = !st.citaj; if (!st.citaj) st.prekiniGovor() },
                paddingV = (6 * f).dp, paddingH = (9 * f).dp,
                pozadina = Color(0xFF0A1438), okvir = Color(0xFF7FA8FF), bojaTeksta = Tekst,
                velicina = (16 * f).sp
            )
            Spacer(Modifier.width((8 * f).dp))
            TimerKutija(timerTekst, timerBoja, f)
        }
        if (fazaNaslov.isNotEmpty()) {
            Spacer(Modifier.height((4 * f).dp))
            Text(fazaNaslov, color = PlavaSvijetla, fontWeight = FontWeight.Bold, fontSize = (13.5f * f).sp, letterSpacing = (1f * f).sp)
        }
        Spacer(Modifier.height((8 * f).dp))

        // 3D studio: voditelj za govornicom + veliki ekran + ploča / ljestvica potjere
        Studio3D(
            stanje = stanje3d,
            modifier = Modifier
                .fillMaxWidth()
                .height((190 * f).dp)
                .clip(RoundedCornerShape((12 * f).dp))
                .border(2.dp, Color(0xFF3F6FD8), RoundedCornerShape((12 * f).dp))
        )
        Spacer(Modifier.height((8 * f).dp))

        // Pitanje
        if (st.opcijeVidljive) {
            if (st.pod.isNotEmpty()) {
                Text(st.pod, color = Prigusen, fontWeight = FontWeight.Bold, fontSize = (14 * f).sp)
                Spacer(Modifier.height((2 * f).dp))
            }
            st.pit?.let { p ->
                Text(p.q, color = Tekst, fontWeight = FontWeight.Bold, fontSize = (19 * f).sp, lineHeight = (24 * f).sp)
            }
            Spacer(Modifier.height((8 * f).dp))

            for ((i, o) in st.opcije.withIndex()) {
                val (poz, okv, boja) = when (o.stil) {
                    StilOpcije.ODABRANO -> Triple(Odabrano, Zlato, Zlato)
                    StilOpcije.TOCNO -> Triple(OkPoz, Zelena, ZelenaT)
                    StilOpcije.NETOCNO -> Triple(FailPoz, Crvena, CrvenaT)
                    StilOpcije.LOVAC -> Triple(ChasePoz, Crvena, CrvenaT)
                    StilOpcije.PRIGUSENO -> Triple(PlavaTamna, Color(0xFF263F7A), Prigusen)
                    else -> Triple(Color(0xFF12318C), Color(0xFF3F6FD8), Tekst)
                }
                Gumb(
                    tekst = o.tekst,
                    onClick = { st.odgovor(i) },
                    modifier = Modifier.fillMaxWidth().padding(bottom = (7 * f).dp),
                    pozadina = poz, okvir = okv, bojaTeksta = boja,
                    velicina = (16.5f * f).sp, paddingV = (13 * f).dp, paddingH = (14 * f).dp,
                    omogucen = o.omogucena,
                    poravnanje = Alignment.CenterStart
                )
            }
            if (st.preskociVidljiv) {
                Spacer(Modifier.height((2 * f).dp))
                Gumb(
                    tekst = "⏭ Preskoči pitanje",
                    onClick = { st.preskoci() },
                    modifier = Modifier.fillMaxWidth(),
                    pozadina = Color(0xD00E1F52), okvir = Color(0xFF3456A8), bojaTeksta = Tekst,
                    velicina = (15 * f).sp, paddingV = (11 * f).dp
                )
            }
        }

        // Ponuda Lovca
        if (st.ponuda.vidljiva) {
            Text(st.ponuda.pod, color = Tekst, fontSize = (15.5f * f).sp, lineHeight = (20 * f).sp)
            Spacer(Modifier.height((10 * f).dp))
            for (i in 0..2) {
                val odabran = st.ponuda.odabran == i
                val tekst = st.ponuda.gumbi.getOrElse(i) { "" }
                Gumb(
                    tekst = tekst,
                    onClick = { st.ponudaIzbor(i) },
                    modifier = Modifier.fillMaxWidth().padding(bottom = (9 * f).dp),
                    pozadina = if (odabran) Odabrano else Color(0xFF12318C),
                    okvir = if (odabran) Zlato else if (i == 1) Zlato else Color(0xFF3F6FD8),
                    bojaTeksta = if (odabran) Zlato else Tekst,
                    velicina = (16 * f).sp, paddingV = (14 * f).dp,
                    omogucen = st.ponuda.omoguceni.getOrElse(i) { false }
                )
            }
        }

        // Status
        if (st.status.isNotEmpty()) {
            Spacer(Modifier.height((8 * f).dp))
            Text(
                st.status,
                color = if (st.statusDobro) ZelenaT else if (st.status.startsWith("❌") || st.status.startsWith("⌛") || st.status.startsWith("😈 Lovac te")) CrvenaT else Prigusen,
                fontSize = (15 * f).sp, fontWeight = FontWeight.Bold, lineHeight = (19 * f).sp
            )
        }
        Spacer(Modifier.height((10 * f).dp))
        Gumb(
            tekst = "🏠 Prekini igru",
            onClick = { st.promijeniPostavke() },
            modifier = Modifier.fillMaxWidth(),
            pozadina = Color(0x660E1F52), okvir = Color(0xFF2E4F9E), bojaTeksta = Prigusen,
            velicina = (14 * f).sp, paddingV = (10 * f).dp
        )
        Spacer(Modifier.height((10 * f).dp))
    }
}

// ============================================================
//  EKRAN KRAJA
// ============================================================
@Composable
private fun SoloKrajEkran(st: SoloStanje, tv: Boolean, onNazad: () -> Unit) {
    val f = if (tv) 1.35f else 1f
    val fr = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        if (tv) {
            delay(80)
            try { fr.requestFocus() } catch (_: Exception) { }
        }
    }
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding((16 * f).dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height((8 * f).dp))
        PotjeraLogo(f, velicina = 36f)
        Spacer(Modifier.height((14 * f).dp))
        Text(if (st.krajPobjeda) "🏆" else "😈", fontSize = (60 * f).sp)
        Spacer(Modifier.height((4 * f).dp))
        Text(
            if (st.krajPobjeda) "POBJEDA!" else "Lovac je pobijedio",
            color = if (st.krajPobjeda) ZelenaT else CrvenaT,
            fontWeight = FontWeight.Black, fontSize = (28 * f).sp, textAlign = TextAlign.Center
        )
        Spacer(Modifier.height((8 * f).dp))
        Text(st.krajPod, color = Tekst, fontSize = (16 * f).sp, textAlign = TextAlign.Center, lineHeight = (21 * f).sp)
        Spacer(Modifier.height((12 * f).dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape((14 * f).dp))
                .background(Color(0x99101E4E))
                .border(1.dp, Color(0xFF2E4F9E), RoundedCornerShape((14 * f).dp))
                .padding((14 * f).dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                st.krajIznos,
                color = if (st.krajPobjeda) Zlato else Prigusen,
                fontWeight = FontWeight.Black, fontSize = (21 * f).sp, textAlign = TextAlign.Center
            )
            Spacer(Modifier.height((8 * f).dp))
            Text(st.krajStat, color = Prigusen, fontSize = (12.5f * f).sp, textAlign = TextAlign.Center, lineHeight = (17 * f).sp)
        }
        Spacer(Modifier.height((18 * f).dp))

        Gumb(
            tekst = "🔁 IGRAJ PONOVNO",
            onClick = { st.igraj() },
            modifier = Modifier.fillMaxWidth().focusRequester(fr),
            pozadina = Zlato, okvir = Zlato, bojaTeksta = Tamno,
            velicina = (19 * f).sp, paddingV = (14 * f).dp
        )
        Spacer(Modifier.height((10 * f).dp))
        Gumb(
            tekst = "⚙️ Promijeni težinu / tempo",
            onClick = { st.promijeniPostavke() },
            modifier = Modifier.fillMaxWidth(),
            pozadina = Color(0xD00E1F52), okvir = Color(0xFF3456A8), bojaTeksta = Tekst,
            velicina = (16 * f).sp, paddingV = (11 * f).dp
        )
        Spacer(Modifier.height((10 * f).dp))
        Gumb(
            tekst = "🏠 Glavna stranica",
            onClick = onNazad,
            modifier = Modifier.fillMaxWidth(),
            pozadina = Color(0x660E1F52), okvir = Color(0xFF2E4F9E), bojaTeksta = Prigusen,
            velicina = (15 * f).sp, paddingV = (10 * f).dp
        )
        Spacer(Modifier.height((10 * f).dp))
    }
}
