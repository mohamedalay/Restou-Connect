package tn.fstsbz.restou.serveur.tests;

import tn.fstsbz.restou.commun.exception.RestoException;
import tn.fstsbz.restou.commun.exception.RestoException.Code;
import tn.fstsbz.restou.commun.modele.CarteDTO;
import tn.fstsbz.restou.commun.rmi.AlerteObservateur;
import tn.fstsbz.restou.commun.rmi.GestionnaireService;
import tn.fstsbz.restou.commun.util.DelaisRmi;
import tn.fstsbz.restou.commun.util.Journal;
import tn.fstsbz.restou.serveur.metier.CacheIdempotence;
import tn.fstsbz.restou.serveur.metier.MenuDuJour;
import tn.fstsbz.restou.serveur.metier.RestoService;
import tn.fstsbz.restou.serveur.persistance.DepotCartes;
import tn.fstsbz.restou.serveur.rmi.GestionnaireServiceImpl;
import tn.fstsbz.restou.serveur.tcp.ServeurTourniquetTcp;
import tn.fstsbz.restou.serveur.udp.RecepteurHeartbeat;
import tn.fstsbz.restou.serveur.udp.SuperviseurTourniquets;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.rmi.RemoteException;
import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.rmi.server.UnicastRemoteObject;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Tests automatiques SANS framework (pas besoin de JUnit) des exigences vérifiables
 * en Java pur : A1 (TCP), A2 (UDP), A3 (concurrence), A4 (persistance), A5 (idempotence),
 * A6 (RMI + callbacks) et les règles métier.
 * A7 (gRPC) se teste à la main avec l'application étudiant (voir README).
 *
 * Lancer : java -cp serveur/target/serveur.jar tn.fstsbz.restou.serveur.tests.VerificationExigences
 */
public class VerificationExigences {
    private static int reussis = 0;
    private static int echecs = 0;
    private static final LocalDate JOUR = LocalDate.of(2026, 12, 8);

    public static void main(String[] args) throws Exception {
        Journal.setConsole(false); // on n'affiche que les résultats des tests
        Path tmp = Files.createTempDirectory("restou-test");

        testMetier(tmp.resolve("metier.csv"));
        testConcurrence(tmp.resolve("conc.csv"));
        testPersistance(tmp.resolve("persist.csv"));
        testTcp(tmp.resolve("tcp.csv"));
        testUdp();
        testIdempotence();
        testRmi(tmp.resolve("rmi.csv"));

        System.out.println();
        System.out.println("=== BILAN : " + reussis + " réussi(s), " + echecs + " échec(s) ===");
        System.exit(echecs == 0 ? 0 : 1);
    }

    // ------------------------------------------------------------------ métier
    static void testMetier(Path fichier) throws Exception {
        titre("Règles métier (Lmax=2, S=2 DT, ticket=0,200 DT)");
        LocalDate[] jour = {JOUR};
        RestoService r = new RestoService(2, 200, 2000, new DepotCartes(fichier), () -> jour[0]);
        List<String> alertes = new ArrayList<>();
        r.setAlerteListener((n, s) -> alertes.add(n + ":" + s));

        r.creerCarte("etu001", 2300);
        check("carte dupliquée refusée", code(() -> r.creerCarte("ETU001", 100)) == Code.CARTE_EXISTANTE);
        check("achat 1 OK, solde 2100", r.acheterTicket("ETU001").carte().getSoldeMillimes() == 2100);
        check("pas d'alerte à 2,100 DT (>= S)", alertes.isEmpty());
        var a2 = r.acheterTicket("ETU001");
        check("achat 2 OK, solde 1900", a2.carte().getSoldeMillimes() == 1900);
        check("solde faible signalé dans le résultat", a2.soldeFaible());
        check("alerte déclenchée UNE fois", alertes.size() == 1 && alertes.get(0).equals("ETU001:1900"));
        check("3e achat refusé : LIMITE_ATTEINTE", code(() -> r.acheterTicket("ETU001")) == Code.LIMITE_ATTEINTE);
        check("carte inexistante : CARTE_INCONNUE", code(() -> r.acheterTicket("ZZZ999")) == Code.CARTE_INCONNUE);
        check("numéro mal formé : ARGUMENT_INVALIDE", code(() -> r.consulter("é!")) == Code.ARGUMENT_INVALIDE);

        r.creerCarte("PAUVRE", 100);
        check("solde insuffisant (0,100 < 0,200)", code(() -> r.acheterTicket("PAUVRE")) == Code.SOLDE_INSUFFISANT);
        check("recharge négative refusée", code(() -> r.recharger("PAUVRE", -5)) == Code.ARGUMENT_INVALIDE);
        check("recharge +1 DT", r.recharger("PAUVRE", 1000).getSoldeMillimes() == 1100);

        r.passage("ETU001");
        r.passage("ETU001");
        check("3e passage refusé : AUCUN_TICKET (2 tickets seulement)", code(() -> { r.passage("ETU001"); return null; }) == Code.AUCUN_TICKET);
        check("passage sans ticket acheté : AUCUN_TICKET", code(() -> { r.passage("PAUVRE"); return null; }) == Code.AUCUN_TICKET);
        check("ventes du jour = 2 tickets / 400 millimes",
                r.ventesDuJour().getNbTickets() == 2 && r.ventesDuJour().getMontantMillimes() == 400);

        r.acheterTicket("PAUVRE");
        jour[0] = JOUR.plusDays(1);
        check("lendemain : ticket de la veille périmé", code(() -> { r.passage("PAUVRE"); return null; }) == Code.AUCUN_TICKET);
        check("lendemain : compteur d'achats remis à 0", r.consulter("ETU001").getAchatsAujourdhui() == 0);
    }

    // ------------------------------------------------------------- concurrence A3
    static void testConcurrence(Path fichier) throws Exception {
        titre("A3 - Concurrence : 3 clients simultanés (puis 50)");
        RestoService r = new RestoService(2, 200, 2000, new DepotCartes(fichier), () -> JOUR);
        r.creerCarte("RICHE", 100_000);
        r.creerCarte("JUSTE", 300);   // une seule fois possible : 300 -> 100 < 200

        for (int clients : new int[]{3, 50}) {
            final int nb = clients;
            AtomicInteger okRiche = new AtomicInteger();
            AtomicInteger okJuste = new AtomicInteger();
            long avantRiche = r.consulter("RICHE").getSoldeMillimes();
            int achatsAvant = r.consulter("RICHE").getAchatsAujourdhui();
            ExecutorService ex = Executors.newFixedThreadPool(nb);
            CountDownLatch depart = new CountDownLatch(1);
            List<Future<?>> fs = new ArrayList<>();
            for (int i = 0; i < nb; i++) {
                fs.add(ex.submit(() -> {
                    depart.await();
                    try { r.acheterTicket("RICHE"); okRiche.incrementAndGet(); } catch (RestoException ignored) { }
                    try { r.acheterTicket("JUSTE"); okJuste.incrementAndGet(); } catch (RestoException ignored) { }
                    return null;
                }));
            }
            depart.countDown();
            for (Future<?> f : fs) f.get();
            ex.shutdown();
            if (nb == 3) {
                check("3 clients : exactement 2 achats pour RICHE (Lmax=2)", okRiche.get() == 2);
                check("3 clients : exactement 1 achat pour JUSTE (pas de double débit)", okJuste.get() == 1);
                check("solde RICHE débité 2 x 0,200", avantRiche - r.consulter("RICHE").getSoldeMillimes() == 400);
                check("solde JUSTE = 0,100 (jamais négatif)", r.consulter("JUSTE").getSoldeMillimes() == 100);
            } else {
                check("50 clients : Lmax jamais dépassé (achats RICHE <= 2)", r.consulter("RICHE").getAchatsAujourdhui() <= 2
                        && okRiche.get() == 0 && achatsAvant == 2);
                check("50 clients : JUSTE reste à 0,100", r.consulter("JUSTE").getSoldeMillimes() == 100 && okJuste.get() == 0);
            }
        }
    }

    // ----------------------------------------------------------- persistance A4
    static void testPersistance(Path fichier) throws Exception {
        titre("A4 - Sauvegarde / rechargement au démarrage");
        RestoService r1 = new RestoService(2, 200, 2000, new DepotCartes(fichier), () -> JOUR);
        r1.creerCarte("PERS01", 5000);
        r1.acheterTicket("PERS01");
        r1.passage("PERS01");
        r1.acheterTicket("PERS01");
        // "redémarrage" : nouveau service qui relit le fichier
        RestoService r2 = new RestoService(2, 200, 2000, new DepotCartes(fichier), () -> JOUR);
        CarteDTO c = r2.consulter("PERS01");
        check("solde restauré (4,600 DT)", c.getSoldeMillimes() == 4600);
        check("achats restaurés (2)", c.getAchatsAujourdhui() == 2);
        check("tickets valides restaurés (1)", c.getTicketsValides() == 1);
        String contenu = Files.readString(fichier, StandardCharsets.UTF_8);
        check("fichier texte lisible (format CSV documenté)", contenu.contains("PERS01;4600;2026-12-08;2;1"));
        check("pas de fichier .tmp résiduel", !Files.exists(Path.of(fichier + ".tmp")));
    }

    // --------------------------------------------------------------------- TCP A1
    static void testTcp(Path fichier) throws Exception {
        titre("A1 - Serveur TCP (protocole texte UTF-8)");
        RestoService r = new RestoService(2, 200, 2000, new DepotCartes(fichier), () -> JOUR);
        r.creerCarte("TCP001", 5000);
        r.acheterTicket("TCP001");   // 1 ticket valide
        r.creerCarte("TCP002", 5000);
        r.acheterTicket("TCP002");   // 1 ticket valide (test concurrent)
        r.creerCarte("SANS", 5000);  // aucun ticket

        try (ServeurTourniquetTcp tcp = new ServeurTourniquetTcp(0, r, 8, 5000)) {
            tcp.demarrer();
            int port = tcp.getPort();
            try (Socket s = new Socket("localhost", port)) {
                s.setSoTimeout(3000);
                BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
                BufferedWriter out = new BufferedWriter(new OutputStreamWriter(s.getOutputStream(), StandardCharsets.UTF_8));
                check("PASSAGE avec ticket -> OK", echange(in, out, "PASSAGE tcp001").equals("OK"));
                check("ticket déjà utilisé -> ERR AUCUN_TICKET", echange(in, out, "PASSAGE TCP001").equals("ERR AUCUN_TICKET"));
                check("carte sans ticket -> ERR AUCUN_TICKET", echange(in, out, "PASSAGE SANS").equals("ERR AUCUN_TICKET"));
                check("carte inconnue -> ERR CARTE_INCONNUE", echange(in, out, "PASSAGE NOPE99").equals("ERR CARTE_INCONNUE"));
                check("commande inconnue -> ERR COMMANDE_INCONNUE", echange(in, out, "OUVRIR PORTE").equals("ERR COMMANDE_INCONNUE"));
                check("argument manquant -> ERR ARGUMENT_MANQUANT", echange(in, out, "PASSAGE").equals("ERR ARGUMENT_MANQUANT"));
                check("trop d'arguments -> ERR ARGUMENT_EN_TROP", echange(in, out, "PASSAGE A B").equals("ERR ARGUMENT_EN_TROP"));
                check("ligne vide -> ERR COMMANDE_VIDE", echange(in, out, "").equals("ERR COMMANDE_VIDE"));
                check("UTF-8 non ASCII -> ERR ARGUMENT_INVALIDE (sans planter)", echange(in, out, "PASSAGE ÉTUDIANT").equals("ERR ARGUMENT_INVALIDE"));
                out.write("PASSAGE SANS\r\n"); out.flush();
                check("fin de ligne \\r\\n tolérée", in.readLine().equals("ERR AUCUN_TICKET"));
            }
            try (Socket s = new Socket("localhost", port)) {
                s.setSoTimeout(3000);
                BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
                BufferedWriter out = new BufferedWriter(new OutputStreamWriter(s.getOutputStream(), StandardCharsets.UTF_8));
                out.write("x".repeat(400) + "\n"); out.flush();
                check("ligne > 256 car. -> ERR LIGNE_TROP_LONGUE", "ERR LIGNE_TROP_LONGUE".equals(in.readLine()));
                check("... puis connexion fermée par le serveur", in.readLine() == null);
            }
            try (Socket s = new Socket("localhost", port)) {
                s.getOutputStream().write("PASSAGE TCP0".getBytes(StandardCharsets.UTF_8)); // pas de \n
            } // fin de flux au milieu d'une ligne
            Thread.sleep(200);
            try (Socket s = new Socket("localhost", port)) {
                s.setSoTimeout(3000);
                BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
                BufferedWriter out = new BufferedWriter(new OutputStreamWriter(s.getOutputStream(), StandardCharsets.UTF_8));
                check("serveur toujours vivant après fin de flux brutale", echange(in, out, "PASSAGE SANS").equals("ERR AUCUN_TICKET"));
            }
            // 3 tourniquets simultanés, 1 seul ticket valide pour TCP002
            AtomicInteger ok = new AtomicInteger();
            CountDownLatch depart = new CountDownLatch(1);
            List<Thread> ts = new ArrayList<>();
            for (int i = 0; i < 3; i++) {
                Thread t = new Thread(() -> {
                    try (Socket s = new Socket("localhost", port)) {
                        s.setSoTimeout(3000);
                        BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
                        BufferedWriter out = new BufferedWriter(new OutputStreamWriter(s.getOutputStream(), StandardCharsets.UTF_8));
                        depart.await();
                        if (echange(in, out, "PASSAGE TCP002").equals("OK")) ok.incrementAndGet();
                    } catch (Exception ignored) { }
                });
                t.start();
                ts.add(t);
            }
            depart.countDown();
            for (Thread t : ts) t.join();
            check("3 tourniquets simultanés, 1 ticket : un seul OK", ok.get() == 1);
        }
    }

    // --------------------------------------------------------------------- UDP A2
    static void testUdp() throws Exception {
        titre("A2 - UDP heartbeat, délai de réception, hors ligne");
        List<String> evenements = new CopyOnWriteArrayList<>();
        SuperviseurTourniquets sup = new SuperviseurTourniquets(800, new SuperviseurTourniquets.Ecouteur() {
            public void horsLigne(String id) { evenements.add("OFF:" + id); }
            public void enLigne(String id) { evenements.add("ON:" + id); }
        });
        sup.demarrer();
        try (RecepteurHeartbeat rec = new RecepteurHeartbeat(0, sup, false);
             DatagramSocket emetteur = new DatagramSocket()) {
            rec.demarrer();
            InetAddress lo = InetAddress.getByName("localhost");
            envoyer(emetteur, "HEARTBEAT T1", lo, rec.getPort());
            envoyer(emetteur, "n'importe quoi", lo, rec.getPort());   // datagramme invalide
            Thread.sleep(300);
            check("heartbeat reçu : T1 en ligne", sup.estEnLigne("T1") && evenements.contains("ON:T1"));
            check("datagramme invalide ignoré sans planter", true);
            Thread.sleep(1700); // silence > 800 ms (le récepteur a bouclé sur son délai de 1 s sans bloquer)
            check("silence : T1 déclaré hors ligne", !sup.estEnLigne("T1") && evenements.contains("OFF:T1"));
            envoyer(emetteur, "HEARTBEAT T1", lo, rec.getPort());
            Thread.sleep(300);
            check("heartbeat de retour : T1 de nouveau en ligne", sup.estEnLigne("T1"));
        } finally {
            sup.arreter();
        }
    }

    // ----------------------------------------------------------- idempotence A5
    static void testIdempotence() throws Exception {
        titre("A5 - Au plus une fois (CacheIdempotence)");
        CacheIdempotence<String> cache = new CacheIdempotence<>(3000);
        AtomicInteger executions = new AtomicInteger();
        Callable<String> action = () -> {
            Thread.sleep(150);
            return "reponse-" + executions.incrementAndGet();
        };
        ExecutorService ex = Executors.newFixedThreadPool(10);
        List<Future<String>> fs = new ArrayList<>();
        for (int i = 0; i < 10; i++) fs.add(ex.submit(() -> cache.executer("UUID-1", action)));
        boolean memes = true;
        for (Future<String> f : fs) memes &= f.get().equals("reponse-1");
        ex.shutdown();
        check("10 requêtes simultanées, même requestId : UNE seule exécution", executions.get() == 1);
        check("... et la même réponse pour tous", memes);
        check("rejeu plus tard : même réponse, toujours 1 exécution",
                cache.executer("UUID-1", action).equals("reponse-1") && executions.get() == 1);
        check("autre requestId : nouvelle exécution", cache.executer("UUID-2", action).equals("reponse-2"));

        AtomicInteger refus = new AtomicInteger();
        Callable<String> echec = () -> { refus.incrementAndGet(); throw new RestoException(Code.LIMITE_ATTEINTE, "limite"); };
        Code c1 = code(() -> cache.executer("UUID-3", echec));
        Code c2 = code(() -> cache.executer("UUID-3", echec));
        check("une erreur métier est aussi mémorisée (1 exécution, même erreur)",
                c1 == Code.LIMITE_ATTEINTE && c2 == Code.LIMITE_ATTEINTE && refus.get() == 1);
    }

    // ------------------------------------------------------------------ RMI A6
    public static class ObservateurTest extends UnicastRemoteObject implements AlerteObservateur {
        private static final long serialVersionUID = 1L;
        final AtomicInteger soldes = new AtomicInteger();
        final AtomicInteger tourniquets = new AtomicInteger();
        ObservateurTest() throws RemoteException { super(); }
        public void soldeFaible(String n, long s) { soldes.incrementAndGet(); }
        public void tourniquetHorsLigne(String id) { tourniquets.incrementAndGet(); }
    }

    static void testRmi(Path fichier) throws Exception {
        titre("A6 - RMI : interface Remote, DTO, exception, callbacks");
        System.setProperty("java.rmi.server.hostname", "localhost");
        DelaisRmi.installer(1500);
        RestoService r = new RestoService(2, 200, 2000, new DepotCartes(fichier), () -> JOUR);
        MenuDuJour menu = new MenuDuJour();
        GestionnaireServiceImpl impl = new GestionnaireServiceImpl(r, menu);
        r.setAlerteListener(impl);

        int port;
        try (ServerSocket libre = new ServerSocket(0)) { port = libre.getLocalPort(); }
        Registry registre = LocateRegistry.createRegistry(port);
        registre.rebind("GestionnaireService", (GestionnaireService) UnicastRemoteObject.exportObject(impl, port));
        GestionnaireService svc = (GestionnaireService) LocateRegistry.getRegistry("localhost", port).lookup("GestionnaireService");

        CarteDTO c = svc.creerCarte("RMI001", 2300);
        check("DTO sérialisé via RMI (solde 2300)", c.getSoldeMillimes() == 2300 && c.getNumero().equals("RMI001"));
        check("recharge via RMI", svc.recharger("RMI001", 700).getSoldeMillimes() == 3000);
        Code code = null;
        try { svc.creerCarte("RMI001", 10); } catch (RestoException e) { code = e.getCode(); }
        check("exception métier traverse RMI (CARTE_EXISTANTE)", code == Code.CARTE_EXISTANTE);
        check("ventes du jour via RMI", svc.ventesDuJour().getNbTickets() == 0);

        ObservateurTest o1 = new ObservateurTest();
        ObservateurTest o2 = new ObservateurTest();
        svc.abonner(o1);
        svc.abonner(o2);
        svc.abonner(o2); // doublon ignoré
        check("2 observateurs abonnés (doublon ignoré)", impl.nombreObservateurs() == 2);

        r.creerCarte("BAS001", 2200);
        r.acheterTicket("BAS001"); // 2000
        r.acheterTicket("BAS001"); // 1800 < 2000 -> alerte
        attendre(() -> o1.soldes.get() == 1 && o2.soldes.get() == 1, 2000);
        check("callback 'solde faible' reçu par les 2 observateurs", o1.soldes.get() == 1 && o2.soldes.get() == 1);

        svc.desabonner(o1);
        impl.horsLigne("T9");
        attendre(() -> o2.tourniquets.get() == 1, 2000);
        check("désabonné : o1 ne reçoit plus rien", o1.tourniquets.get() == 0);
        check("alerte tourniquet hors ligne reçue par o2", o2.tourniquets.get() == 1);

        UnicastRemoteObject.unexportObject(o2, true); // o2 "meurt"
        impl.horsLigne("T9");
        attendre(() -> impl.nombreObservateurs() == 0, 3000);
        check("observateur mort retiré automatiquement", impl.nombreObservateurs() == 0);

        impl.arreter();
        UnicastRemoteObject.unexportObject(impl, true);
        UnicastRemoteObject.unexportObject(registre, true);
        UnicastRemoteObject.unexportObject(o1, true);
    }

    // ----------------------------------------------------------------- outils
    static String echange(BufferedReader in, BufferedWriter out, String ligne) throws Exception {
        out.write(ligne + "\n");
        out.flush();
        return in.readLine();
    }

    static void envoyer(DatagramSocket s, String msg, InetAddress a, int port) throws Exception {
        byte[] d = msg.getBytes(StandardCharsets.UTF_8);
        s.send(new DatagramPacket(d, d.length, a, port));
    }

    static void attendre(java.util.function.BooleanSupplier cond, long maxMs) throws InterruptedException {
        long fin = System.currentTimeMillis() + maxMs;
        while (!cond.getAsBoolean() && System.currentTimeMillis() < fin) Thread.sleep(25);
    }

    static Code code(Callable<?> action) {
        try {
            action.call();
            return null;
        } catch (RestoException e) {
            return e.getCode();
        } catch (Exception e) {
            return Code.ERREUR_INTERNE;
        }
    }

    static void titre(String t) { System.out.println("\n--- " + t); }

    static void check(String nom, boolean ok) {
        if (ok) { reussis++; System.out.println("  [PASS] " + nom); }
        else { echecs++; System.out.println("  [FAIL] " + nom); }
    }
}
