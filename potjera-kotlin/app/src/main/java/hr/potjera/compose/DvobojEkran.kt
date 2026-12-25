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
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/**
 * DVODOJ — 2 do 4 igrača naizmjence igraju jedan protiv drugoga, BEZ Lovca.
 * Ista ploča potjere (0..7): točan odgovor = +1 polje, prvi do polja 7 pobjeđuje.
 * Na ploči su svi tokeni (🟢 🔴 🟡 🟣), a veliki ekran i HUD stalno pokazuju ko je u vodstvu.
 *
 * Načini rada:
 *  - lokalno: 2–4 igrača izmjenjuju se na istom ekranu,
 *  - TV domaćin: TV prikazuje adresu, igrači se mobitelima pridružuju i odgovaraju na svom mobitelu.
 */
@Composable
fun DvobojEkran(st: DvobojStanje, tv: Boolean, onNazad: () -> Unit) {
    LaunchedEffect(Unit) { st.ucitaj() }
    DisposableEffect(Unit) { onDispose { st.zaustavi() } }
    when (st.strana) {
        0 -> if (st.tvHost) DvobojLobby(st, tv, onNazad) else DvobojPocetak(st, tv, onNazad)
        1 -> DvobojIgra(st, tv)
        else -> DvobojKraj(st, tv, onNazad)
    }
}

/** Prikaz polja na ploči; iznad 7 (tie-break) prikazuje se kao „polje 7 (+1)". */
private fun poljeTekst(polje: Int): String =
    if (polje <= DvobojStanje.CILJ) "polje $polje / ${DvobojStanje.CILJ}"
    else "polje ${DvobojStanje.CILJ} (+${polje - DvobojStanje.CILJ})"

@Composable
private fun OznakaDvoboj(f: Float) {
    val oblik = RoundedCornerShape(6.dp)
    Box(
        modifier = Modifier
            .clip(oblik)
            .background(Color(0xCC2A1408))
            .border(1.5.dp, Zlato, oblik)
            .padding(horizontal = (9 * f).dp, vertical = (3 * f).dp)
    ) {
        Text("⚔️ DVODOJ", color = Zlato, fontWeight = FontWeight.Bold, fontSize = (12 * f).sp, letterSpacing = (1.2f * f).sp)
    }
}

/** Zajednička podloga za početni ekran / lobby: 3D studio + staklena kartica (portret) ili studio lijevo + panel desno. */
@Composable
private fun DvobojPodloga(
    f: Float,
    stanje3d: Stanje3D,
    desnaTezina: Float = 0.54f,
    sadrzaj: @Composable () -> Unit
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val portret = maxWidth < maxHeight
        val visinaEkrana = maxHeight
        if (portret) {
            Studio3D(stanje = stanje3d, modifier = Modifier.fillMaxSize())
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(
                        0f to Color(0x22070B18),
                        0.28f to Color(0x8C070B18),
                        0.46f to Color(0xE6070B18),
                        0.60f to Color(0xFF070B18),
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
                    OznakaDvoboj(f)
                }
                Spacer(Modifier.height(visinaEkrana * 0.36f))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape((20 * f).dp))
                        .background(Color(0xD90B1534))
                        .border(1.dp, Color(0xFF2E4F9E), RoundedCornerShape((20 * f).dp))
                        .padding((14 * f).dp)
                ) {
                    sadrzaj()
                }
                Spacer(Modifier.height((10 * f).dp))
            }
        } else {
            Row(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                Box(Modifier.weight(1f - desnaTezina).fillMaxHeight()) {
                    Studio3D(stanje = stanje3d.copy(centrirano = true), modifier = Modifier.fillMaxSize())
                    Row(
                        modifier = Modifier.align(Alignment.TopStart).fillMaxWidth().padding((12 * f).dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        PotjeraLogo(0.72f * f)
                        Spacer(Modifier.weight(1f))
                        OznakaDvoboj(f)
                    }
                }
                Column(
                    modifier = Modifier
                        .weight(desnaTezina)
                        .fillMaxHeight()
                        .background(Color(0xF20B1534))
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = (16 * f).dp, vertical = (12 * f).dp)
                ) {
                    sadrzaj()
                }
            }
        }
    }
}

// ============================================================
//  POČETNI EKRAN (lokalni dvoboj)
// ============================================================
@Composable
private fun DvobojPocetak(st: DvobojStanje, tv: Boolean, onNazad: () -> Unit) {
    val f = if (tv) 1.35f else 1f
    val frIgraj = remember { FocusRequester() }
    LaunchedEffect(st.ucitano) {
        if (tv && st.ucitano) {
            delay(80)
            try { frIgraj.requestFocus() } catch (_: Exception) { }
        }
    }
    val stanje3d = Stanje3D(
        nacin = Nacin3D.EKRAN,
        naslov = "DVODOJ — BEZ LOVCA",
        iznos = "${st.lokalnoBroj} IGRAČA",
        pod = "Igrač protiv igrača  ·  2–4"
    )
    DvobojPodloga(f = f, stanje3d = stanje3d) {
        DvobojPostavke(st, f, frIgraj, onNazad)
    }
}

@Composable
private fun DvobojPostavke(st: DvobojStanje, f: Float, frIgraj: FocusRequester, onNazad: () -> Unit) {
    Text("⚔️ DVODOJ — IGRAČ PROTIV IGRAČA", color = Tekst, fontWeight = FontWeight.Black, fontSize = (20 * f).sp, letterSpacing = (0.4f * f).sp)
    Spacer(Modifier.height((4 * f).dp))
    Text(
        "Dva do četiri igrača odgovaraju na ISTO pitanje u isto vrijeme — bez Lovca. Svaki točan odgovor pomiče tvoj token za 1 polje na ploči (0–30). " +
            "Igra ima 30 pitanja — nakon 30. pitanja pobjeđuje igrač s najviše točnih odgovora. Ploča i veliki ekran stalno pokazuju ko je u vodstvu.",
        color = Prigusen, fontSize = (13.5f * f).sp, lineHeight = (17.5f * f).sp
    )
    Spacer(Modifier.height((6 * f).dp))
    Text(
        "30 pitanja po igri  ·  20 sekundi za prvi odgovor  ·  kad prvi odgovori, ostali imaju još 5 sekundi  ·  netočno = ostaješ na istom polju",
        color = PlavaSvijetla, fontSize = (12f * f).sp, lineHeight = (15f * f).sp
    )
    Spacer(Modifier.height((8 * f).dp))

    // Broj igrača za lokalni dvoboj na ovom ekranu
    Text("Lokalno na ovom ekranu — broj igrača:", color = Tekst, fontSize = (13f * f).sp, fontWeight = FontWeight.Bold)
    Spacer(Modifier.height((5 * f).dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy((8 * f).dp)) {
        for (n in 2..DvobojStanje.MAX_IGRACA) {
            val odabran = st.lokalnoBroj == n
            Gumb(
                tekst = "$n",
                onClick = { st.lokalnoBroj = n },
                modifier = Modifier.weight(1f),
                pozadina = if (odabran) Zlato else Color(0xB30E1F52),
                okvir = if (odabran) Color(0xFFFFE08A) else Color(0xFF3456A8),
                bojaTeksta = if (odabran) Tamno else Tekst,
                velicina = (16 * f).sp, paddingV = (8 * f).dp, paddingH = (4 * f).dp
            )
        }
    }
    Spacer(Modifier.height((8 * f).dp))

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
    Spacer(Modifier.height((6 * f).dp))

    val spreman = st.ucitano && st.greska == null
    val tekstGumba = when {
        st.greska != null -> "Greška: ${st.greska}"
        !st.ucitano -> "Učitavanje pitanja…"
        else -> "⚔️ IGRAJ DVODOJ (${st.lokalnoBroj} igrača)"
    }
    Gumb(
        tekst = tekstGumba,
        onClick = { st.pokreniLokalno() },
        modifier = Modifier.fillMaxWidth().focusRequester(frIgraj),
        pozadina = Zlato, okvir = Color(0xFFFFE08A), bojaTeksta = Tamno,
        velicina = (19 * f).sp, paddingV = (13 * f).dp,
        omogucen = spreman
    )
    Spacer(Modifier.height((8 * f).dp))
    Gumb(
        tekst = "📺 TV DVODOJ — igrači se spajaju mobitelima",
        onClick = { st.pokreniTvHost() },
        modifier = Modifier.fillMaxWidth(),
        pozadina = Color(0xFF1B3EA8), okvir = Color(0xFF7FA8FF), bojaTeksta = Tekst,
        velicina = (15 * f).sp, paddingV = (12 * f).dp, paddingH = (8 * f).dp,
        omogucen = spreman
    )
    Spacer(Modifier.height((4 * f).dp))
    Text(
        "TV prikaže adresu, a svaki igrač se mobitelom (ista Wi-Fi) pridruži i odgovara na svom ekranu.",
        color = Prigusen, fontSize = (11.5f * f).sp, lineHeight = (14.5f * f).sp
    )
    Spacer(Modifier.height((8 * f).dp))
    Gumb(
        tekst = "🏠 Glavna stranica",
        onClick = onNazad,
        modifier = Modifier.fillMaxWidth(),
        pozadina = Color(0xB30E1F52), okvir = Color(0xFF3456A8), bojaTeksta = Tekst,
        velicina = (14 * f).sp, paddingV = (9 * f).dp
    )
}

// ============================================================
//  TV LOBBY (igrači se spajaju mobitelima)
// ============================================================
@Composable
private fun DvobojLobby(st: DvobojStanje, tv: Boolean, onNazad: () -> Unit) {
    val f = if (tv) 1.35f else 1f
    val frPocni = remember { FocusRequester() }
    LaunchedEffect(st.igraci.size, st.serverUrl) {
        if (tv && st.igraci.size >= 2 && st.serverUrl != null) {
            delay(80)
            try { frPocni.requestFocus() } catch (_: Exception) { }
        }
    }
    val url = st.serverUrl
    val stanje3d = Stanje3D(
        nacin = Nacin3D.EKRAN,
        naslov = "DVODOJ — TV DOMAĆIN",
        iznos = when {
            url != null -> url
            st.serverGreska != null -> "GRESKA"
            else -> "SPAJANJE…"
        },
        pod = if (url != null) "Skeniraj QR kod  ·  ili otvori adresu na mobitelu" else "Pokrećem poslužitelj…"
    )
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val portret = maxWidth < maxHeight
        val visinaEkrana = maxHeight
        if (portret) {
            Studio3D(stanje = stanje3d, modifier = Modifier.fillMaxSize())
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(
                        0f to Color(0x22070B18),
                        0.28f to Color(0x8C070B18),
                        0.46f to Color(0xE6070B18),
                        0.60f to Color(0xFF070B18),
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
                    OznakaDvoboj(f)
                }
                Spacer(Modifier.height(visinaEkrana * 0.34f))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape((20 * f).dp))
                        .background(Color(0xD90B1534))
                        .border(1.dp, Color(0xFF2E4F9E), RoundedCornerShape((20 * f).dp))
                        .padding((14 * f).dp)
                ) {
                    LobbySadrzaj(st, f, frPocni, onNazad, url, saQr = true)
                }
                Spacer(Modifier.height((10 * f).dp))
            }
        } else {
            Row(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                Box(Modifier.weight(0.42f).fillMaxHeight()) {
                    Studio3D(stanje = stanje3d.copy(centrirano = true), modifier = Modifier.fillMaxSize())
                    Row(
                        modifier = Modifier.align(Alignment.TopStart).fillMaxWidth().padding((12 * f).dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        PotjeraLogo(0.72f * f)
                        Spacer(Modifier.weight(1f))
                        OznakaDvoboj(f)
                    }
                    // QR kod za spajanje mobitelom — preko donjeg lijevog dijela studija
                    if (url != null) {
                        Column(
                            modifier = Modifier.align(Alignment.BottomStart).padding((14 * f).dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            QrKod(tekst = url, velicina = (118 * f).dp)
                            Spacer(Modifier.height((5 * f).dp))
                            val oblikQr = RoundedCornerShape(8.dp)
                            Box(
                                modifier = Modifier
                                    .clip(oblikQr)
                                    .background(Color(0xE60A1534))
                                    .border(1.dp, Zlato, oblikQr)
                                    .padding(horizontal = (9 * f).dp, vertical = (3 * f).dp)
                            ) {
                                Text("📷 SKENIRAJ ZA ULAZ", color = Zlato, fontWeight = FontWeight.Black, fontSize = (11.5f * f).sp)
                            }
                        }
                    }
                }
                Column(
                    modifier = Modifier
                        .weight(0.58f)
                        .fillMaxHeight()
                        .background(Color(0xF20B1534))
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = (16 * f).dp, vertical = (10 * f).dp)
                ) {
                    LobbySadrzaj(st, f, frPocni, onNazad, url, saQr = false)
                }
            }
        }
    }
}

@Composable
private fun AdresaBox(url: String, f: Float) {
    val oblik = RoundedCornerShape((12 * f).dp)
    Box(
        modifier = Modifier.fillMaxWidth().clip(oblik).background(Color(0xFF0A1A4A))
            .border(2.dp, Zlato, oblik).padding(horizontal = (8 * f).dp, vertical = (8 * f).dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            url, color = Zlato, fontWeight = FontWeight.Black,
            fontSize = ((if (url.length > 22) 17f else 22f) * f).sp,
            fontFamily = FontFamily.Monospace, textAlign = TextAlign.Center, lineHeight = (22 * f).sp
        )
    }
}

@Composable
private fun LobbySadrzaj(
    st: DvobojStanje, f: Float, frPocni: FocusRequester, onNazad: () -> Unit, url: String?, saQr: Boolean
) {
    Text("📺 TV DVODOJ — SPOJI SE MOBITELOM", color = Tekst, fontWeight = FontWeight.Black, fontSize = (19 * f).sp, letterSpacing = (0.3f * f).sp)
    Spacer(Modifier.height((4 * f).dp))
    if (url != null) {
        if (saQr) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                QrKod(tekst = url, velicina = (114 * f).dp)
                Spacer(Modifier.width((12 * f).dp))
                Column(Modifier.weight(1f)) {
                    Text("📷 Skeniraj QR kod mobitelom", color = Zlato, fontWeight = FontWeight.Bold, fontSize = (13f * f).sp)
                    Spacer(Modifier.height((3 * f).dp))
                    Text("ili otvori u browseru (ista Wi-Fi mreža):", color = Prigusen, fontSize = (12f * f).sp, lineHeight = (15f * f).sp)
                    Spacer(Modifier.height((5 * f).dp))
                    AdresaBox(url, f)
                }
            }
        } else {
            Text(
                "📷 Skeniraj QR kod na TV-u ili otvori u browseru na mobitelu (ista Wi-Fi mreža):",
                color = Prigusen, fontSize = (12.5f * f).sp, lineHeight = (15.5f * f).sp
            )
            Spacer(Modifier.height((5 * f).dp))
            AdresaBox(url, f)
        }
    } else {
        val oblikUrl = RoundedCornerShape((14 * f).dp)
        Box(
            modifier = Modifier.fillMaxWidth().clip(oblikUrl).background(Color(0xCC0E1B4A))
                .border(2.dp, Color(0xFF3456A8), oblikUrl).padding(horizontal = (12 * f).dp, vertical = (12 * f).dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = st.serverGreska ?: "Pokrećem poslužitelj…",
                color = if (st.serverGreska != null) CrvenaT else Prigusen,
                fontWeight = FontWeight.Black, fontSize = (18 * f).sp, textAlign = TextAlign.Center
            )
        }
    }
    Spacer(Modifier.height((6 * f).dp))
    Text(
        "2–4 igrača  ·  bez Lovca  ·  30 pitanja  ·  svi odgovaraju na isto pitanje  ·  prvi odgovor → ostali imaju 5 s",
        color = PlavaSvijetla, fontSize = (12f * f).sp, lineHeight = (15f * f).sp
    )
    Spacer(Modifier.height((8 * f).dp))

    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("IGRAČI U IGRI", color = Tekst, fontWeight = FontWeight.Black, fontSize = (13.5f * f).sp, letterSpacing = (0.8f * f).sp)
        Spacer(Modifier.weight(1f))
        Text(
            "${st.igraci.size} / ${DvobojStanje.MAX_IGRACA}",
            color = if (st.igraci.size >= 2) ZelenaT else Prigusen,
            fontWeight = FontWeight.Black, fontSize = (14 * f).sp
        )
    }
    Spacer(Modifier.height((5 * f).dp))
    if (st.igraci.isEmpty()) {
        val oblik = RoundedCornerShape((12 * f).dp)
        Box(
            modifier = Modifier.fillMaxWidth().clip(oblik).background(Color(0x660E1B4A))
                .border(1.dp, Color(0xFF263F7A), oblik).padding((12 * f).dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                "Još se nitko nije pridružio…\nSkeniraj QR kod ili otvori adresu na mobitelu i upiši ime.",
                color = Prigusen, fontSize = (13 * f).sp, textAlign = TextAlign.Center, lineHeight = (17 * f).sp
            )
        }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy((5 * f).dp)) {
            for (i in st.igraci.indices) RedIgrraca(st, i, f, uklonji = true)
        }
    }
    Spacer(Modifier.height((8 * f).dp))

    val mozePoceti = st.igraci.size >= 2 && st.ucitano && st.greska == null
    Gumb(
        tekst = if (mozePoceti) "▶ POČNI DVODOJ" else "ČEKAMO IGRAČE (${st.igraci.size}/2)…",
        onClick = { st.novaIgra() },
        modifier = Modifier.fillMaxWidth().focusRequester(frPocni),
        pozadina = Zlato, okvir = Color(0xFFFFE08A), bojaTeksta = Tamno,
        velicina = (19 * f).sp, paddingV = (11 * f).dp,
        omogucen = mozePoceti
    )
    if (st.greska != null) {
        Spacer(Modifier.height((4 * f).dp))
        Text(st.greska!!, color = CrvenaT, fontSize = (12.5f * f).sp, fontWeight = FontWeight.Bold)
    } else if (!st.ucitano) {
        Spacer(Modifier.height((4 * f).dp))
        Text("Učitavanje pitanja…", color = Prigusen, fontSize = (12.5f * f).sp)
    }
    Spacer(Modifier.height((6 * f).dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy((8 * f).dp)) {
        Gumb(
            tekst = "🧹 Očisti igrače",
            onClick = { st.ocistiIgrace() },
            modifier = Modifier.weight(1f),
            pozadina = Color(0xB30E1F52), okvir = Color(0xFF3456A8), bojaTeksta = Tekst,
            velicina = (13.5f * f).sp, paddingV = (8 * f).dp, paddingH = (6 * f).dp,
            omogucen = st.igraci.isNotEmpty()
        )
        Gumb(
            tekst = "🏠 Glavna stranica",
            onClick = onNazad,
            modifier = Modifier.weight(1f),
            pozadina = Color(0xB30E1F52), okvir = Color(0xFF3456A8), bojaTeksta = Tekst,
            velicina = (13.5f * f).sp, paddingV = (8 * f).dp, paddingH = (6 * f).dp
        )
    }
}

@Composable
private fun RedIgrraca(st: DvobojStanje, indeks: Int, f: Float, uklonji: Boolean) {
    if (indeks !in st.igraci.indices) return
    val ig = st.igraci[indeks]
    val oblik = RoundedCornerShape((12 * f).dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(oblik)
            .background(if (indeks == 0) Color(0xFF122A6E) else Color(0xCC0E1B4A))
            .border(1.dp, Color(0xFF3456A8), oblik)
            .padding(horizontal = (11 * f).dp, vertical = (5 * f).dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(DvobojStanje.BOJE[indeks % 4], fontSize = (15 * f).sp)
        Spacer(Modifier.width((8 * f).dp))
        Text(
            ig.ime, color = Tekst, fontWeight = FontWeight.Bold, fontSize = (14.5f * f).sp,
            modifier = Modifier.weight(1f), maxLines = 1
        )
        if (uklonji) {
            var inter = remember(indeks) { MutableInteractionSource() }
            Text(
                "✕",
                color = Prigusen, fontWeight = FontWeight.Bold, fontSize = (15 * f).sp,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(interactionSource = inter, indication = null) { st.ukloniIgraca(indeks) }
                    .padding(horizontal = (8 * f).dp, vertical = (2 * f).dp)
            )
        } else {
            Text("spreman ✓", color = ZelenaT, fontSize = (12 * f).sp, fontWeight = FontWeight.Bold)
        }
    }
}

// ============================================================
//  IGRA (3D studio s pločom + HUD)
// ============================================================
@Composable
private fun DvobojIgra(st: DvobojStanje, tv: Boolean) {
    val f = if (tv) 1.35f else 1f
    var sada by remember { mutableLongStateOf(SystemClock.uptimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            sada = SystemClock.uptimeMillis()
            delay(100)
        }
    }
    val aktivanTajmer = st.faza == DvobojStanje.PITANJE && st.timerKraj > 0
    val preostalo: Long = if (aktivanTajmer) ((st.timerKraj - sada + 999) / 1000).coerceAtLeast(0) else -1
    LaunchedEffect(preostalo) { if (preostalo in 1L..5L) Zvukovi.sviraj(Zvukovi.Vrsta.TIK) }
    val petSek = st.faza == DvobojStanje.PITANJE && st.prviOdgovor >= 0
    val timerTekst = if (preostalo < 0) "--:--" else (if (petSek) "⚡ " else "") + vrijemeTekst(preostalo)
    val timerBoja = when {
        preostalo < 0 -> Prigusen
        petSek || st.timerKraj - sada <= 5000 -> Color(0xFFFF6B6B)
        else -> Tekst
    }
    val pobj = st.pobjednik.coerceIn(0, (st.igraci.size - 1).coerceAtLeast(0))
    val naslov3d = when (st.faza) {
        DvobojStanje.KRAJ -> "DVODOJ — KRAJ"
        DvobojStanje.REVEAL -> "DVODOJ — RJEŠENJE"
        else -> if (st.tvHost) "DVODOJ — SVI ODGOVARAJU"
        else "DVODOJ — ODGOVARA: ${st.ime(st.sljedeciIgrace().coerceAtLeast(0))}"
    }
    val pod3d = when (st.faza) {
        DvobojStanje.KRAJ -> "POBJEDNIK: ${st.ime(pobj)}"
        else -> st.vodstvo()
    }
    val stanje3d = Stanje3D(
        nacin = Nacin3D.DVODOJ,
        naslov = naslov3d,
        iznos = st.iznos3d(),
        pod = pod3d,
        pozicije = st.igraci.map { it.polje },
        ciljPloca = DvobojStanje.CILJ
    )

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val portret = maxWidth < maxHeight
        val visinaEkrana = maxHeight

        // 1) 3D studio: ploča 0..7 sa svim tokenima (🟢 🔴 🟡 🟣), voditelj i veliki ekran
        // Landscape: studio zauzima lijevih 58 % ekrana (desno je HUD panel) pa se cijela ploča vidi.
        if (portret) Studio3D(stanje = stanje3d, modifier = Modifier.fillMaxSize())
        else Box(Modifier.fillMaxWidth(0.58f).fillMaxHeight()) {
            Studio3D(stanje = stanje3d.copy(centrirano = true, blize = true), modifier = Modifier.fillMaxSize())
        }

        // 2) HUD s pitanjem / odgovorima
        if (portret) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            0.12f to Color(0xD9070B18),
                            0.26f to Color(0xF5070B18),
                            1f to Color(0xFF070B18)
                        )
                    )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = visinaEkrana * 0.56f)
                        .verticalScroll(rememberScrollState())
                        .windowInsetsPadding(WindowInsets.safeDrawing)
                        .padding(start = (14 * f).dp, end = (14 * f).dp, top = (28 * f).dp, bottom = (10 * f).dp)
                ) {
                    DvobojHud(st, f)
                }
            }
        } else {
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
                    .padding(start = (30 * f).dp, end = (16 * f).dp, top = (40 * f).dp, bottom = (10 * f).dp)
            ) {
                DvobojHud(st, f * 0.90f)
            }
        }

        // 3) Gornji HUD (iznad svega): logo • DVODOJ • zvuk • timer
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
            val oblik = RoundedCornerShape(50)
            Box(
                modifier = Modifier
                    .clip(oblik)
                    .background(Color(0xB32A1408))
                    .border(1.dp, Zlato, oblik)
                    .padding(horizontal = (10 * f).dp, vertical = (4 * f).dp)
            ) {
                Text(
                    if (st.tvHost) "⚔️ DVODOJ · TV" else "⚔️ DVODOJ · BEZ LOVCA",
                    color = Zlato, fontWeight = FontWeight.Bold,
                    fontSize = (11.5f * f).sp, letterSpacing = (0.6f * f).sp, maxLines = 1
                )
            }
            Spacer(Modifier.weight(1f))
            Gumb(
                tekst = if (st.citaj) "🔊" else "🔇",
                onClick = { st.citaj = !st.citaj; if (!st.citaj) st.prekiniGovor() },
                paddingV = (6 * f).dp, paddingH = (9 * f).dp,
                pozadina = Color(0xCC0A1438), okvir = Color(0xFF7FA8FF), bojaTeksta = Tekst,
                velicina = (15 * f).sp
            )
            Spacer(Modifier.width((8 * f).dp))
            TimerKutija(timerTekst, timerBoja, f)
        }
    }
}

@Composable
private fun DvobojHud(st: DvobojStanje, f: Float) {
    // Status (točno / netočno / isteklo)
    if (st.status.isNotEmpty()) {
        Text(
            st.status,
            color = if (st.statusDobro) ZelenaT else CrvenaT,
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

    // Ko je u vodstvu + redni broj pitanja (X / 30)
    val vodi = st.imaVodstvo()
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            (if (vodi) "👑 " else "⚖️ ") + st.vodstvo(),
            color = if (vodi) Zlato else PlavaSvijetla,
            fontWeight = FontWeight.Black,
            fontSize = (15f * f).sp,
            modifier = Modifier.weight(1f)
        )
        if (st.brojPitanja > 0) {
            val oblikP = RoundedCornerShape(50)
            Box(
                modifier = Modifier
                    .padding(start = (6 * f).dp)
                    .clip(oblikP)
                    .background(Color(0xCC0A1438))
                    .border(1.dp, Color(0xFF3456A8), oblikP)
                    .padding(horizontal = (8 * f).dp, vertical = (2 * f).dp)
            ) {
                Text(
                    if (st.brojPitanja <= DvobojStanje.MAX_PITANJA) "PITANJE ${st.brojPitanja} / ${DvobojStanje.MAX_PITANJA}"
                    else "PRODUŽETAK ${st.brojPitanja - DvobojStanje.MAX_PITANJA}",
                    color = if (st.brojPitanja > DvobojStanje.MAX_PITANJA) Color(0xFFFFC46B) else PlavaSvijetla,
                    fontWeight = FontWeight.Black, fontSize = (11.5f * f).sp, maxLines = 1
                )
            }
        }
    }
    Spacer(Modifier.height((5 * f).dp))

    // Traka igrača (2–4): polje na ploči + tko je na redu
    val n = st.igraci.size
    val redovi: List<List<Int>> = if (n <= 2) listOf((0 until n).toList()) else (0 until n).toList().chunked(2)
    Column(verticalArrangement = Arrangement.spacedBy((6 * f).dp)) {
        for (red in redovi) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy((8 * f).dp)) {
                for (i in red) {
                    val odg = st.odgovor(i)
                    val naPotezu = st.faza == DvobojStanje.PITANJE &&
                        (if (st.tvHost) st.prviOdgovor == i else st.sljedeciIgrace() == i)
                    val odgovorio = st.faza == DvobojStanje.PITANJE && odg >= 0
                    val poz = when {
                        naPotezu -> Color(0xFF1B3EA8)
                        odgovorio -> Color(0xFF12452D)
                        else -> Color(0xCC0E1B4A)
                    }
                    val okvirBoja = when {
                        naPotezu -> Zlato
                        odgovorio -> Zelena
                        else -> Color(0xFF3456A8)
                    }
                    val imeBoja = when {
                        naPotezu -> Zlato
                        odgovorio -> ZelenaT
                        else -> Tekst
                    }
                    val podTekst = when (st.faza) {
                        DvobojStanje.PITANJE -> when {
                            st.tvHost && st.prviOdgovor == i -> "⚡ prvi ✓  ·  ${poljeTekst(st.polje(i))}"
                            odg >= 0 -> "✓ odgovorio  ·  ${poljeTekst(st.polje(i))}"
                            st.tvHost -> "…  ·  ${poljeTekst(st.polje(i))}"
                            naPotezu -> "odgovara sada  ·  ${poljeTekst(st.polje(i))}"
                            else -> "čeka  ·  ${poljeTekst(st.polje(i))}"
                        }
                        DvobojStanje.REVEAL -> {
                            val p = st.pit
                            val oznaka = when {
                                p == null -> ""
                                odg == p.a -> "✅ +1"
                                odg < 0 -> "⌛"
                                else -> "❌"
                            }
                            "$oznaka  ·  ${poljeTekst(st.polje(i))}"
                        }
                        else -> poljeTekst(st.polje(i))
                    }
                    val oblik = RoundedCornerShape((12 * f).dp)
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(oblik)
                            .background(poz)
                            .border(if (naPotezu) 2.dp else 1.dp, okvirBoja, oblik)
                            .padding(horizontal = (10 * f).dp, vertical = (6 * f).dp)
                    ) {
                        Text(
                            DvobojStanje.BOJE[i % 4] + " " + st.ime(i),
                            color = imeBoja,
                            fontWeight = FontWeight.Bold, fontSize = (13f * f).sp, maxLines = 1
                        )
                        Text(
                            podTekst,
                            color = if (naPotezu || odgovorio) Tekst else Prigusen,
                            fontSize = (12f * f).sp, maxLines = 1
                        )
                    }
                }
                // ako je red neparan (3 igrača), zadnje mjesto ostaje prazno radi poravnanja
                if (red.size == 1 && n > 2) Spacer(Modifier.weight(1f))
            }
        }
    }
    Spacer(Modifier.height((8 * f).dp))

    // Pitanje i odgovori (svi odgovaraju na ISTO pitanje; prvi odgovor pokreće 5 s za ostale)
    if (st.faza == DvobojStanje.PITANJE || st.faza == DvobojStanje.REVEAL) {
        val petSek = st.faza == DvobojStanje.PITANJE && st.prviOdgovor >= 0
        val uputa = when {
            st.faza == DvobojStanje.REVEAL -> "🔎 Rješenje"
            st.tvHost && petSek -> "⚡ ${st.ime(st.prviOdgovor)} je prvi odgovorio — ostali imaju još 5 sekundi!"
            st.tvHost -> "📱 Odgovorite na mobitelu — svi na isto pitanje"
            petSek -> "⚡ ${st.ime(st.prviOdgovor)} je prvi odgovorio — ostali imaju još 5 sekundi!"
            else -> "🖐 Sada odgovara: ${st.ime(st.sljedeciIgrace().coerceAtLeast(0))} — odaberi A, B ili C"
        }
        Text(
            uputa,
            color = if (petSek) Color(0xFFFFC46B) else PlavaSvijetla,
            fontWeight = FontWeight.Bold, fontSize = (12.5f * f).sp, lineHeight = (15f * f).sp
        )
        Spacer(Modifier.height((3 * f).dp))
        st.pit?.let { p ->
            Text(
                p.q,
                color = Tekst, fontWeight = FontWeight.Bold, fontSize = (17.5f * f).sp, lineHeight = (21.5f * f).sp
            )
        }
        Spacer(Modifier.height((8 * f).dp))

        val lokalnoMoze = !st.tvHost && st.faza == DvobojStanje.PITANJE && st.sljedeciIgrace() >= 0
        for ((i, o) in st.opcije.withIndex()) {
            val (poz, okv, boja) = when (o.stil) {
                StilOpcije.ODABRANO -> Triple(Odabrano, Zlato, Zlato)
                StilOpcije.TOCNO -> Triple(OkPoz, Zelena, ZelenaT)
                StilOpcije.NETOCNO -> Triple(FailPoz, Crvena, CrvenaT)
                StilOpcije.PRIGUSENO -> Triple(PlavaTamna, Color(0xFF263F7A), Prigusen)
                else -> Triple(Color(0xE612318C), Color(0xFF4F80E8), Tekst)
            }
            Gumb(
                tekst = o.tekst,
                onClick = { st.odaberiLokalno(i) },
                modifier = Modifier.fillMaxWidth().padding(bottom = (6 * f).dp),
                pozadina = poz, okvir = okv, bojaTeksta = boja,
                velicina = (16f * f).sp, paddingV = (9 * f).dp, paddingH = (14 * f).dp,
                omogucen = o.omogucena && lokalnoMoze,
                poravnanje = Alignment.CenterStart
            )
        }
    }

    // Donji red: Preskoči (lokalno, dok traje pitanje) + Prekini / Natrag u lobby
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy((8 * f).dp)) {
        if (!st.tvHost && st.faza == DvobojStanje.PITANJE) {
            Gumb(
                tekst = "⏭ Preskoči",
                onClick = { st.preskoci() },
                modifier = Modifier.weight(1f),
                pozadina = Color(0xB30E1F52), okvir = Color(0xFF3456A8), bojaTeksta = Tekst,
                velicina = (13.5f * f).sp, paddingV = (9 * f).dp, paddingH = (6 * f).dp
            )
        }
        Gumb(
            tekst = if (st.tvHost) "🏠 Natrag u lobby" else "🏠 Prekini igru",
            onClick = { st.promijeniPostavke() },
            modifier = Modifier.weight(1f),
            pozadina = Color(0x800E1F52), okvir = Color(0xFF2E4F9E), bojaTeksta = Prigusen,
            velicina = (13.5f * f).sp, paddingV = (9 * f).dp, paddingH = (6 * f).dp
        )
    }
}

// ============================================================
//  KRAJ (3D ploča s konačnim rezultatom + pobjednik)
// ============================================================
@Composable
private fun DvobojKraj(st: DvobojStanje, tv: Boolean, onNazad: () -> Unit) {
    val f = if (tv) 1.35f else 1f
    val fr = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        if (tv) {
            delay(80)
            try { fr.requestFocus() } catch (_: Exception) { }
        }
    }
    val pobj = st.pobjednik.coerceIn(0, (st.igraci.size - 1).coerceAtLeast(0))
    val stanje3d = Stanje3D(
        nacin = Nacin3D.DVODOJ,
        naslov = "DVODOJ — KRAJ",
        iznos = st.iznos3d(),
        pod = "POBJEDNIK: ${st.ime(pobj)}",
        pozicije = st.igraci.map { it.polje },
        ciljPloca = DvobojStanje.CILJ
    )
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val portret = maxWidth < maxHeight
        val visinaEkrana = maxHeight
        if (portret) Studio3D(stanje = stanje3d, modifier = Modifier.fillMaxSize())
        else Box(Modifier.fillMaxWidth(0.56f).fillMaxHeight()) {
            Studio3D(stanje = stanje3d.copy(centrirano = true, blize = true), modifier = Modifier.fillMaxSize())
        }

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
                    .then(if (portret) Modifier.fillMaxWidth().heightIn(max = visinaEkrana * 0.74f) else Modifier.fillMaxWidth().fillMaxHeight())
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
                Text("🏆", fontSize = (44 * f).sp)
                Spacer(Modifier.height((2 * f).dp))
                Text(
                    "POBJEDNIK: ${st.ime(pobj)}",
                    color = Zlato, fontWeight = FontWeight.Black, fontSize = (25 * f).sp, textAlign = TextAlign.Center
                )
                Spacer(Modifier.height((4 * f).dp))
                Text(
                    st.igraci.joinToString("  vs  ") { it.ime } + "   " + st.iznos3d(),
                    color = Tekst, fontWeight = FontWeight.Bold, fontSize = (15 * f).sp, textAlign = TextAlign.Center
                )
                Spacer(Modifier.height((10 * f).dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape((14 * f).dp))
                        .background(Color(0xD90B1534))
                        .border(1.dp, Color(0xFF2E4F9E), RoundedCornerShape((14 * f).dp))
                        .padding((14 * f).dp)
                ) {
                    for (i in st.igraci.indices) {
                        val pobjednikJe = i == pobj
                        Text(
                            DvobojStanje.BOJE[i % 4] + " " + st.ime(i) + "  —  " + poljeTekst(st.polje(i)),
                            color = if (pobjednikJe) Zlato else Tekst,
                            fontWeight = FontWeight.Bold, fontSize = (15 * f).sp
                        )
                        Spacer(Modifier.height((2 * f).dp))
                        Text(
                            "Točnih odgovora: ${st.tocno(i)} / ${st.pitanja(i)}",
                            color = Prigusen, fontSize = (12.5f * f).sp
                        )
                        if (i != st.igraci.lastIndex) Spacer(Modifier.height((8 * f).dp))
                    }
                }
                Spacer(Modifier.height((14 * f).dp))

                Gumb(
                    tekst = "🔁 IGRAJ PONOVNO",
                    onClick = { st.novaIgra() },
                    modifier = Modifier.fillMaxWidth().focusRequester(fr),
                    pozadina = Zlato, okvir = Color(0xFFFFE08A), bojaTeksta = Tamno,
                    velicina = (19 * f).sp, paddingV = (14 * f).dp
                )
                Spacer(Modifier.height((8 * f).dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy((8 * f).dp)) {
                    Gumb(
                        tekst = if (st.tvHost) "👥 Lobby" else "⚙️ Promijeni postavke",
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
