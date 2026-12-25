package hr.potjera;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.util.List;

/**
 * Desktop ulazna točka za testiranje iste Java jezgre koja ide u Android APK.
 * args: [port] [direktorij-s-datotekama] [test]
 */
public class Glavni {
    public static void main(String[] args) throws Exception {
        int port = args.length > 0 ? Integer.parseInt(args[0]) : 8091;
        final File dir = new File(args.length > 1 ? args[1] : ".");
        boolean test = args.length > 2 && "test".equals(args[2]);

        PotjeraIgra.Resursi res = new PotjeraIgra.Resursi() {
            public byte[] citaj(String ime) throws Exception {
                File f = new File(dir, ime);
                FileInputStream in = new FileInputStream(f);
                try {
                    ByteArrayOutputStream bo = new ByteArrayOutputStream();
                    byte[] buf = new byte[8192];
                    int n;
                    while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
                    return bo.toByteArray();
                } finally { in.close(); }
            }
        };

        List<PotjeraIgra.Pitanje> pitanja = PotjeraIgra.ucitajPitanja(res);
        String ip = "127.0.0.1";
        PotjeraIgra igra = new PotjeraIgra(pitanja, "http://" + ip + ":" + port + "/igrac");
        if (test) {
            igra.SEK_PLOCA_5 = 0.5;
            igra.SEK_PLOCA_PRVI = 3.0;
            igra.SEK_PUSHBACK = 0.5;
            igra.SEK_REVEAL = 0.2;
            igra.SEK_REVEAL_LOVAC = 0.02;
            igra.SEK_REVEAL_PUSH = 0.05;
            igra.SEK_ISHOD = 0.2;
            igra.SEK_PONUDA_PAUZA = 0.15;
            igra.SEK_PRIJED_FINALA = 0.2;
            igra.SEK_BIRANJE_FINALISTE = 3.0;
            PotjeraIgra.TEMPA.put("brzo", new double[]{1.5, 4.0});
            PotjeraIgra.TEZINE.put("legendarni", new double[]{1.0, 0.03, 0.06});
            PotjeraIgra.FIN_TEZINE.put("legendarni", new double[]{1.0, 0.03, 0.06});
        }

        PotjeraServer srv = new PotjeraServer(res, igra, port);
        srv.start();
        System.out.println("PITANJA=" + pitanja.size());
        System.out.println("PORT=" + srv.getPort());
        System.out.println("KOD=" + igra.getKod());
        System.out.println("TV=http://" + ip + ":" + srv.getPort() + "/tv");
        System.out.println("IGRAC=" + igra.urlIgrac);
        System.out.flush();
        // drži JVM živ (sve radne niti su daemon)
        while (true) Thread.sleep(60000);
    }
}
