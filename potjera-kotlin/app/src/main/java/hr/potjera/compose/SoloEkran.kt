package hr.potjera.compose

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/**
 * Solo igra — imersivni prikaz: 3D studio (voditelj, govornica, veliki ekran, ploča/ljestvica)
 * zauzima CIJELI ekran, a pitanje, odgovori i HUD su prozirni slojevi preko njega.
 * Strane: 0 = početni ekran, 1 = igra, 2 = kraj.
 */
@Composable
fun SoloEkran(st: SoloStanje, tv: Boolean, onNazad: () -> Unit) {
    LaunchedEffect(Unit) { st.ucitaj() }
    DisposableEffect(Unit) { onDispose { st.zaustavi() } }
    when (st.strana) {
        0 -> SoloPocetak(st, tv, onNazad)
        1 -> SoloIgraEkran(st, tv)
        else -> SoloKrajEkran(st, tv, onNazad)
    }
}

// ============================================================
//  POČETNI EKRAN (3D studio u pozadini + staklena kartica s postavkama)
// ============================================================
@Composable
private fun SoloPocetak(st: SoloStanje, tv: Boolean, onNazad: () -> Unit) {
    val f = if (tv) 1.35f else 1f
    val frIgraj = remember { FocusRequester() }
    var pomoc by remember { mutableStateOf(false) }
    LaunchedEffect(st.ucitano) {
        if (tv && st.ucitano) {
            delay(80)
            try { frIgraj.requestFocus() } catch (_: Exception) { }
        }
    }
    val stanje3d = Stanje3D(
        nacin = Nacin3D.EKRAN,
        naslov = "SAM PROTIV LOVCA",
        iznos = if (st.ucitano) "SPREMAN?" else "…",
        pod = if (st.ucitano) "AI Lovac čeka" else "Učitavanje pitanja"
    )
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val portret = maxWidth < maxHeight
        val visinaEkrana = maxHeight
        if (portret) {
            // Portret: 3D studio preko cijelog ekrana, postavke u staklenoj kartici dolje.
            Studio3D(stanje = stanje3d, modifier = Modifier.fillMaxSize())
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(
                        0f to Color(0x22070B18),
                        0.30f to Color(0x8C070B18),
                        0.48f to Color(0xE6070B18),
                        0.62f to Color(0xFF070B18),
                        1f to Color(0xFF070B18)
                    )
                )
            )
            Column(
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(horizontal = (14 * f).dp, vertical = (10 * f).dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PotjeraLogo(0.82f * f)
                    Spacer(Modifier.weight(1f))
                    OznakaSolo(f)
                }
                // Prostor da se u gornjem dijelu vidi 3D studio (voditelj + veliki ekran)
                Spacer(Modifier.height(visinaEkrana * 0.40f))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape((20 * f).dp))
                        .background(Color(0xD90B1534))
                        .border(1.dp, Color(0xFF2E4F9E), RoundedCornerShape((20 * f).dp))
                        .padding((14 * f).dp)
                ) {
                    PostavkeSadrzaj(st, f, frIgraj, onNazad, pomoc, { pomoc = !pomoc }, prikaziOpis = true)
                }
                Spacer(Modifier.height((10 * f).dp))
            }
        } else {
            // Landscape (TV / telefon vodoravno): lijevo 3D studio, desno postavke.
            Row(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                Box(Modifier.weight(0.46f).fillMaxHeight()) {
                    Studio3D(stanje = stanje3d.copy(centrirano = true), modifier = Modifier.fillMaxSize())
                    Row(
                        modifier = Modifier.align(Alignment.TopStart).fillMaxWidth().padding((12 * f).dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        PotjeraLogo(0.72f * f)
                        Spacer(Modifier.weight(1f))
                        OznakaSolo(f)
                    }
                }
                Column(
                    modifier = Modifier
                        .weight(0.54f)
                        .fillMaxHeight()
                        .background(Color(0xF20B1534))
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = (16 * f).dp, vertical = (12 * f).dp)
                ) {
                    PostavkeSadrzaj(st, f, frIgraj, onNazad, pomoc, { pomoc = !pomoc }, prikaziOpis = false)
                }
            }
        }
    }
}

@Composable
private fun OznakaSolo(f: Float) {
    val oblik = RoundedCornerShape(6.dp)
    Box(
        modifier = Modifier
            .clip(oblik)
            .background(Color(0xCC0A1438))
            .border(1.5.dp, Color(0xFF7FA8FF), oblik)
            .padding(horizontal = (9 * f).dp, vertical = (3 * f).dp)
    ) {
        Text("SOLO", color = PlavaSvijetla, fontWeight = FontWeight.Bold, fontSize = (12 * f).sp, letterSpacing = (1.5f * f).sp)
    }
}

@Composable
private fun PostavkeSadrzaj(
    st: SoloStanje, f: Float, frIgraj: FocusRequester,
    onNazad: () -> Unit, pomoc: Boolean, onPomoc: () -> Unit, prikaziOpis: Boolean
) {
    Text("🎯 SAM PROTIV LOVCA", color = Tekst, fontWeight = FontWeight.Black, fontSize = (22 * f).sp, letterSpacing = (0.5f * f).sp)
    if (prikaziOpis) {
        Spacer(Modifier.height((3 * f).dp))
        Text(
            "Ti i AI Lovac — cijela Potjera na tvom uređaju. Bez interneta i bez drugih igrača.",
            color = Prigusen, fontSize = (13.5f * f).sp, lineHeight = (17 * f).sp
        )
    }
    Spacer(Modifier.height((8 * f).dp))

    Text("LOVAC (AI) — TEŽINA", color = PlavaSvijetla, fontWeight = FontWeight.Bold, fontSize = (11.5f * f).sp, letterSpacing = (1 * f).sp)
    Spacer(Modifier.height((4 * f).dp))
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
                velicina = ((if (prikaziOpis) 12.5f else 11f) * f).sp, paddingV = (8 * f).dp, paddingH = (4 * f).dp
            )
        }
    }
    Spacer(Modifier.height((6 * f).dp))

    Text("TEMPO", color = PlavaSvijetla, fontWeight = FontWeight.Bold, fontSize = (11.5f * f).sp, letterSpacing = (1 * f).sp)
    Spacer(Modifier.height((4 * f).dp))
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
                velicina = (12.5f * f).sp, paddingV = (8 * f).dp, paddingH = (4 * f).dp
            )
        }
    }
    Spacer(Modifier.height((2 * f).dp))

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
        Text("🔊 Čitaj pitanja naglas (hrvatski glas)", color = Tekst, fontSize = (13.5f * f).sp)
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
        Text("Čitaj i ponuđene odgovore (A / B / C)", color = if (st.citaj) Tekst else Prigusen, fontSize = (13.5f * f).sp)
    }
    Spacer(Modifier.height((5 * f).dp))

    val tekstGumba = when {
        st.greska != null -> "Greška: ${st.greska}"
        !st.ucitano -> "Učitavanje pitanja…"
        else -> "▶ IGRAJ"
    }
    Gumb(
        tekst = tekstGumba,
        onClick = { st.igraj() },
        modifier = Modifier.fillMaxWidth().focusRequester(frIgraj),
        pozadina = Zlato, okvir = Color(0xFFFFE08A), bojaTeksta = Tamno,
        velicina = (20 * f).sp, paddingV = (13 * f).dp,
        omogucen = st.ucitano && st.greska == null
    )
    Spacer(Modifier.height((7 * f).dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy((8 * f).dp)) {
        Gumb(
            tekst = if (pomoc) "ℹ️ Sakrij pravila" else "ℹ️ Kako se igra",
            onClick = onPomoc,
            modifier = Modifier.weight(1f),
            pozadina = Color(0xB30E1F52), okvir = Color(0xFF3456A8), bojaTeksta = Tekst,
            velicina = (13.5f * f).sp, paddingV = (9 * f).dp, paddingH = (6 * f).dp
        )
        Gumb(
            tekst = "🏠 Glavna stranica",
            onClick = onNazad,
            modifier = Modifier.weight(1f),
            pozadina = Color(0xB30E1F52), okvir = Color(0xFF3456A8), bojaTeksta = Tekst,
            velicina = (13.5f * f).sp, paddingV = (9 * f).dp, paddingH = (6 * f).dp
        )
    }
    if (pomoc) {
        Spacer(Modifier.height((8 * f).dp))
        Text(
            "1️⃣ Pojedinačno (60 s): svaki točan odgovor = 500 €.\n" +
                "2️⃣ Ponuda Lovca: niža ponuda = 4 koraka prednosti, osvojeni iznos = 3, viša ponuda = 2.\n" +
                "3️⃣ Ploča: ti i Lovac odgovarate na isto pitanje — tko prvi odgovori, drugi ima 5 s. Točan = +1 polje; izlaz je polje 7. Ako te Lovac stigne — ispadaš.\n" +
                "4️⃣ Završna potjera: ti 120 s (koraci = 1 + točni), zatim Lovac 120 s juri do tvog broja koraka. Na svaki njegov promašaj imaš 5 s i Lovac gubi 1 korak.",
            color = Prigusen, fontSize = (12f * f).sp, lineHeight = (15.5f * f).sp
        )
    }
}

// ============================================================
//  EKRAN IGRE (cijeli ekran = 3D studio, HUD slojevi preko njega)
//  Portret: studio gore, stakleni HUD dolje preko cijele širine.
//  Landscape (TV / telefon vodoravno): studio lijevo, HUD panel desno.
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
    LaunchedEffect(preostalo) { if (preostalo in 1L..5L) Zvukovi.sviraj(Zvukovi.Vrsta.TIK) }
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

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val portret = maxWidth < maxHeight
        val visinaEkrana = maxHeight

        // 1) 3D studio preko cijelog ekrana
        if (portret) Studio3D(stanje = stanje3d, modifier = Modifier.fillMaxSize())
        else Studio3D(stanje = stanje3d.copy(centrirano = true), modifier = Modifier.fillMaxSize())

        // 3) HUD s pitanjem / odgovorima / ponudom / statusom
        if (portret) {
            // Portret: staklena ploča dolje preko cijele širine.
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            0.14f to Color(0xD9070B18),
                            0.30f to Color(0xF5070B18),
                            1f to Color(0xFF070B18)
                        )
                    )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = visinaEkrana * 0.54f)
                        .verticalScroll(rememberScrollState())
                        .windowInsetsPadding(WindowInsets.safeDrawing)
                        .padding(start = (14 * f).dp, end = (14 * f).dp, top = (30 * f).dp, bottom = (10 * f).dp)
                ) {
                    SadrzajHud(st, f)
                }
            }
        } else {
            // Landscape: HUD panel desno (studio je lijevo u kadru).
            Column(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .fillMaxHeight()
                    .fillMaxWidth(0.42f)
                    .background(
                        Brush.horizontalGradient(
                            0f to Color.Transparent,
                            0.10f to Color(0xD9070B18),
                            0.28f to Color(0xF5070B18),
                            1f to Color(0xFF070B18)
                        )
                    )
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .verticalScroll(rememberScrollState())
                    .padding(start = (30 * f).dp, end = (16 * f).dp, top = (46 * f).dp, bottom = (14 * f).dp)
            ) {
                SadrzajHud(st, f * 0.90f)
            }
        }
        // 2) Gornji HUD: logo • faza • zvuk • timer (iznad HUD panela)
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        0f to Color(0xCC070B18),
                        0.7f to Color(0x80070B18),
                        1f to Color.Transparent
                    )
                )
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(start = (14 * f).dp, end = (14 * f).dp, top = (8 * f).dp, bottom = (12 * f).dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PotjeraLogo(0.64f * f)
            Spacer(Modifier.width((10 * f).dp))
            if (fazaNaslov.isNotEmpty()) {
                val oblik = RoundedCornerShape(50)
                Box(
                    modifier = Modifier
                        .clip(oblik)
                        .background(Color(0xB30A1438))
                        .border(1.dp, Color(0xFF3F6FD8), oblik)
                        .padding(horizontal = (10 * f).dp, vertical = (4 * f).dp)
                ) {
                    Text(
                        fazaNaslov, color = PlavaSvijetla, fontWeight = FontWeight.Bold,
                        fontSize = (11.5f * f).sp, letterSpacing = (0.6f * f).sp, maxLines = 1
                    )
                }
            }
            Spacer(Modifier.weight(1f))
            Gumb(
                tekst = if (st.citaj) "🔊" else "🔇",
                onClick = { st.citaj = !st.citaj; Zvukovi.ukljucen = st.citaj; if (!st.citaj) st.prekiniGovor() },
                paddingV = (6 * f).dp, paddingH = (9 * f).dp,
                pozadina = Color(0xCC0A1438), okvir = Color(0xFF7FA8FF), bojaTeksta = Tekst,
                velicina = (15 * f).sp
            )
            Spacer(Modifier.width((8 * f).dp))
            TimerKutija(timerTekst, timerBoja, f)
        }

    }
}

// ============================================================
//  Sadržaj HUD-a igre (status, pitanje, odgovori, ponuda, gumbi)
// ============================================================
@Composable
private fun SadrzajHud(st: SoloStanje, f: Float) {
    // Status (točno / netočno / Lovac te stigao …)
    if (st.status.isNotEmpty()) {
        val bojaStatusa = if (st.statusDobro) ZelenaT
        else if (st.status.startsWith("❌") || st.status.startsWith("⌛") || st.status.startsWith("😈 Lovac te")) CrvenaT
        else Prigusen
        Text(
            st.status,
            color = bojaStatusa,
            fontSize = (14.5f * f).sp,
            fontWeight = FontWeight.Bold,
            lineHeight = (18 * f).sp,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape((12 * f).dp))
                .background(Color(0xCC0E1B4A))
                .border(1.dp, Color(0xFF2E4F9E), RoundedCornerShape((12 * f).dp))
                .padding(horizontal = (12 * f).dp, vertical = (8 * f).dp)
        )
        Spacer(Modifier.height((6 * f).dp))
    }

    // Pitanje i odgovori
    if (st.opcijeVidljive) {
        if (st.pod.isNotEmpty()) {
            Text(st.pod, color = Zlato, fontWeight = FontWeight.Bold, fontSize = (14 * f).sp)
            Spacer(Modifier.height((2 * f).dp))
        }
        st.pit?.let { p ->
            Text(p.q, color = Tekst, fontWeight = FontWeight.Bold, fontSize = (18.5f * f).sp, lineHeight = (23 * f).sp)
        }
        Spacer(Modifier.height((8 * f).dp))

        for ((i, o) in st.opcije.withIndex()) {
            val (poz, okv, boja) = when (o.stil) {
                StilOpcije.ODABRANO -> Triple(Odabrano, Zlato, Zlato)
                StilOpcije.TOCNO -> Triple(OkPoz, Zelena, ZelenaT)
                StilOpcije.NETOCNO -> Triple(FailPoz, Crvena, CrvenaT)
                StilOpcije.LOVAC -> Triple(ChasePoz, Crvena, CrvenaT)
                StilOpcije.PRIGUSENO -> Triple(PlavaTamna, Color(0xFF263F7A), Prigusen)
                else -> Triple(Color(0xE612318C), Color(0xFF4F80E8), Tekst)
            }
            Gumb(
                tekst = o.tekst,
                onClick = { st.odgovor(i) },
                modifier = Modifier.fillMaxWidth().padding(bottom = (6 * f).dp),
                pozadina = poz, okvir = okv, bojaTeksta = boja,
                velicina = (16f * f).sp, paddingV = (11 * f).dp, paddingH = (14 * f).dp,
                omogucen = o.omogucena,
                poravnanje = Alignment.CenterStart
            )
        }
    }

    // Ponuda Lovca
    if (st.ponuda.vidljiva) {
        Text(st.ponuda.pod, color = Tekst, fontSize = (15 * f).sp, lineHeight = (20 * f).sp)
        Spacer(Modifier.height((8 * f).dp))
        for (i in 0..2) {
            val odabran = st.ponuda.odabran == i
            val tekst = st.ponuda.gumbi.getOrElse(i) { "" }
            Gumb(
                tekst = tekst,
                onClick = { st.ponudaIzbor(i) },
                modifier = Modifier.fillMaxWidth().padding(bottom = (7 * f).dp),
                pozadina = if (odabran) Odabrano else Color(0xE612318C),
                okvir = if (odabran) Zlato else if (i == 1) Zlato else Color(0xFF3F6FD8),
                bojaTeksta = if (odabran) Zlato else Tekst,
                velicina = (15.5f * f).sp, paddingV = (12 * f).dp,
                omogucen = st.ponuda.omoguceni.getOrElse(i) { false }
            )
        }
    }

    // Donji red: Preskoči (ako je dostupno) + Prekini igru
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy((8 * f).dp)) {
        if (st.preskociVidljiv) {
            Gumb(
                tekst = "⏭ Preskoči pitanje",
                onClick = { st.preskoci() },
                modifier = Modifier.weight(1f),
                pozadina = Color(0xB30E1F52), okvir = Color(0xFF3456A8), bojaTeksta = Tekst,
                velicina = (13.5f * f).sp, paddingV = (9 * f).dp, paddingH = (6 * f).dp
            )
        }
        Gumb(
            tekst = "🏠 Prekini igru",
            onClick = { st.promijeniPostavke() },
            modifier = Modifier.weight(1f),
            pozadina = Color(0x800E1F52), okvir = Color(0xFF2E4F9E), bojaTeksta = Prigusen,
            velicina = (13.5f * f).sp, paddingV = (9 * f).dp, paddingH = (6 * f).dp
        )
    }
}

// ============================================================
//  EKRAN KRAJA (3D studio + rezultat: portret = donji panel, landscape = desni panel)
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
    val iznos3d = if (st.krajPobjeda) st.krajIznos.replace("Osvojio/la si ", "") else "0 €"
    val stanje3d = Stanje3D(
        nacin = Nacin3D.EKRAN,
        naslov = if (st.krajPobjeda) "POBJEDA" else "LOVAC JE POBJEDIO",
        iznos = iznos3d,
        pod = if (st.krajPobjeda) "Čestitamo!" else "Više sreće sljedeći put"
    )
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val portret = maxWidth < maxHeight
        val visinaEkrana = maxHeight
        if (portret) Studio3D(stanje = stanje3d, modifier = Modifier.fillMaxSize())
        else Studio3D(stanje = stanje3d.copy(centrirano = true), modifier = Modifier.fillMaxSize())

        val panelPozadina =
            if (portret) Brush.verticalGradient(
                0f to Color.Transparent,
                0.14f to Color(0xD9070B18),
                0.30f to Color(0xF5070B18),
                1f to Color(0xFF070B18)
            ) else Brush.horizontalGradient(
                0f to Color.Transparent,
                0.10f to Color(0xD9070B18),
                0.28f to Color(0xF5070B18),
                1f to Color(0xFF070B18)
            )
        Box(
            modifier = Modifier
                .align(if (portret) Alignment.BottomCenter else Alignment.TopEnd)
                .then(if (portret) Modifier.fillMaxWidth() else Modifier.fillMaxHeight().fillMaxWidth(0.44f))
                .background(panelPozadina)
        ) {
            Column(
                modifier = Modifier
                    .then(if (portret) Modifier.fillMaxWidth().heightIn(max = visinaEkrana * 0.76f) else Modifier.fillMaxWidth().fillMaxHeight())
                    .verticalScroll(rememberScrollState())
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(
                        start = ((if (portret) 16f else 30f) * f).dp,
                        end = (16 * f).dp,
                        top = ((if (portret) 26f else 16f) * f).dp,
                        bottom = (10 * f).dp
                    ),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(if (st.krajPobjeda) "🏆" else "😈", fontSize = (44 * f).sp)
                Spacer(Modifier.height((2 * f).dp))
                Text(
                    if (st.krajPobjeda) "POBJEDA!" else "Lovac je pobijedio",
                    color = if (st.krajPobjeda) ZelenaT else CrvenaT,
                    fontWeight = FontWeight.Black, fontSize = (27 * f).sp, textAlign = TextAlign.Center
                )
                Spacer(Modifier.height((6 * f).dp))
                Text(st.krajPod, color = Tekst, fontSize = (15.5f * f).sp, textAlign = TextAlign.Center, lineHeight = (20 * f).sp)
                Spacer(Modifier.height((10 * f).dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape((14 * f).dp))
                        .background(Color(0xD90B1534))
                        .border(1.dp, Color(0xFF2E4F9E), RoundedCornerShape((14 * f).dp))
                        .padding((14 * f).dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        st.krajIznos,
                        color = if (st.krajPobjeda) Zlato else Prigusen,
                        fontWeight = FontWeight.Black, fontSize = (21 * f).sp, textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height((6 * f).dp))
                    Text(st.krajStat, color = Prigusen, fontSize = (12.5f * f).sp, textAlign = TextAlign.Center, lineHeight = (17 * f).sp)
                }
                Spacer(Modifier.height((14 * f).dp))

                Gumb(
                    tekst = "🔁 IGRAJ PONOVNO",
                    onClick = { st.igraj() },
                    modifier = Modifier.fillMaxWidth().focusRequester(fr),
                    pozadina = Zlato, okvir = Color(0xFFFFE08A), bojaTeksta = Tamno,
                    velicina = (19 * f).sp, paddingV = (14 * f).dp
                )
                Spacer(Modifier.height((8 * f).dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy((8 * f).dp)) {
                    Gumb(
                        tekst = "⚙️ Promijeni težinu",
                        onClick = { st.promijeniPostavke() },
                        modifier = Modifier.weight(1f),
                        pozadina = Color(0xB30E1F52), okvir = Color(0xFF3456A8), bojaTeksta = Tekst,
                        velicina = (13.5f * f).sp, paddingV = (9 * f).dp, paddingH = (6 * f).dp
                    )
                    Gumb(
                        tekst = "🏠 Glavna stranica",
                        onClick = onNazad,
                        modifier = Modifier.weight(1f),
                        pozadina = Color(0xB30E1F52), okvir = Color(0xFF3456A8), bojaTeksta = Tekst,
                        velicina = (13.5f * f).sp, paddingV = (9 * f).dp, paddingH = (6 * f).dp
                    )
                }
            }
        }
    }
}
