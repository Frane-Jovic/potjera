package hr.potjera.solo;

import java.util.Locale;
import java.util.Random;

/**
 * SOLO POTJERA — cijela logika igre jednog igrača protiv AI Lovca (bez Android ovisnosti).
 *
 * Tijek (kao u showu):
 *   1) POJEDINAČNA IGRA — 60 s (brzo 30 s), A/B/C, svaki točan = 500 €
 *   2) PONUDA LOVCA — niža (4 koraka) / osvojeni iznos (3) / viša (2)
 *   3) PLOČA POTJERE — isto pitanje za tebe i Lovca; tko prvi odgovori, drugi ima 5 s;
 *      točan = +1 polje; izlaz je polje 7; ako Lovac dođe do tvog polja (ili pređe) — uhvaćen si
 *   4) ZAVRŠNA POTJERA — ti 120 s (koraci = 1 + točni), zatim Lovac 120 s juri do tvog broja koraka;
 *      na njegov promašaj imaš 5 s za odgovor i Lovcu se oduzima 1 korak (sat tada stoji).
 *
 * Upravljanje vremenom ide preko sučelja Sat (na Androidu Handler, u testu virtualni sat),
 * a prikaz preko sučelja Pozornica. Cijela igra se vrti u jednom "tick" loopu (svakih 50 ms).
 */
public class SoloIgra {
    // faze
    public static final int POCETAK = 0, POJED = 1, PONUDA = 2, PLOCA_PITANJA = 3, PLOCA_REVEAL = 4,
            PLOCA_ISHOD = 5, EKIPA = 6, EKIPA_ISHOD = 7, LOVAC_PITANJE = 8, LOVAC_PUSHBACK = 9,
            LOVAC_REVEAL = 10, KRAJ = 11;

    public static final int NEMA = -2;          // igrač/lovac još nije odgovorio
    public static final int CILJ = 7;           // izlaz s ploče
    public static final int POENI = 500;        // € po točnom odgovoru
    public static final int[] PREDNOST = {4, 3, 2};   // niza, srednja, visa
    public static final String[] IZBOR_NAZIV = {"niža ponuda", "osvojeni iznos", "viša ponuda"};
    public static final String[] L = {"A", "B", "C"};

    // AI Lovac: vjerojatnost točnog odgovora i raspon kašnjenja (ms)
    public static final int[] TEZ_PROC = {45, 60, 75, 90};
    public static final long[][] TEZ_OD = {{4000, 9000}, {3000, 8000}, {2500, 6500}, {1500, 4500}};
    public static final int[] FIN_PROC = {50, 64, 78, 90};
    public static final long[][] FIN_OD = {{3200, 5600}, {2400, 4800}, {2000, 4000}, {1600, 3400}};
    public static final String[] TEZ_NAZIV = {"Lagani", "Normalni", "Teški", "Legendarni"};

    // vremenske konstante (ms)
    public static final long SEK_PLOCA_5 = 5000, SEK_PLOCA_PRVI = 30000, SEK_PUSHBACK = 5000,
            SEK_REVEAL = 2000, SEK_REVEAL_LOVAC = 900, SEK_REVEAL_PUSH = 1400, SEK_ISHOD = 1800,
            SEK_UVOD_LOVCA = 1600, TIK = 50;

    public interface Sat { long sada(); void odgodi(Runnable r, long ms); }

    public interface Pozornica {
        void prikaziPitanje(Pitanja.Pit pit, String pod);
        void oznaciOdabrano(int i);                         // igrač je kliknuo opciju i (čeka ishod)
        void oznaciOpcije(Pitanja.Pit pit, int igOdg, int tocan, int lovOdg);   // otkrivanje (sve zaključano)
        void opcijeZaPushback(Pitanja.Pit pit, int lovOdg);  // uključi opcije, označi lovčev promašaj
        void opcijeZakljucaj();                             // zaključaj opcije (Lovac razmišlja)
        void status(String tekst, boolean dobro);
        void timer(long krajMs, boolean sakrijNaNulu);      // 0 = nema timera (vrijeme po Sat.sada())
        void ploca(int igPoz, int lovPoz);                  // ploča 0..7
        void lovac(int lovPoz, int koraci);                 // završna potjera: Lovac juri do koraka
        void ponuda(int zarada, int niza, int srednja, int visa, int tocnih);
        void ponudaOdabrana(int izbor, int ulog, int prednost);
        void gotovo(boolean pobjeda, int iznos, String pod, String statistika);
        void govori(String tekst);                          // čitanje naglas (ako je uključeno)
        void zaustaviGovor();
    }

    final Pitanja.Bazen bazen;
    final Sat sat;
    final Pozornica poz;
    final Random rnd;

    int tezIdx = 1;          // 0 lagani, 1 normalni, 2 teški, 3 legendarni
    boolean brzo = false;    // tempo: false = 60/120 s, true = 30/60 s
    int faza = POCETAK;
    boolean radi = false, tikZakazan = false;

    // stanje igre
    Pitanja.Pit pit;
    int pojedTocnih; long pojedKraj; boolean cekaOdgovor;
    int ponudaZarada, ponudaNiza, ponudaSrednja, ponudaVisa, ponudaTocnih;
    boolean ponudaCeka; int izbor = -1, ulog, prednost, izborPrednost;
    int plIgPoz, plLovPoz, plRunda, igOdg = NEMA, lovOdg = NEMA, aiOpcija; String prvi; long plocaDeadline, aiVrijeme;
    boolean plocaProsao;
    int ekipaTocnih; long ekipaKraj; boolean ekipaCeka;
    int koraci, finLovPoz, aiOpcijaLovac; long lovKraj, pushKraj, pushStart, aiVrijemeLovac; boolean pushbackAktivna;
    long prelazDo;

    public SoloIgra(Pitanja.Bazen bazen, Sat sat, Pozornica poz, Random rnd) {
        this.bazen = bazen; this.sat = sat; this.poz = poz; this.rnd = rnd;
    }

    // ---------------- postavke / getteri ----------------
    public void postaviTezinu(int i) { if (i >= 0 && i < 4) tezIdx = i; }
    public void postaviTempo(boolean brziTempo) { brzo = brziTempo; }
    public int getTezina() { return tezIdx; }
    public boolean isBrzo() { return brzo; }
    public int getFaza() { return faza; }
    public Pitanja.Pit getPit() { return pit; }
    public int getPojedTocnih() { return pojedTocnih; }
    public int getEkipaTocnih() { return ekipaTocnih; }
    public int getIzbor() { return izbor; }
    public int getUlog() { return ulog; }
    public int getPrednost() { return prednost; }
    public int getKoraci() { return koraci; }
    public int getPlIgPoz() { return plIgPoz; }
    public int getPlLovPoz() { return plLovPoz; }
    public int getFinLovPoz() { return finLovPoz; }
    public boolean isPlocaProsao() { return plocaProsao; }
    public long sekPojed() { return brzo ? 30000L : 60000L; }
    public long sekFinale() { return brzo ? 60000L : 120000L; }

    static String novac(int n) { return String.format(Locale.GERMANY, "%,d", n).replace('.', '.') + " €"; }

    int drugiOdgovor(int a) {
        int r = rnd.nextInt(2);     // 0 ili 1
        return r >= a ? r + 1 : r;
    }

    // ---------------- tik (jedan loop) ----------------
    final Runnable tik = new Runnable() {
        public void run() {
            tikZakazan = false;
            if (!radi) return;
            tick();
            if (radi) zakaziTik();
        }
    };

    void zakaziTik() {
        if (tikZakazan) return;
        tikZakazan = true;
        sat.odgodi(tik, TIK);
    }

    void tick() {
        long now = sat.sada();
        switch (faza) {
            case POJED:
                if (prelazDo > 0) {
                    if (now >= prelazDo) {
                        prelazDo = 0;
                        if (now >= pojedKraj) zavrsiPojed(); else sljedecePojedPitanje();
                    }
                } else if (cekaOdgovor && now >= pojedKraj) {
                    cekaOdgovor = false;
                    zavrsiPojed();
                }
                break;
            case PONUDA:
                if (prelazDo > 0 && now >= prelazDo) { prelazDo = 0; pocniPlocu(); }
                break;
            case PLOCA_PITANJA:
                if (lovOdg == NEMA && now >= aiVrijeme) {
                    lovOdg = aiOpcija;
                    if (prvi == null) {
                        prvi = "lovac";
                        plocaDeadline = now + SEK_PLOCA_5;
                        poz.timer(plocaDeadline, true);
                        poz.status("⚡ Lovac je odgovorio prvi — imaš 5 SEKUNDI!", true);
                    }
                    if (igOdg != NEMA) { zavrsiPlocaRundu(now); return; }
                }
                if (now >= plocaDeadline) {
                    if (igOdg == NEMA) igOdg = -1;
                    if (lovOdg == NEMA) lovOdg = -1;
                    zavrsiPlocaRundu(now);
                }
                break;
            case PLOCA_REVEAL:
                if (now >= prelazDo) {
                    prelazDo = 0;
                    if (plIgPoz >= CILJ) {
                        plocaProsao = true;
                        faza = PLOCA_ISHOD;
                        prelazDo = now + SEK_ISHOD;
                        poz.status("🎉 Prošao/la si ploču! Ideš u završnu potjeru za " + novac(ulog) + ".", true);
                        poz.govori("Prošao si ploču! Ideš u završnu potjeru za " + ulog + " eura.");
                    } else if (plLovPoz >= plIgPoz) {
                        plocaProsao = false;
                        faza = PLOCA_ISHOD;
                        prelazDo = now + SEK_ISHOD;
                        poz.status("😈 Lovac te je uhvatio na ploči (" + plLovPoz + " : " + plIgPoz + ").", false);
                        poz.govori("Lovac te je uhvatio.");
                    } else {
                        sljedecaPlocaRunda();
                    }
                }
                break;
            case PLOCA_ISHOD:
                if (now >= prelazDo) {
                    prelazDo = 0;
                    if (plocaProsao) pocniEkipu();
                    else prikaziKraj(false, 0, "Lovac te je uhvatio na ploči (" + plLovPoz + " : " + plIgPoz + ").");
                }
                break;
            case EKIPA:
                if (prelazDo > 0) {
                    if (now >= prelazDo) {
                        prelazDo = 0;
                        if (now >= ekipaKraj) zavrsiEkipu(); else sljedeceEkipaPitanje();
                    }
                } else if (ekipaCeka && now >= ekipaKraj) {
                    ekipaCeka = false;
                    zavrsiEkipu();
                }
                break;
            case EKIPA_ISHOD:
                if (now >= prelazDo) { prelazDo = 0; zapocniLovca(); }
                break;
            case LOVAC_PITANJE:
                if (now >= aiVrijemeLovac) { lovacOdgovara(now); break; }
                if (now >= lovKraj) zavrsiLovca();
                break;
            case LOVAC_PUSHBACK:
                if (now >= pushKraj) odgovorPushback(-1);
                break;
            case LOVAC_REVEAL:
                if (now >= prelazDo) {
                    prelazDo = 0;
                    if (finLovPoz >= koraci) zavrsiLovca(); else sljedecaRundaFinala();
                }
                break;
            default:
                break;
        }
    }

    // ---------------- upravljanje ----------------
    public void zaustavi() {
        radi = false;
        faza = POCETAK;
        poz.timer(0, false);
        poz.zaustaviGovor();
    }

    public void pokreni() {
        poz.zaustaviGovor();
        radi = true;
        faza = POJED;
        pojedTocnih = 0; pojedKraj = sat.sada() + sekPojed(); prelazDo = 0; cekaOdgovor = false;
        ponudaCeka = false; izbor = -1; ulog = 0; prednost = 0; izborPrednost = 0;
        plIgPoz = 0; plLovPoz = 0; plocaProsao = false; igOdg = NEMA; lovOdg = NEMA; prvi = null;
        ekipaTocnih = 0; koraci = 0; finLovPoz = 0; pushbackAktivna = false;
        poz.timer(pojedKraj, false);
        sljedecePojedPitanje();
        zakaziTik();
    }

    /** Klik na opciju A/B/C (0..2) — engine sam zna u kojoj je fazi. */
    public void odgovor(int i) {
        if (i < 0 || i > 2) return;
        if (faza == POJED) odgovorPojed(i);
        else if (faza == PLOCA_PITANJA) odgovorPloca(i);
        else if (faza == EKIPA) odgovorEkipa(i);
        else if (faza == LOVAC_PUSHBACK) odgovorPushback(i);
    }

    public void preskoci() {
        if (faza != POJED || !cekaOdgovor) return;
        long now = sat.sada();
        if (now >= pojedKraj) { cekaOdgovor = false; zavrsiPojed(); return; }
        cekaOdgovor = false;
        poz.oznaciOpcije(pit, -1, -1, -1);
        poz.status("⏭ Preskočeno", false);
        prelazDo = now + 350;
    }

    public void ponudaIzbor(int k) {
        if (faza != PONUDA || !ponudaCeka || k < 0 || k > 2) return;
        ponudaCeka = false;
        izbor = k;
        ulog = (k == 0) ? ponudaNiza : (k == 1 ? ponudaSrednja : ponudaVisa);
        prednost = PREDNOST[k];
        poz.ponudaOdabrana(k, ulog, prednost);
        prelazDo = sat.sada() + 1200;
    }

    // ---------------- 1) pojedinačna igra ----------------
    void sljedecePojedPitanje() {
        faza = POJED;
        pit = bazen.sljedece();
        if (pit == null) { zavrsiPojed(); return; }
        cekaOdgovor = true; prelazDo = 0;
        poz.prikaziPitanje(pit, "✅ " + pojedTocnih + " točnih  ·  💰 " + novac(pojedTocnih * POENI));
    }

    void odgovorPojed(int i) {
        if (!cekaOdgovor) return;
        long now = sat.sada();
        if (now >= pojedKraj) { cekaOdgovor = false; zavrsiPojed(); return; }
        cekaOdgovor = false;
        boolean tocno = (i == pit.a);
        if (tocno) pojedTocnih++;
        poz.oznaciOpcije(pit, i, pit.a, -1);
        poz.status(tocno ? "✅ Točno! +500 €" : ("❌ Netočno — točno je: " + pit.opts[pit.a]), tocno);
        prelazDo = now + (tocno ? 600 : 1000);
    }

    void zavrsiPojed() {
        if (faza != POJED) return;
        poz.timer(0, false);
        faza = PONUDA;
        ponudaCeka = true; prelazDo = 0; izbor = -1;
        int c = pojedTocnih;
        int zarada = c * POENI;
        int niza = (c / 2) * POENI;
        if (c > 0 && niza >= zarada) niza = Math.max(0, zarada - POENI);
        int visa = (int) Math.ceil(c * 1.6) * POENI;
        if (visa <= zarada) visa = zarada + POENI;
        ponudaZarada = zarada; ponudaNiza = niza; ponudaSrednja = zarada; ponudaVisa = visa; ponudaTocnih = c;
        poz.ponuda(zarada, niza, zarada, visa, c);
        poz.govori("Ponuda lovca. Niža ponuda " + niza + " eura, osvojeni iznos " + zarada + " eura, viša ponuda " + visa + " eura.");
    }

    // ---------------- 3) ploča potjere ----------------
    void pocniPlocu() {
        plIgPoz = prednost; plLovPoz = 0; plRunda = 0; plocaProsao = false;
        sljedecaPlocaRunda();
    }

    void sljedecaPlocaRunda() {
        faza = PLOCA_PITANJA;
        plRunda++;
        pit = bazen.sljedece();
        if (pit == null) { prikaziKraj(false, 0, "Nema više pitanja."); return; }
        long now = sat.sada();
        igOdg = NEMA; lovOdg = NEMA; prvi = null; prelazDo = 0;
        plocaDeadline = now + SEK_PLOCA_PRVI;
        long[] od = TEZ_OD[tezIdx];
        aiVrijeme = now + od[0] + (long) (rnd.nextDouble() * (od[1] - od[0]));
        aiOpcija = (rnd.nextInt(100) < TEZ_PROC[tezIdx]) ? pit.a : drugiOdgovor(pit.a);
        poz.timer(0, false);
        poz.ploca(plIgPoz, plLovPoz);
        poz.prikaziPitanje(pit, "Ti: " + plIgPoz + "  ·  Lovac: " + plLovPoz + "  ·  Izlaz: " + CILJ);
        poz.status("Ti i Lovac odgovarate na isto pitanje — tko prvi odgovori, drugi ima 5 s.", false);
    }

    void odgovorPloca(int i) {
        if (igOdg != NEMA) return;
        long now = sat.sada();
        if (now >= plocaDeadline) return;   // tick će završiti rundu
        igOdg = i;
        poz.oznaciOdabrano(i);
        if (prvi == null) {
            prvi = "igrac";
            plocaDeadline = now + SEK_PLOCA_5;
            poz.timer(plocaDeadline, true);
            poz.status("⚡ Odgovorio/la si prvi/a — Lovac ima 5 s…", true);
        }
        if (lovOdg != NEMA) zavrsiPlocaRundu(now);
    }

    static String opis(int odg, boolean tocno) {
        if (odg <= -1) return "⌛ nije odgovorio/la";
        return tocno ? "✅ točno (+1)" : "❌ netočno";
    }

    void zavrsiPlocaRundu(long now) {
        faza = PLOCA_REVEAL;
        poz.timer(0, false);
        boolean igT = (igOdg == pit.a), lovT = (lovOdg == pit.a);
        if (igT) plIgPoz++;
        if (lovT) plLovPoz++;
        poz.oznaciOpcije(pit, igOdg, pit.a, lovOdg);
        poz.ploca(plIgPoz, plLovPoz);
        poz.status("Točan odgovor: " + L[pit.a] + ". " + pit.opts[pit.a]
                + "\nTi: " + opis(igOdg, igT) + "  ·  Lovac: " + opis(lovOdg, lovT), igT);
        poz.govori("Točan odgovor je " + pit.opts[pit.a] + ".");
        prelazDo = now + SEK_REVEAL;
    }

    // ---------------- 4a) završna potjera — ekipa (ti) ----------------
    void pocniEkipu() {
        faza = EKIPA;
        ekipaTocnih = 0; ekipaCeka = false; prelazDo = 0;
        ekipaKraj = sat.sada() + sekFinale();
        poz.timer(ekipaKraj, false);
        sljedeceEkipaPitanje();
    }

    void sljedeceEkipaPitanje() {
        pit = bazen.sljedece();
        if (pit == null) { zavrsiEkipu(); return; }
        ekipaCeka = true; prelazDo = 0;
        poz.prikaziPitanje(pit, "✅ " + ekipaTocnih + " točnih  ·  Koraci: " + (1 + ekipaTocnih));
    }

    void odgovorEkipa(int i) {
        if (!ekipaCeka) return;
        long now = sat.sada();
        if (now >= ekipaKraj) { ekipaCeka = false; zavrsiEkipu(); return; }
        ekipaCeka = false;
        boolean tocno = (i == pit.a);
        if (tocno) ekipaTocnih++;
        poz.oznaciOpcije(pit, i, pit.a, -1);
        poz.status(tocno ? "✅ Točno!" : ("❌ Netočno — točno je: " + pit.opts[pit.a]), tocno);
        prelazDo = now + (tocno ? 450 : 800);
    }

    void zavrsiEkipu() {
        if (faza != EKIPA) return;
        koraci = 1 + ekipaTocnih;
        faza = EKIPA_ISHOD;
        prelazDo = sat.sada() + SEK_UVOD_LOVCA;
        poz.timer(0, false);
        poz.status("Ekipa je skupila " + koraci + " koraka. Kreće Lovac!", true);
        poz.govori("Tvoji koraci: " + koraci + ". Kreće lovac!");
    }

    // ---------------- 4b) završna potjera — Lovac ----------------
    void zapocniLovca() {
        finLovPoz = 0;
        long now = sat.sada();
        lovKraj = now + sekFinale();
        poz.lovac(0, koraci);
        poz.timer(lovKraj, false);
        sljedecaRundaFinala();
    }

    void sljedecaRundaFinala() {
        faza = LOVAC_PITANJE;
        pit = bazen.sljedece();
        if (pit == null) { zavrsiLovca(); return; }
        long now = sat.sada();
        long[] od = FIN_OD[tezIdx];
        aiVrijemeLovac = now + od[0] + (long) (rnd.nextDouble() * (od[1] - od[0]));
        aiOpcijaLovac = (rnd.nextInt(100) < FIN_PROC[tezIdx]) ? pit.a : drugiOdgovor(pit.a);
        pushbackAktivna = false;
        poz.timer(lovKraj, false);
        poz.lovac(finLovPoz, koraci);
        poz.prikaziPitanje(pit, "LOVAC " + finLovPoz + " / " + koraci + "  ·  tvoji koraci: " + koraci);
        poz.opcijeZakljucaj();
        poz.status("😈 Lovac razmišlja…", false);
    }

    void lovacOdgovara(long now) {
        if (aiOpcijaLovac == pit.a) {
            finLovPoz++;
            faza = LOVAC_REVEAL;
            prelazDo = now + SEK_REVEAL_LOVAC;
            poz.oznaciOpcije(pit, -1, pit.a, aiOpcijaLovac);
            poz.lovac(finLovPoz, koraci);
            poz.status("✅ Lovac je točno odgovorio (+1)  →  LOVAC " + finLovPoz + " / " + koraci, false);
        } else {
            faza = LOVAC_PUSHBACK;
            pushbackAktivna = true;
            pushStart = now;
            pushKraj = now + SEK_PUSHBACK;
            poz.opcijeZaPushback(pit, aiOpcijaLovac);
            poz.status("❌ Lovac je promašio!  ⏱ IMAŠ 5 SEKUNDI — odgovori na isto pitanje!", true);
            poz.timer(pushKraj, true);
            poz.govori("Lovac je promašio. Pet sekundi!");
        }
    }

    void odgovorPushback(int i) {
        if (faza != LOVAC_PUSHBACK) return;
        long now = sat.sada();
        pushbackAktivna = false;
        lovKraj += (now - pushStart);   // sat je stajao tijekom pushbacka
        boolean tocno = (i >= 0 && i == pit.a);
        if (tocno) finLovPoz = Math.max(0, finLovPoz - 1);
        faza = LOVAC_REVEAL;
        prelazDo = now + SEK_REVEAL_PUSH;
        poz.oznaciOpcije(pit, i >= 0 ? i : -1, pit.a, aiOpcijaLovac);
        poz.lovac(finLovPoz, koraci);
        if (i < 0) {
            poz.status("⌛ Nisi odgovorio/la u 5 s — Lovac ostaje na " + finLovPoz + " / " + koraci + ". Točno: " + pit.opts[pit.a], false);
        } else if (tocno) {
            poz.status("✅ Točno! Lovcu −1 korak  →  LOVAC " + finLovPoz + " / " + koraci, true);
            poz.govori("Točno! Lovcu se oduzima korak.");
        } else {
            poz.status("❌ Netočno — Lovac ostaje na " + finLovPoz + " / " + koraci + ". Točno: " + pit.opts[pit.a], false);
        }
        poz.timer(lovKraj, false);
    }

    void zavrsiLovca() {
        if (faza == KRAJ) return;
        if (finLovPoz >= koraci) prikaziKraj(false, 0, "Lovac je stigao tvojih " + koraci + " koraka u završnoj potjeri.");
        else prikaziKraj(true, ulog, "Lovac nije uspio stići tvojih " + koraci + " koraka — pobijedio/la si Lovca!");
    }

    // ---------------- kraj ----------------
    void prikaziKraj(boolean pobjeda, int iznos, String pod) {
        faza = KRAJ;
        radi = false;
        poz.timer(0, false);
        String stat = "Pojedinačno: " + pojedTocnih + " točnih (" + novac(pojedTocnih * POENI) + ")"
                + "  ·  Ponuda: " + (izbor >= 0 ? IZBOR_NAZIV[izbor] : "-") + " (" + novac(ulog) + ", " + prednost + " koraka)"
                + "  ·  Ploča: " + (plocaProsao ? "prošao/la" : "uhvaćen/a") + " (" + plIgPoz + " : " + plLovPoz + ")";
        if (plocaProsao) stat += "  ·  Finale: " + koraci + " koraka, Lovac " + finLovPoz;
        poz.gotovo(pobjeda, iznos, pod, stat);
        poz.govori(pobjeda ? ("Pobjeda! Osvojio si " + iznos + " eura!") : "Lovac je pobijedio. Više sreće drugi put!");
    }
}
