package hr.potjera.solo;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.PriorityQueue;
import java.util.Random;

/** Desktop test logike solo igre (virtualni sat + lažni prikaz + fiksni random). */
public class TestSolo {

    static class Zadatak { long t, red; Runnable r; }

    static class VirtualniSat implements SoloIgra.Sat {
        long sada = 1000, red = 0;
        PriorityQueue<Zadatak> pq = new PriorityQueue<Zadatak>(11, new java.util.Comparator<Zadatak>() {
            public int compare(Zadatak a, Zadatak b) { return a.t != b.t ? Long.compare(a.t, b.t) : Long.compare(a.red, b.red); }
        });
        public long sada() { return sada; }
        public void odgodi(Runnable r, long ms) {
            Zadatak z = new Zadatak(); z.t = sada + Math.max(0, ms); z.r = r; z.red = red++; pq.add(z);
        }
        boolean korak() {
            Zadatak z = pq.poll(); if (z == null) return false;
            if (z.t > sada) sada = z.t;
            z.r.run();
            return true;
        }
    }

    /** Random koji uvijek vraća istu vrijednost v (0.0 = AI uvijek točan i najbrži; 0.999 = uvijek netočan i najsporiji). */
    static class FiksniRandom extends Random {
        double v;
        FiksniRandom(double v) { this.v = v; }
        @Override public double nextDouble() { return v; }
        @Override public float nextFloat() { return (float) v; }
        @Override public int nextInt(int bound) { if (bound <= 1) return 0; int x = (int) Math.floor(v * bound); return Math.min(bound - 1, Math.max(0, x)); }
        @Override public int nextInt() { return (int) (v * 1000); }
        @Override public long nextLong() { return (long) (v * 1000); }
        @Override public boolean nextBoolean() { return v < 0.5; }
        @Override public synchronized void nextBytes(byte[] b) { for (int i = 0; i < b.length; i++) b[i] = (byte) (v * 255); }
    }

    static class FakePoz implements SoloIgra.Pozornica {
        Pitanja.Pit pit; String pod = "", status = ""; boolean dobro;
        boolean opcijeUkljucene = false, gotovo = false, pobjeda;
        int iznos; String podKraj = "", stat = "";
        int igPoz = -1, lovPoz = -1, koraci = -1;
        boolean ponudaVidljiva = false; int pZarada, pNiza, pSrednja, pVisa;
        int pushbacka = 0, govora = 0, preskoka = 0, pitanja = 0;
        long timerKraj = 0; boolean timerSakrij;

        public void prikaziPitanje(Pitanja.Pit p, String pod) { pit = p; this.pod = pod; opcijeUkljucene = true; ponudaVidljiva = false; pitanja++; }
        public void oznaciOdabrano(int i) { opcijeUkljucene = false; }
        public void oznaciOpcije(Pitanja.Pit p, int igOdg, int tocan, int lovOdg) { opcijeUkljucene = false; }
        public void opcijeZaPushback(Pitanja.Pit p, int lovOdg) { opcijeUkljucene = true; pushbacka++; }
        public void opcijeZakljucaj() { opcijeUkljucene = false; }
        public void status(String t, boolean d) { status = t; dobro = d; if (t != null && t.startsWith("⏭")) preskoka++; }
        public void timer(long krajMs, boolean s) { timerKraj = krajMs; timerSakrij = s; }
        public void ploca(int ig, int lov) { igPoz = ig; lovPoz = lov; }
        public void lovac(int lov, int kor) { lovPoz = lov; koraci = kor; }
        public void ponuda(int z, int n, int s, int v, int t) { ponudaVidljiva = true; opcijeUkljucene = false; pZarada = z; pNiza = n; pSrednja = s; pVisa = v; }
        public void ponudaOdabrana(int k, int ulog, int pr) { ponudaVidljiva = false; }
        public void gotovo(boolean p, int i, String pod, String st) { gotovo = true; pobjeda = p; iznos = i; podKraj = pod; stat = st; }
        public void govori(String t) { govora++; }
        public void zaustaviGovor() { }
    }

    static void vozi(String scen, SoloIgra igra, VirtualniSat sat, FakePoz poz, FiksniRandom rnd) {
        long kraj = sat.sada() + 400000L;
        int preskociOstalo = scen.equals("preskakanje") ? 2 : 0;
        while (!poz.gotovo && sat.sada() < kraj) {
            int f = igra.getFaza();
            if (scen.equals("finalniPoraz") && f == SoloIgra.EKIPA && rnd.v > 0.5) rnd.v = 0.0;
            if (scen.equals("pushback") && f == SoloIgra.LOVAC_REVEAL && poz.pushbacka >= 1 && rnd.v > 0.5) rnd.v = 0.0;
            if (f == SoloIgra.PONUDA && poz.ponudaVidljiva) {
                igra.ponudaIzbor(scen.equals("finalniPoraz") || scen.equals("pushback") ? 2 : 1);
            } else if (poz.opcijeUkljucene) {
                Pitanja.Pit pit = igra.getPit();
                boolean tocno = true;
                if (f == SoloIgra.POJED) {
                    if (preskociOstalo > 0) { preskociOstalo--; igra.preskoci(); if (!sat.korak()) break; continue; }
                    tocno = true;
                } else if (f == SoloIgra.PLOCA_PITANJA) tocno = !scen.equals("uhvacen");
                else if (f == SoloIgra.EKIPA) tocno = !(scen.equals("finalniPoraz") || scen.equals("pushback") || scen.equals("preskakanje"));
                else if (f == SoloIgra.LOVAC_PUSHBACK) tocno = true;
                int i = tocno ? pit.a : (pit.a + 1) % 3;
                igra.odgovor(i);
            }
            if (!sat.korak()) break;
        }
    }

    static void zahtijevaj(boolean uvjet, String poruka) { if (!uvjet) throw new AssertionError(poruka); }

    public static void main(String[] args) throws Exception {
        String put = args.length > 0 ? args[0] : "potjera/kviz_podaci.json";
        String json = new String(Files.readAllBytes(new File(put).toPath()), StandardCharsets.UTF_8);
        java.util.List<Pitanja.Pitanje> sva = Pitanja.ucitaj(json);
        System.out.println("Učitano pitanja: " + sva.size());
        zahtijevaj(sva.size() > 7000, "premalo pitanja");
        FiksniRandom rb = new FiksniRandom(0.37);
        Pitanja.Bazen bz = new Pitanja.Bazen(sva, rb);
        for (int i = 0; i < 300; i++) {
            Pitanja.Pit q = bz.sljedece();
            zahtijevaj(q != null && q.opts.length == 3 && q.a >= 0 && q.a <= 2, "loše pitanje");
            zahtijevaj(!q.opts[0].equals(q.opts[1]) && !q.opts[1].equals(q.opts[2]) && !q.opts[0].equals(q.opts[2]), "duple opcije");
        }
        System.out.println("Bazen OK (3 opcije, točan indeks)");

        // ---- 1) POBJEDA: Lovac uvijek netočan (0.999) -> igrač sve točno -> pobjeđuje u finalu ----
        {
            FiksniRandom rnd = new FiksniRandom(0.999);
            VirtualniSat sat = new VirtualniSat();
            FakePoz poz = new FakePoz();
            SoloIgra igra = new SoloIgra(new Pitanja.Bazen(sva, rnd), sat, poz, rnd);
            igra.postaviTezinu(1); igra.postaviTempo(true);
            igra.pokreni();
            vozi("pobjeda", igra, sat, poz, rnd);
            System.out.println("[pobjeda] pojed tocnih=" + igra.getPojedTocnih() + " ulog=" + igra.getUlog()
                    + " ploca=" + igra.getPlIgPoz() + ":" + igra.getPlLovPoz() + " koraci=" + igra.getKoraci()
                    + " lovac=" + igra.getFinLovPoz() + " | " + poz.stat);
            zahtijevaj(poz.gotovo && poz.pobjeda, "trebao je biti kraj s pobjedom: " + poz.podKraj);
            zahtijevaj(poz.iznos == igra.getUlog() && igra.getUlog() > 0, "iznos mora biti ulog");
            zahtijevaj(igra.getIzbor() == 1 && igra.getUlog() == igra.getPojedTocnih() * 500, "srednja ponuda = osvojeni iznos");
            zahtijevaj(igra.isPlocaProsao() && igra.getPlIgPoz() == 7 && igra.getPlLovPoz() == 0, "ploča 7:0");
            zahtijevaj(igra.getKoraci() == 1 + igra.getEkipaTocnih() && igra.getKoraci() > 1, "koraci = 1 + točni");
            zahtijevaj(igra.getFinLovPoz() < igra.getKoraci(), "Lovac nije smio stići");
            zahtijevaj(poz.stat.contains("Finale:"), "statistika bez finala");
            zahtijevaj(poz.govora > 5, "TTS govor nije zvan");
            System.out.println("SCENARIJ 1 (pobjeda) OK");
        }

        // ---- 2) UHVAĆEN NA PLOČI: Lovac uvijek točan (0.0, 3 s), igrač uvijek netočan, srednja ponuda (3 koraka) ----
        {
            FiksniRandom rnd = new FiksniRandom(0.0);
            VirtualniSat sat = new VirtualniSat();
            FakePoz poz = new FakePoz();
            SoloIgra igra = new SoloIgra(new Pitanja.Bazen(sva, rnd), sat, poz, rnd);
            igra.postaviTezinu(1); igra.postaviTempo(true);
            igra.pokreni();
            vozi("uhvacen", igra, sat, poz, rnd);
            System.out.println("[uhvacen] ploca=" + igra.getPlIgPoz() + ":" + igra.getPlLovPoz() + " pod=" + poz.podKraj);
            zahtijevaj(poz.gotovo && !poz.pobjeda && poz.iznos == 0, "trebao je biti poraz na ploči");
            zahtijevaj(!igra.isPlocaProsao(), "nije smio proći ploču");
            zahtijevaj(igra.getPlIgPoz() == 3 && igra.getPlLovPoz() == 3, "3:3 (srednja ponuda, Lovac 3 točna)");
            zahtijevaj(poz.podKraj.contains("ploči"), "poruka o ploči");
            zahtijevaj(igra.getKoraci() == 0, "finale se nije smjelo igrati");
            System.out.println("SCENARIJ 2 (uhvaćen na ploči) OK");
        }

        // ---- 3) PORAZ U FINALU: ploča prođe (Lovac netočan), ekipa 0 točnih -> 1 korak, Lovac točan -> poraz ----
        {
            FiksniRandom rnd = new FiksniRandom(0.999);
            VirtualniSat sat = new VirtualniSat();
            FakePoz poz = new FakePoz();
            SoloIgra igra = new SoloIgra(new Pitanja.Bazen(sva, rnd), sat, poz, rnd);
            igra.postaviTezinu(1); igra.postaviTempo(true);
            igra.pokreni();
            vozi("finalniPoraz", igra, sat, poz, rnd);
            System.out.println("[finalniPoraz] izbor=" + igra.getIzbor() + " ulog=" + igra.getUlog() + " koraci=" + igra.getKoraci()
                    + " lovac=" + igra.getFinLovPoz() + " pod=" + poz.podKraj);
            zahtijevaj(poz.gotovo && !poz.pobjeda && poz.iznos == 0, "trebao je biti poraz u finalu");
            zahtijevaj(igra.isPlocaProsao(), "ploča je trebala biti prođena");
            zahtijevaj(igra.getIzbor() == 2 && igra.getUlog() > igra.getPojedTocnih() * 500, "viša ponuda > zarađeno");
            zahtijevaj(igra.getEkipaTocnih() == 0 && igra.getKoraci() == 1, "1 korak");
            zahtijevaj(igra.getFinLovPoz() >= 1, "Lovac je morao stići 1 korak");
            zahtijevaj(poz.podKraj.contains("završnoj potjeri"), "poruka o finalu");
            System.out.println("SCENARIJ 3 (poraz u finalu) OK");
        }

        // ---- 4) PUSHBACK: Lovac promaši -> igrač točno (Lovcu −1, ostaje 0), zatim Lovac točan -> poraz ----
        {
            FiksniRandom rnd = new FiksniRandom(0.999);
            VirtualniSat sat = new VirtualniSat();
            FakePoz poz = new FakePoz();
            SoloIgra igra = new SoloIgra(new Pitanja.Bazen(sva, rnd), sat, poz, rnd);
            igra.postaviTezinu(1); igra.postaviTempo(true);
            igra.pokreni();
            vozi("pushback", igra, sat, poz, rnd);
            System.out.println("[pushback] pushbacka=" + poz.pushbacka + " koraci=" + igra.getKoraci() + " lovac=" + igra.getFinLovPoz());
            zahtijevaj(poz.gotovo && !poz.pobjeda, "kraj");
            zahtijevaj(poz.pushbacka == 1, "točno jedan pushback");
            zahtijevaj(igra.getKoraci() == 1 && igra.getFinLovPoz() == 1, "nakon pushbacka Lovac 0, pa 1 = poraz");
            System.out.println("SCENARIJ 4 (pushback) OK");
        }

        // ---- 5) PRESKAKANJE u pojedinačnoj: 2 preskočena pitanja se ne broje kao točna ----
        {
            FiksniRandom rnd = new FiksniRandom(0.999);
            VirtualniSat sat = new VirtualniSat();
            FakePoz poz = new FakePoz();
            SoloIgra igra = new SoloIgra(new Pitanja.Bazen(sva, rnd), sat, poz, rnd);
            igra.postaviTezinu(1); igra.postaviTempo(true);
            igra.pokreni();
            vozi("preskakanje", igra, sat, poz, rnd);
            System.out.println("[preskakanje] preskoka=" + poz.preskoka + " pojed tocnih=" + igra.getPojedTocnih() + " pitanja=" + poz.pitanja);
            zahtijevaj(poz.preskoka == 2, "2 preskoka");
            zahtijevaj(poz.gotovo, "igra završena");
            zahtijevaj(igra.getPojedTocnih() > 0 && igra.getIzbor() == 1, "nakon preskakanja nastavlja s točnima");
            System.out.println("SCENARIJ 5 (preskakanje) OK");
        }

        System.out.println("SOLO TEST SVE OK");
    }
}
