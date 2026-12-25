package hr.potjera.solo;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Random;

import hr.potjera.Json;

/** Pitanja za solo igru: učitavanje iz kviz_podaci.json i bazen pitanja s 3 ponuđena odgovora (A/B/C). */
public final class Pitanja {
    public static class Pitanje {
        public String id, q, a;
        public String[] opts;
    }

    /** Pitanje spremno za igru: točno 3 opcije, a = indeks točnog odgovora (0..2). */
    public static class Pit {
        public String id, q;
        public String[] opts;
        public int a;
    }

    public static List<Pitanje> ucitaj(String json) {
        List<Pitanje> out = new ArrayList<Pitanje>();
        List<Object> l = Json.list(Json.parse(json));
        if (l == null) return out;
        for (Object o : l) {
            Map<String, Object> m = Json.obj(o);
            if (m == null) continue;
            Pitanje p = new Pitanje();
            p.id = Json.str(m, "id", "");
            p.q = Json.str(m, "q", "");
            p.a = Json.str(m, "a", "");
            List<Object> op = Json.list(m.get("opts"));
            if (op == null || p.q.length() == 0 || p.a.length() == 0) continue;
            ArrayList<String> os = new ArrayList<String>();
            for (Object x : op) if (x instanceof String && !os.contains(x)) os.add((String) x);
            if (os.size() < 3 || !os.contains(p.a)) continue;
            p.opts = os.toArray(new String[0]);
            out.add(p);
        }
        return out;
    }

    /** Bazen: nasumični redoslijed pitanja bez ponavljanja + 2 netočne + točan odgovor, promiješano. */
    public static class Bazen {
        final List<Pitanje> pitanja;
        final Random rnd;
        int[] poredak;
        int idx = 0;

        public Bazen(List<Pitanje> pitanja, Random rnd) {
            this.pitanja = pitanja;
            this.rnd = rnd;
            this.poredak = new int[pitanja.size()];
            noviPoredak();
        }

        public int velicina() { return pitanja == null ? 0 : pitanja.size(); }

        void noviPoredak() {
            for (int i = 0; i < poredak.length; i++) poredak[i] = i;
            for (int i = poredak.length - 1; i > 0; i--) {
                int j = rnd.nextInt(i + 1);
                int t = poredak[i]; poredak[i] = poredak[j]; poredak[j] = t;
            }
            idx = poredak.length;
        }

        public Pit sljedece() {
            if (pitanja == null || pitanja.isEmpty()) return null;
            for (int pokusaj = 0; pokusaj < 60; pokusaj++) {
                if (idx <= 0) noviPoredak();
                Pitanje p = pitanja.get(poredak[--idx]);
                ArrayList<String> krivi = new ArrayList<String>();
                for (String o : p.opts) if (!o.equals(p.a)) krivi.add(o);
                if (krivi.size() < 2) continue;
                Collections.shuffle(krivi, rnd);
                String[] o3 = new String[] { krivi.get(0), krivi.get(1), p.a };
                for (int i = o3.length - 1; i > 0; i--) {
                    int j = rnd.nextInt(i + 1);
                    String t = o3[i]; o3[i] = o3[j]; o3[j] = t;
                }
                Pit q = new Pit();
                q.id = p.id;
                q.q = p.q;
                q.opts = o3;
                for (int i = 0; i < o3.length; i++) if (o3[i].equals(p.a)) q.a = i;
                return q;
            }
            return null;
        }
    }
}
