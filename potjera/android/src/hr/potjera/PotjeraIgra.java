package hr.potjera;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.LinkedBlockingQueue;

/**
 * PRAVILA IGRE "POTJERA" — ista logika kao u server.py, ali u čistoj Javi (za standalone Android app).
 *
 * Faze: lobby -> pojed_pitanja -> pojed_ponuda -> ploca -> ploca_ishod (za svakog natjecatelja)
 *       -> final_priprema -> final_ekipa -> final_lovac -> kraj
 */
public class PotjeraIgra implements Runnable {

    /** Izvor datoteka (na Androidu: assets iz APK-a; na računalu: mapa). */
    public interface Resursi { byte[] citaj(String ime) throws Exception; }

    /** Veza prema jednom klijentu (TV ili mobitel) — poruke se šalju preko reda. */
    public static class Veza {
        public final LinkedBlockingQueue<String> red = new LinkedBlockingQueue<String>();
        public volatile boolean otvorena = true;

        public void posalji(String s) {
            if (!otvorena) return;
            if (red.size() > 300) red.clear();
            red.offer(s);
        }
    }

    public static class Igrac {
        String token;
        String ime;
        String uloga;              // "igrac" | "lovac"
        Veza veza;
        int zarada;                // osvojeno u pojedinačnoj igri (500 po točnom)
        boolean odigrao;
        String ponuda;             // null | "niza" | "srednja" | "visa"
        int ulog;                  // iznos za koji igra ploču / završnu potjeru
        int prednost;              // 4 / 3 / 2 koraka prednosti
        boolean ispao;             // lovac ga uhvatio
        boolean uFinalu;           // prošao ploču
        boolean finalist;          // igra završnu potjeru

        Igrac(String token, String ime, String uloga) {
            this.token = token; this.ime = ime; this.uloga = uloga;
        }
    }

    public static class Pitanje {
        String id, q, a;
        String[] opts;
    }

    // ---------------- konstante ----------------
    public static final int MAX_IGRACA = 4;
    public static final int N_OPCIJA = 3;         // A, B, C
    public static final int POENI_POJED = 500;
    public static final int PLOCA_CILJ = 7;

    // težina -> {vjerojatnost točnog, min kašnjenje, max kašnjenje}
    static final Map<String, double[]> TEZINE = new LinkedHashMap<String, double[]>();
    static final Map<String, double[]> FIN_TEZINE = new LinkedHashMap<String, double[]>();
    static final Map<String, double[]> TEMPA = new LinkedHashMap<String, double[]>();
    static final String KOD_SLOVA = "ABCDEFGHJKLMNPQRSTUVWXYZ";

    static {
        TEZINE.put("lagani", new double[]{0.45, 4.0, 9.0});
        TEZINE.put("normalni", new double[]{0.60, 3.0, 8.0});
        TEZINE.put("teški", new double[]{0.75, 2.5, 6.5});
        TEZINE.put("legendarni", new double[]{0.90, 1.5, 4.5});
        FIN_TEZINE.put("lagani", new double[]{0.50, 3.2, 5.6});
        FIN_TEZINE.put("normalni", new double[]{0.64, 2.4, 4.8});
        FIN_TEZINE.put("teški", new double[]{0.78, 2.0, 4.0});
        FIN_TEZINE.put("legendarni", new double[]{0.90, 1.6, 3.4});
        TEMPA.put("standard", new double[]{60.0, 120.0});
        TEMPA.put("brzo", new double[]{30.0, 60.0});
    }

    // vremenske konstante (sekunde)
    public double SEK_PLOCA_5 = 5.0;             // drugi igrač ima 5 s nakon prvog odgovora
    public double SEK_PLOCA_PRVI = 30.0;         // sigurnosni limit za prvi odgovor
    public double SEK_PUSHBACK = 5.0;            // ekipa u finalu ima 5 s za pushback
    public double SEK_REVEAL = 2.0;              // prikaz ishoda runde na ploči
    public double SEK_REVEAL_LOVAC = 0.9;
    public double SEK_REVEAL_PUSH = 1.4;
    public double SEK_ISHOD = 3.5;
    public double SEK_PONUDA_PAUZA = 1.6;
    public double SEK_PRIJED_FINALA = 4.0;
    public double SEK_BIRANJE_FINALISTE = 45.0;

    // ---------------- podaci ----------------
    final List<Pitanje> svaPitanja;
    final Set<String> iskoristeno = new HashSet<String>();
    final Random rnd = new Random();
    String urlIgrac;
    String kod;

    // ---------------- stanje sobe ----------------
    final LinkedHashMap<String, Igrac> igraci = new LinkedHashMap<String, Igrac>();
    volatile Veza tv;
    volatile String faza = "lobby";
    String tezina = "normalni", tempo = "standard";
    String pobjednik;
    boolean lovacAi = true;
    volatile Thread zadatak;

    final List<String> red = new ArrayList<String>();
    int redIdx = -1;
    String aktivni;

    // 1) pojedinačna igra
    Map<String, Object> pojedPitanje;
    double pojedDeadline;
    int pojedTocnih, pojedRedni;
    String pojedZadnji;
    Integer pojedOdgovor;

    // 2) ponuda
    int ponZarada, ponNiza, ponSrednja, ponVisa, ponTocnih;

    // 3) ploča potjere
    int plocaIgracPoz, plocaLovacPoz, plocaRunda;
    Map<String, Object> plocaPit;
    Integer plocaIgracOdg, plocaLovacOdg;
    String plocaPrvi;
    double plocaDeadline;
    String plocaPotfaza = "pitanja";
    String plocaRezultat;
    String plocaIshod;

    // 4) završna potjera
    final List<String> finalisti = new ArrayList<String>();
    boolean sviUhvaceni;
    volatile String finalistBira;
    final Object evFinalist = new Object();
    int banka, poOsobi;
    Map<String, Object> finPitanje;
    double finEkipaDeadline;
    int finTocnih, finRedni;
    String finZadnji;
    Integer finOdgovor;
    String finOdgovorIme = "";
    int finKoraci, finLovacPoz;
    double finLovacDeadline;
    Map<String, Object> finLovacPit;
    Integer finLovacOdg;
    String finPotfaza = "pitanje";
    double finPushDeadline;
    Integer finPushOdg;
    String finPushIme = "";
    String finRezultat;
    int finRedniLovac;

    public PotjeraIgra(List<Pitanje> pitanja, String urlIgrac) {
        this.svaPitanja = pitanja;
        this.urlIgrac = urlIgrac;
        StringBuilder k = new StringBuilder();
        for (int i = 0; i < 4; i++) k.append(KOD_SLOVA.charAt(rnd.nextInt(KOD_SLOVA.length())));
        this.kod = k.toString();
        // poveznica za mobitele nosi i kod sobe -> klikom se kod sam upiše (QR/link poziva)
        if (this.urlIgrac != null && !this.urlIgrac.contains("kod=")) {
            this.urlIgrac += (this.urlIgrac.contains("?") ? "&" : "?") + "kod=" + this.kod;
        }
    }

    public String getKod() { return kod; }
    public String getFaza() { return faza; }

    /** Samo za testiranje (desktop, -Dpotjera.debug=true): točan odgovor na trenutno pitanje. */
    public synchronized String debugPitanje() {
        Map<String, Object> p = null;
        String f = faza;
        if ("pojed_pitanja".equals(f)) p = pojedPitanje;
        else if ("ploca".equals(f)) p = plocaPit;
        else if ("final_ekipa".equals(f)) p = finPitanje;
        else if ("final_lovac".equals(f)) p = finLovacPit;
        if (p == null) return "{}";
        return "{\"a_index\":" + p.get("a_index") + ",\"id\":" + Json.esc((String) p.get("id")) + "}";
    }

    // ============================================================
    //  UČITAVANJE PITANJA
    // ============================================================
    public static List<Pitanje> ucitajPitanja(Resursi r) throws Exception {
        byte[] b = r.citaj("kviz_podaci.json");
        String s = new String(b, "UTF-8");
        List<Object> l = Json.list(Json.parse(s));
        List<Pitanje> out = new ArrayList<Pitanje>();
        if (l == null) return out;
        for (Object o : l) {
            Map<String, Object> m = Json.obj(o);
            if (m == null) continue;
            Pitanje p = new Pitanje();
            p.id = Json.str(m, "id", "");
            p.q = Json.str(m, "q", "");
            p.a = Json.str(m, "a", "");
            List<Object> op = Json.list(m.get("opts"));
            if (op == null || op.size() < N_OPCIJA || p.q.length() == 0) continue;
            List<String> opts = new ArrayList<String>();
            boolean imaA = false;
            for (Object x : op) {
                if (x instanceof String) { opts.add((String) x); if (x.equals(p.a)) imaA = true; }
            }
            if (!imaA) continue;
            p.opts = opts.toArray(new String[0]);
            out.add(p);
        }
        return out;
    }

    // ============================================================
    //  POMOĆNO
    // ============================================================
    static double sada() { return System.nanoTime() / 1e9; }
    static String cist(double x) { return String.format(Locale.US, "%.2f", x); }
    static long ms(double sek) { return (long) Math.max(0.0, sek * 1000.0); }
    double rand(double a, double b) { return a + rnd.nextDouble() * (b - a); }
    int drugiOdgovor(int a) {
        int r = rnd.nextInt(N_OPCIJA - 1);
        return r >= a ? r + 1 : r;
    }
    String tokenNovi() {
        StringBuilder b = new StringBuilder("t");
        for (int i = 0; i < 6; i++) b.append(Integer.toHexString(rnd.nextInt(16)));
        return b.toString();
    }

    Igrac lovac() {
        for (Igrac p : igraci.values()) if ("lovac".equals(p.uloga)) return p;
        return null;
    }

    List<Igrac> natjecatelji() {
        List<Igrac> l = new ArrayList<Igrac>();
        for (Igrac p : igraci.values()) if ("igrac".equals(p.uloga)) l.add(p);
        return l;
    }

    Igrac igracZaVezu(Veza v) {
        for (Igrac p : igraci.values()) if (p.veza == v) return p;
        return null;
    }

    Pitanje izaberiPitanje() {
        if (svaPitanja.isEmpty()) return null;
        List<Pitanje> kandidati = new ArrayList<Pitanje>();
        for (Pitanje p : svaPitanja) if (!iskoristeno.contains(p.id)) kandidati.add(p);
        if (kandidati.isEmpty()) { iskoristeno.clear(); kandidati = svaPitanja; }
        Pitanje q = kandidati.get(rnd.nextInt(kandidati.size()));
        iskoristeno.add(q.id);
        return q;
    }

    Map<String, Object> pripremi(Pitanje q) {
        if (q == null) return null;
        List<String> ostale = new ArrayList<String>();
        for (String o : q.opts) if (!o.equals(q.a)) ostale.add(o);
        Collections.shuffle(ostale, rnd);
        List<String> opts = new ArrayList<String>();
        for (int i = 0; i < N_OPCIJA - 1 && i < ostale.size(); i++) {
            if (!opts.contains(ostale.get(i))) opts.add(ostale.get(i));
        }
        if (!opts.contains(q.a)) opts.add(q.a);
        Collections.shuffle(opts, rnd);
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("id", q.id);
        m.put("q", q.q);
        m.put("opts", opts);
        m.put("a_index", Integer.valueOf(opts.indexOf(q.a)));
        return m;
    }

    Map<String, Object> novoPitanje() { return pripremi(izaberiPitanje()); }

    static String pitJson(Map<String, Object> p) {
        if (p == null) return "null";
        StringBuilder b = new StringBuilder("{\"id\":").append(Json.esc((String) p.get("id")))
                .append(",\"q\":").append(Json.esc((String) p.get("q"))).append(",\"opts\":[");
        List<?> opts = (List<?>) p.get("opts");
        if (opts != null) {
            for (int i = 0; i < opts.size(); i++) {
                if (i > 0) b.append(',');
                b.append(Json.esc((String) opts.get(i)));
            }
        }
        return b.append("]}").toString();
    }

    static String javno(Igrac p) {
        StringBuilder b = new StringBuilder(180);
        b.append("{\"id\":").append(Json.esc(p.token))
         .append(",\"ime\":").append(Json.esc(p.ime))
         .append(",\"uloga\":").append(Json.esc(p.uloga))
         .append(",\"spojen\":").append(p.veza != null && p.veza.otvorena)
         .append(",\"zarada\":").append(p.zarada)
         .append(",\"odigrao\":").append(p.odigrao)
         .append(",\"ponuda\":").append(p.ponuda == null ? "null" : Json.esc(p.ponuda))
         .append(",\"ulog\":").append(p.ulog)
         .append(",\"prednost\":").append(p.prednost)
         .append(",\"ispao\":").append(p.ispao)
         .append(",\"u_finalu\":").append(p.uFinalu)
         .append(",\"finalist\":").append(p.finalist)
         .append("}");
        return b.toString();
    }

    // ============================================================
    //  SNAPSHOT
    // ============================================================
    String snapPloca(String potfaza, boolean sIshodom) {
        StringBuilder b = new StringBuilder(512);
        b.append("{\"cilj\":").append(PLOCA_CILJ)
         .append(",\"igrac_poz\":").append(plocaIgracPoz)
         .append(",\"lovac_poz\":").append(plocaLovacPoz)
         .append(",\"runda\":").append(plocaRunda)
         .append(",\"potfaza\":").append(Json.esc(potfaza))
         .append(",\"pit\":").append(pitJson(plocaPit))
         .append(",\"igrac_odg\":").append(plocaIgracOdg == null ? "null" : plocaIgracOdg.toString())
         .append(",\"lovac_odg\":").append(plocaLovacOdg == null ? "null" : plocaLovacOdg.toString())
         .append(",\"prvi\":").append(plocaPrvi == null ? "null" : Json.esc(plocaPrvi))
         .append(",\"preostalo\":").append("pitanja".equals(potfaza) ? cist(Math.max(0.0, plocaDeadline - sada())) : "null")
         .append(",\"rezultat\":").append(plocaRezultat == null ? "null" : plocaRezultat)
         .append(",\"ishod\":").append(sIshodom && plocaIshod != null ? plocaIshod : "null")
         .append("}");
        return b.toString();
    }

    public String snap() {
        StringBuilder b = new StringBuilder(1024);
        b.append("{\"tip\":\"stanje\",\"faza\":").append(Json.esc(faza))
         .append(",\"kod\":").append(Json.esc(kod))
         .append(",\"url_igrac\":").append(Json.esc(urlIgrac))
         .append(",\"igraci\":[");
        boolean prvi = true;
        for (Igrac p : igraci.values()) { if (!prvi) b.append(','); b.append(javno(p)); prvi = false; }
        b.append("],\"lovac_ai\":").append(lovacAi);
        Igrac lov = lovac();
        b.append(",\"lovac_ime\":").append(Json.esc(lov != null ? lov.ime : "Lovac (AI)"));
        b.append(",\"postavke\":{\"tezina\":").append(Json.esc(tezina)).append(",\"tempo\":").append(Json.esc(tempo)).append("}");
        b.append(",\"red\":[");
        for (int i = 0; i < red.size(); i++) { if (i > 0) b.append(','); b.append(Json.esc(red.get(i))); }
        b.append("],\"red_idx\":").append(redIdx);
        b.append(",\"aktivni\":").append(aktivni == null ? "null" : Json.esc(aktivni));
        b.append(",\"finalisti\":[");
        for (int i = 0; i < finalisti.size(); i++) { if (i > 0) b.append(','); b.append(Json.esc(finalisti.get(i))); }
        b.append("],\"svi_uhvaceni\":").append(sviUhvaceni);
        b.append(",\"banka\":").append(banka).append(",\"po_osobi\":").append(poOsobi);
        b.append(",\"pobjednik\":").append(pobjednik == null ? "null" : Json.esc(pobjednik));

        String f = faza;
        if ("pojed_pitanja".equals(f)) {
            b.append(",\"pitanje\":").append(pitJson(pojedPitanje));
            b.append(",\"preostalo\":").append(cist(Math.max(0.0, pojedDeadline - sada())));
            b.append(",\"pojed\":{\"tocnih\":").append(pojedTocnih)
             .append(",\"redni\":").append(pojedRedni)
             .append(",\"zadnji\":").append(pojedZadnji == null ? "null" : pojedZadnji).append("}");
        } else if ("pojed_ponuda".equals(f)) {
            b.append(",\"ponuda\":{\"zarada\":").append(ponZarada)
             .append(",\"niza\":").append(ponNiza)
             .append(",\"srednja\":").append(ponSrednja)
             .append(",\"visa\":").append(ponVisa)
             .append(",\"tocnih\":").append(ponTocnih).append("}");
            Igrac ak = igraci.get(aktivni);
            b.append(",\"ponuda_izbor\":").append(ak == null || ak.ponuda == null ? "null" : Json.esc(ak.ponuda));
        } else if ("ploca".equals(f)) {
            b.append(",\"ploca\":").append(snapPloca("pitanja".equals(plocaPotfaza) ? "pitanja" : "otkrivanje", false));
        } else if ("ploca_ishod".equals(f)) {
            b.append(",\"ploca\":").append(snapPloca("ishod", true));
        } else if ("final_priprema".equals(f)) {
            b.append(",\"bira_finalistu\":").append(sviUhvaceni && finalistBira == null);
        } else if ("final_ekipa".equals(f)) {
            b.append(",\"pitanje\":").append(pitJson(finPitanje));
            b.append(",\"preostalo\":").append(cist(Math.max(0.0, finEkipaDeadline - sada())));
            b.append(",\"final\":{\"tocnih\":").append(finTocnih)
             .append(",\"redni\":").append(finRedni)
             .append(",\"zadnji\":").append(finZadnji == null ? "null" : finZadnji)
             .append(",\"koraci\":").append(finalisti.size() + finTocnih).append("}");
        } else if ("final_lovac".equals(f)) {
            b.append(",\"final\":{\"koraci\":").append(finKoraci)
             .append(",\"lovac_poz\":").append(finLovacPoz)
             .append(",\"potfaza\":").append(Json.esc(finPotfaza))
             .append(",\"pit\":").append(pitJson(finLovacPit))
             .append(",\"lovac_odg\":").append(finLovacOdg == null ? "null" : finLovacOdg.toString())
             .append(",\"push_odg\":").append(finPushOdg == null ? "null" : finPushOdg.toString())
             .append(",\"push_ime\":").append(Json.esc(finPushIme))
             .append(",\"preostalo\":").append(cist(Math.max(0.0, finLovacDeadline - sada())))
             .append(",\"push_preostalo\":").append("pushback".equals(finPotfaza) ? cist(Math.max(0.0, finPushDeadline - sada())) : "null")
             .append(",\"rezultat\":").append(finRezultat == null ? "null" : finRezultat)
             .append(",\"redni\":").append(finRedniLovac).append("}");
        }
        b.append("}");
        return b.toString();
    }

    void posaljiStanje() {
        String s = snap();
        Veza t = tv;
        if (t != null) t.posalji(s);
        for (Igrac p : igraci.values()) if (p.veza != null) p.veza.posalji(s);
    }

    void greska(Veza v, String poruka) {
        v.posalji("{\"tip\":\"greska\",\"poruka\":" + Json.esc(poruka) + "}");
    }

    void greskaTv(String poruka) {
        Veza t = tv;
        if (t != null) t.posalji("{\"tip\":\"greska\",\"poruka\":" + Json.esc(poruka) + "}");
    }

    static void resetIgraca(Igrac p) {
        p.zarada = 0; p.odigrao = false; p.ponuda = null; p.ulog = 0; p.prednost = 0;
        p.ispao = false; p.uFinalu = false; p.finalist = false;
    }

    // ============================================================
    //  PORUKE S WEBSOCKETA
    // ============================================================
    public void obradi(Veza v, String tekst) {
        Map<String, Object> d = Json.obj(Json.parse(tekst));
        if (d == null) return;
        String tip = Json.str(d, "tip", "");
        if ("tv_hello".equals(tip)) {
            synchronized (this) { tv = v; posaljiStanje(); }
        } else if ("pridruzi".equals(tip)) {
            synchronized (this) { pridruzi(v, d); }
        } else if ("odgovor".equals(tip)) {
            synchronized (this) {
                Igrac ig = igracZaVezu(v);
                if (ig != null) postaviOdgovor(ig, Json.num(d, "opcija", -99));
            }
        } else if ("ponuda".equals(tip)) {
            synchronized (this) {
                Igrac ig = igracZaVezu(v);
                if (ig != null) postaviPonudu(ig, Json.str(d, "izbor", ""));
            }
        } else if ("pocni".equals(tip)) {
            if (v == tv) pocniIgru(Json.obj(d.get("postavke")));
        } else if ("nova_igra".equals(tip)) {
            if (v == tv) novaIGra();
        } else if ("odaberi_finalistu".equals(tip)) {
            if (v == tv) odaberiFinalistu(Json.str(d, "token", ""));
        } else if ("ping".equals(tip)) {
            v.posalji("{\"tip\":\"pong\"}");
        }
    }

    public void odspoji(Veza v) {
        synchronized (this) {
            v.otvorena = false;
            if (tv == v) tv = null;
            for (Igrac p : igraci.values()) if (p.veza == v) p.veza = null;
            posaljiStanje();
        }
    }

    synchronized void pridruzi(Veza v, Map<String, Object> d) {
        String k = Json.str(d, "kod", "").trim().toUpperCase();
        if (!k.equals(kod)) {
            greska(v, "Pogrešan kod sobe. Kod je na TV ekranu.");
            return;
        }
        String ime = Json.str(d, "ime", "").trim();
        if (ime.length() > 20) ime = ime.substring(0, 20);
        if (ime.length() == 0) ime = "Igrač";
        String uloga = "lovac".equals(Json.str(d, "uloga", "")) ? "lovac" : "igrac";
        String token = Json.str(d, "token", "").trim();
        if (token.length() == 0) token = tokenNovi();

        Igrac postojeci = igraci.get(token);
        if (postojeci != null) {
            if ("lobby".equals(faza) && !postojeci.uloga.equals(uloga)) {
                if ("lovac".equals(uloga)) {
                    Igrac dl = lovac();
                    if (dl != null && dl != postojeci) { greska(v, "Lovac je već odabran."); return; }
                } else if (natjecatelji().size() >= MAX_IGRACA) {
                    greska(v, "Najviše " + MAX_IGRACA + " natjecatelja."); return;
                }
                postojeci.uloga = uloga;
            }
            postojeci.ime = ime;
            postojeci.veza = v;
            v.posalji("{\"tip\":\"ja\",\"id\":" + Json.esc(token) + "}");
            posaljiStanje();
            return;
        }
        if (!"lobby".equals(faza)) {
            greska(v, "Igra je već počela — pridruži se možeš nakon što završi ili u novoj igri.");
            return;
        }
        if ("lovac".equals(uloga) && lovac() != null) { greska(v, "Lovac je već odabran."); return; }
        if ("igrac".equals(uloga) && natjecatelji().size() >= MAX_IGRACA) {
            greska(v, "Najviše " + MAX_IGRACA + " natjecatelja."); return;
        }
        Igrac ig = new Igrac(token, ime, uloga);
        ig.veza = v;
        igraci.put(token, ig);
        v.posalji("{\"tip\":\"ja\",\"id\":" + Json.esc(token) + "}");
        posaljiStanje();
    }

    // ============================================================
    //  START / RESET
    // ============================================================
    void pocniIgru(Map<String, Object> post) {
        synchronized (this) {
            if (!"lobby".equals(faza)) { greskaTv("Igra je već u tijeku."); return; }
            List<Igrac> nat = natjecatelji();
            if (nat.isEmpty()) { greskaTv("Potreban je barem jedan igrač (natjecatelj)."); return; }
            if (post == null) post = new LinkedHashMap<String, Object>();
            String tz = Json.str(post, "tezina", "normalni");
            if (!TEZINE.containsKey(tz)) tz = "normalni";
            String tp = Json.str(post, "tempo", "standard");
            if (!TEMPA.containsKey(tp)) tp = "standard";
            tezina = tz; tempo = tp;
            lovacAi = lovac() == null;
            red.clear();
            for (Igrac p : nat) red.add(p.token);
            redIdx = -1; aktivni = null; pobjednik = null;
            finalisti.clear(); sviUhvaceni = false; finalistBira = null; banka = 0; poOsobi = 0;
            plocaRezultat = null; plocaIshod = null; plocaPit = null;
            finRezultat = null; pojedZadnji = null; finZadnji = null;
            for (Igrac p : igraci.values()) resetIgraca(p);
            Thread t = new Thread(this, "potjera-igra");
            t.setDaemon(true);
            zadatak = t;
            t.start();
        }
    }

    public void novaIGra() {
        Thread stari;
        synchronized (this) { stari = zadatak; zadatak = null; }
        if (stari != null && stari != Thread.currentThread()) {
            stari.interrupt();
            try { stari.join(1500); } catch (InterruptedException e) {}
        }
        synchronized (this) {
            faza = "lobby";
            pobjednik = null;
            red.clear(); redIdx = -1; aktivni = null;
            finalisti.clear(); sviUhvaceni = false; finalistBira = null; banka = 0; poOsobi = 0;
            pojedPitanje = null; pojedZadnji = null;
            plocaPit = null; plocaRezultat = null; plocaIshod = null;
            finPitanje = null; finLovacPit = null; finRezultat = null; finZadnji = null;
            for (Igrac p : igraci.values()) resetIgraca(p);
            lovacAi = lovac() == null;
            posaljiStanje();
        }
    }

    // ============================================================
    //  TIJEK IGRE (nit)
    // ============================================================
    @Override public void run() {
        try {
            List<String> redKopija;
            synchronized (this) { redKopija = new ArrayList<String>(red); }
            for (int i = 0; i < redKopija.size(); i++) {
                String tok = redKopija.get(i);
                synchronized (this) {
                    if (!igraci.containsKey(tok)) continue;
                    redIdx = i;
                    aktivni = tok;
                }
                pojedPitanja();
                ponuda();
                ploca();
                plocaIshod();
            }
            finalPriprema();
            finalEkipa();
            finalLovac();
            synchronized (this) { faza = "kraj"; posaljiStanje(); }
        } catch (InterruptedException e) {
            // igra prekinuta (nova igra)
        } catch (Exception e) {
            System.out.println("[greška u tijeku igre] " + e);
            e.printStackTrace();
        }
    }

    // ---------------- 1) pojedinačna igra ----------------
    void pojedPitanja() throws InterruptedException {
        synchronized (this) {
            faza = "pojed_pitanja";
            pojedTocnih = 0; pojedRedni = 0; pojedZadnji = null; pojedOdgovor = null;
            pojedPitanje = novoPitanje();
            pojedDeadline = sada() + TEMPA.get(tempo)[0];
            Igrac p = igraci.get(aktivni);
            if (p != null) p.zarada = 0;
            posaljiStanje();
        }
        while (true) {
            double pre;
            synchronized (this) { pre = pojedDeadline - sada(); }
            if (pre <= 0) break;
            Thread.sleep(ms(Math.min(0.06, pre)));
            boolean ima;
            synchronized (this) { ima = pojedOdgovor != null; }
            if (!ima) continue;
            boolean kraj;
            synchronized (this) {
                int odg = pojedOdgovor.intValue();
                pojedOdgovor = null;
                int aIdx = ((Integer) pojedPitanje.get("a_index")).intValue();
                boolean tocno = (odg == aIdx);
                if (tocno) pojedTocnih++;
                pojedZadnji = "{\"tocno\":" + tocno + ",\"tocan\":" + aIdx
                        + ",\"odabrano\":" + (odg >= 0 ? String.valueOf(odg) : "null") + "}";
                pojedRedni++;
                Igrac p = igraci.get(aktivni);
                if (p != null) p.zarada = pojedTocnih * POENI_POJED;
                kraj = sada() >= pojedDeadline;
                if (!kraj) pojedPitanje = novoPitanje();
                posaljiStanje();
            }
            if (kraj) break;
        }
        synchronized (this) {
            Igrac p = igraci.get(aktivni);
            if (p != null) { p.zarada = pojedTocnih * POENI_POJED; p.odigrao = true; }
            posaljiStanje();
        }
    }

    // ---------------- 2) ponuda lovca ----------------
    void ponuda() throws InterruptedException {
        synchronized (this) {
            int c = pojedTocnih;
            ponZarada = c * POENI_POJED;
            ponNiza = (c / 2) * POENI_POJED;
            if (c > 0 && ponNiza >= ponZarada) ponNiza = Math.max(0, ponZarada - POENI_POJED);
            ponVisa = (int) Math.ceil(c * 1.6) * POENI_POJED;
            if (ponVisa <= ponZarada) ponVisa = ponZarada + POENI_POJED;
            ponSrednja = ponZarada;
            ponTocnih = c;
            Igrac p = igraci.get(aktivni);
            if (p != null) p.ponuda = null;
            faza = "pojed_ponuda";
            posaljiStanje();
        }
        while (true) {
            String izb;
            synchronized (this) {
                Igrac p = igraci.get(aktivni);
                izb = (p == null) ? null : p.ponuda;
            }
            if (izb != null) break;
            Thread.sleep(80);
        }
        synchronized (this) {
            Igrac p = igraci.get(aktivni);
            if (p != null) {
                String izb = p.ponuda;
                if ("niza".equals(izb)) { p.ulog = ponNiza; p.prednost = 4; }
                else if ("visa".equals(izb)) { p.ulog = ponVisa; p.prednost = 2; }
                else { p.ulog = ponSrednja; p.prednost = 3; }
            }
            posaljiStanje();
        }
        Thread.sleep(ms(SEK_PONUDA_PAUZA));
    }

    // ---------------- 3) ploča potjere ----------------
    void ploca() throws InterruptedException {
        double[] tez = TEZINE.get(tezina);
        synchronized (this) {
            Igrac p = igraci.get(aktivni);
            faza = "ploca";
            plocaIgracPoz = (p != null) ? p.prednost : 0;
            plocaLovacPoz = 0;
            plocaRunda = 0;
            plocaRezultat = null;
            plocaPotfaza = "pitanja";
        }
        String ishod = null;
        while (ishod == null) {
            double aiVrijeme = 0;
            int aiOpcija = -1;
            synchronized (this) {
                plocaRunda++;
                plocaPit = novoPitanje();
                plocaIgracOdg = null;
                plocaLovacOdg = null;
                plocaPrvi = null;
                plocaDeadline = sada() + SEK_PLOCA_PRVI;
                plocaPotfaza = "pitanja";
                plocaRezultat = null;
                if (lovacAi) {
                    aiVrijeme = sada() + rand(tez[1], tez[2]);
                    int aIdx = ((Integer) plocaPit.get("a_index")).intValue();
                    aiOpcija = rnd.nextDouble() < tez[0] ? aIdx : drugiOdgovor(aIdx);
                }
                posaljiStanje();
            }
            while (true) {
                Thread.sleep(50);
                synchronized (this) {
                    double now = sada();
                    if (now >= plocaDeadline) {
                        if (plocaIgracOdg == null) plocaIgracOdg = -1;
                        if (plocaLovacOdg == null) plocaLovacOdg = -1;
                        break;
                    }
                    if (lovacAi && plocaLovacOdg == null && now >= aiVrijeme) plocaLovacOdg = aiOpcija;
                    if (plocaPrvi == null && (plocaIgracOdg != null || plocaLovacOdg != null)) {
                        plocaPrvi = (plocaIgracOdg != null) ? "igrac" : "lovac";
                        plocaDeadline = now + SEK_PLOCA_5;
                        posaljiStanje();
                    }
                    if (plocaIgracOdg != null && plocaLovacOdg != null) break;
                }
            }
            synchronized (this) {
                int aIdx = ((Integer) plocaPit.get("a_index")).intValue();
                if (plocaIgracOdg != null && plocaIgracOdg.intValue() == aIdx) plocaIgracPoz++;
                if (plocaLovacOdg != null && plocaLovacOdg.intValue() == aIdx) plocaLovacPoz++;
                if (plocaIgracPoz >= PLOCA_CILJ) ishod = "pobjeda";
                else if (plocaLovacPoz >= plocaIgracPoz) ishod = "uhvacen";
                else ishod = "kraj_runde";
                plocaPotfaza = "otkrivanje";
                plocaRezultat = "{\"tocan\":" + aIdx
                        + ",\"igrac_odg\":" + (plocaIgracOdg != null && plocaIgracOdg.intValue() >= 0 ? plocaIgracOdg.toString() : "null")
                        + ",\"lovac_odg\":" + (plocaLovacOdg != null && plocaLovacOdg.intValue() >= 0 ? plocaLovacOdg.toString() : "null")
                        + ",\"prvi\":" + (plocaPrvi == null ? "null" : Json.esc(plocaPrvi))
                        + ",\"ishod\":" + Json.esc(ishod) + "}";
                posaljiStanje();
            }
            Thread.sleep(ms(SEK_REVEAL));
            if ("kraj_runde".equals(ishod)) ishod = null;
        }
        synchronized (this) {
            Igrac p = igraci.get(aktivni);
            String tip = "pobjeda".equals(ishod) ? "prosao" : "uhvacen";
            if ("pobjeda".equals(ishod)) { if (p != null) p.uFinalu = true; }
            else { if (p != null) p.ispao = true; }
            plocaIshod = "{\"tip\":" + Json.esc(tip)
                    + ",\"id\":" + Json.esc(aktivni)
                    + ",\"ime\":" + Json.esc(p != null ? p.ime : "")
                    + ",\"ulog\":" + (p != null ? p.ulog : 0)
                    + ",\"igrac_poz\":" + plocaIgracPoz
                    + ",\"lovac_poz\":" + plocaLovacPoz + "}";
            posaljiStanje();
        }
    }

    void plocaIshod() throws InterruptedException {
        synchronized (this) { faza = "ploca_ishod"; posaljiStanje(); }
        Thread.sleep(ms(SEK_ISHOD));
    }

    // ---------------- 4) završna potjera — priprema ----------------
    void finalPriprema() throws InterruptedException {
        List<Igrac> svi = new ArrayList<Igrac>();
        synchronized (this) {
            faza = "final_priprema";
            for (String t : red) { Igrac p = igraci.get(t); if (p != null) svi.add(p); }
            finalisti.clear();
            for (Igrac p : svi) if (p.uFinalu) finalisti.add(p.token);
            sviUhvaceni = false;
            finalistBira = null;
        }
        if (svi.isEmpty()) return;
        if (finalisti.isEmpty()) {
            synchronized (this) { sviUhvaceni = true; posaljiStanje(); }
            synchronized (evFinalist) {
                long doKad = System.currentTimeMillis() + ms(SEK_BIRANJE_FINALISTE);
                while (finalistBira == null) {
                    long ost = doKad - System.currentTimeMillis();
                    if (ost <= 0) break;
                    evFinalist.wait(ost);
                }
            }
            synchronized (this) {
                String izb = (finalistBira != null && red.contains(finalistBira)) ? finalistBira
                        : red.get(rnd.nextInt(red.size()));
                finalisti.clear();
                finalisti.add(izb);
            }
        }
        synchronized (this) {
            for (Igrac p : svi) p.finalist = finalisti.contains(p.token);
            if (sviUhvaceni) {
                int uk = 0;
                for (Igrac p : svi) uk += p.ulog;
                banka = uk;
                poOsobi = banka / 4;
            } else {
                int b = 0;
                for (Igrac p : svi) if (p.finalist) b += p.ulog;
                banka = b;
                poOsobi = banka / Math.max(1, finalisti.size());
            }
            posaljiStanje();
        }
        Thread.sleep(ms(SEK_PRIJED_FINALA));
    }

    void odaberiFinalistu(String token) {
        synchronized (this) {
            if (!"final_priprema".equals(faza) || !sviUhvaceni) return;
            if (token == null || !red.contains(token)) return;
            finalistBira = token;
        }
        synchronized (evFinalist) { evFinalist.notifyAll(); }
    }

    // ---------------- 4a) završna potjera — ekipa ----------------
    void finalEkipa() throws InterruptedException {
        synchronized (this) {
            faza = "final_ekipa";
            finTocnih = 0; finRedni = 0; finZadnji = null; finOdgovor = null; finOdgovorIme = "";
            finPitanje = novoPitanje();
            finEkipaDeadline = sada() + TEMPA.get(tempo)[1];
            posaljiStanje();
        }
        while (true) {
            double pre;
            synchronized (this) { pre = finEkipaDeadline - sada(); }
            if (pre <= 0) break;
            Thread.sleep(ms(Math.min(0.06, pre)));
            boolean ima;
            synchronized (this) { ima = finOdgovor != null; }
            if (!ima) continue;
            boolean kraj;
            synchronized (this) {
                int odg = finOdgovor.intValue();
                String ime = finOdgovorIme;
                finOdgovor = null;
                int aIdx = ((Integer) finPitanje.get("a_index")).intValue();
                boolean tocno = (odg == aIdx);
                if (tocno) finTocnih++;
                finZadnji = "{\"tocno\":" + tocno + ",\"tocan\":" + aIdx + ",\"odabrano\":" + odg
                        + ",\"ime\":" + Json.esc(ime == null ? "" : ime) + "}";
                finRedni++;
                kraj = sada() >= finEkipaDeadline;
                if (!kraj) finPitanje = novoPitanje();
                posaljiStanje();
            }
            if (kraj) break;
        }
        synchronized (this) {
            finKoraci = finalisti.size() + finTocnih;
            posaljiStanje();
        }
    }

    // ---------------- 4b) završna potjera — lovac ----------------
    void finalLovac() throws InterruptedException {
        double[] tez = FIN_TEZINE.get(tezina);
        synchronized (this) {
            faza = "final_lovac";
            finLovacPoz = 0;
            finLovacDeadline = sada() + TEMPA.get(tempo)[1];
            finPotfaza = "pitanje";
            finRezultat = null;
            finRedniLovac = 0;
        }
        String ishod = null;
        while (ishod == null) {
            boolean vrijeme;
            synchronized (this) { vrijeme = sada() >= finLovacDeadline; }
            if (vrijeme) break;

            double aiVrijeme = 0;
            int aiOpcija = -1;
            synchronized (this) {
                finRedniLovac++;
                finLovacPit = novoPitanje();
                finLovacOdg = null;
                finPotfaza = "pitanje";
                finRezultat = null;
                finPushOdg = null;
                if (lovacAi) {
                    aiVrijeme = sada() + rand(tez[1], tez[2]);
                    int aIdx = ((Integer) finLovacPit.get("a_index")).intValue();
                    aiOpcija = rnd.nextDouble() < tez[0] ? aIdx : drugiOdgovor(aIdx);
                }
                posaljiStanje();
            }
            // čekamo lovčev odgovor (ili istek vremena)
            while (true) {
                Thread.sleep(50);
                boolean gotovo;
                synchronized (this) {
                    if (finLovacOdg == null && lovacAi && sada() >= aiVrijeme) finLovacOdg = aiOpcija;
                    gotovo = finLovacOdg != null || sada() >= finLovacDeadline;
                }
                if (gotovo) break;
            }
            int aIdx;
            Integer lovcevOdg;
            synchronized (this) {
                aIdx = ((Integer) finLovacPit.get("a_index")).intValue();
                lovcevOdg = finLovacOdg;
            }
            if (lovcevOdg == null) break;   // vrijeme isteklo prije odgovora

            if (lovcevOdg.intValue() == aIdx) {
                boolean lovacPobijedio;
                synchronized (this) {
                    finLovacPoz++;
                    finRezultat = "{\"tocan\":" + aIdx + ",\"lovac_odg\":" + lovcevOdg + ",\"tocno\":true,\"push\":null}";
                    finPotfaza = "otkrivanje";
                    lovacPobijedio = finLovacPoz >= finKoraci;
                    posaljiStanje();
                }
                if (lovacPobijedio) { ishod = "lovac"; break; }
                Thread.sleep(ms(SEK_REVEAL_LOVAC));
            } else {
                // lovac netočan -> pushback: sat stoji, ekipa ima 5 s
                double tPush = sada();
                synchronized (this) {
                    finPushOdg = null;
                    finPushIme = "";
                    finPushDeadline = tPush + SEK_PUSHBACK;
                    finPotfaza = "pushback";
                    posaljiStanje();
                }
                while (true) {
                    boolean gotovo;
                    synchronized (this) { gotovo = finPushOdg != null || sada() >= finPushDeadline; }
                    if (gotovo) break;
                    Thread.sleep(50);
                }
                synchronized (this) {
                    boolean pushTocno = finPushOdg != null && finPushOdg.intValue() == aIdx;
                    if (pushTocno) finLovacPoz = Math.max(0, finLovacPoz - 1);
                    finRezultat = "{\"tocan\":" + aIdx + ",\"lovac_odg\":" + lovcevOdg + ",\"tocno\":false,\"push\":{\"odg\":"
                            + (finPushOdg == null ? "null" : finPushOdg.toString())
                            + ",\"ime\":" + Json.esc(finPushIme == null ? "" : finPushIme)
                            + ",\"tocno\":" + pushTocno + "}}";
                    finPotfaza = "otkrivanje";
                    finLovacDeadline += sada() - tPush;   // sat je stajao za vrijeme pushbacka
                    posaljiStanje();
                }
                Thread.sleep(ms(SEK_REVEAL_PUSH));
            }
        }
        synchronized (this) {
            if (finLovacPoz >= finKoraci) ishod = "lovac";
            else if (ishod == null) ishod = "ekipa";
            pobjednik = ishod;
            faza = "kraj";
            posaljiStanje();
        }
    }

    // ============================================================
    //  ODGOVORI
    // ============================================================
    void postaviOdgovor(Igrac igrac, int opcija) {
        String f = faza;
        if ("pojed_pitanja".equals(f)) {
            if (igrac.token == null || !igrac.token.equals(aktivni) || pojedOdgovor != null) return;
            if (opcija != -1 && !(opcija >= 0 && opcija < N_OPCIJA)) return;
            if (sada() >= pojedDeadline) return;
            pojedOdgovor = opcija;
            return;
        }
        if ("ploca".equals(f)) {
            if (!(opcija >= 0 && opcija < N_OPCIJA) || !"pitanja".equals(plocaPotfaza)) return;
            if (igrac.token != null && igrac.token.equals(aktivni)) {
                if (plocaIgracOdg == null) plocaIgracOdg = opcija;
            } else if ("lovac".equals(igrac.uloga) && !lovacAi && plocaLovacOdg == null) {
                plocaLovacOdg = opcija;
            }
            return;
        }
        if ("final_ekipa".equals(f)) {
            if (!(opcija >= 0 && opcija < N_OPCIJA)) return;
            if (finalisti.contains(igrac.token) && finOdgovor == null && sada() < finEkipaDeadline) {
                finOdgovor = opcija;
                finOdgovorIme = igrac.ime;
            }
            return;
        }
        if ("final_lovac".equals(f)) {
            if (!(opcija >= 0 && opcija < N_OPCIJA)) return;
            if (finalisti.contains(igrac.token) && "pushback".equals(finPotfaza)
                    && finPushOdg == null && sada() < finPushDeadline) {
                finPushOdg = opcija;
                finPushIme = igrac.ime;
            } else if ("lovac".equals(igrac.uloga) && "pitanje".equals(finPotfaza) && finLovacOdg == null) {
                finLovacOdg = opcija;
            }
            return;
        }
    }

    void postaviPonudu(Igrac igrac, String izbor) {
        if (!"pojed_ponuda".equals(faza) || igrac.token == null || !igrac.token.equals(aktivni)
                || igrac.ponuda != null) return;
        if (!"niza".equals(izbor) && !"srednja".equals(izbor) && !"visa".equals(izbor)) return;
        igrac.ponuda = izbor;
        posaljiStanje();
    }
}
