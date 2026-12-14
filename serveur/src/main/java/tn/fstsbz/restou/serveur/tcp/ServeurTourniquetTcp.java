package tn.fstsbz.restou.serveur.tcp;

import tn.fstsbz.restou.commun.exception.RestoException;
import tn.fstsbz.restou.commun.util.Journal;
import tn.fstsbz.restou.serveur.metier.RestoService;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Serveur TCP des tourniquets.
 *
 * PROTOCOLE (texte, UTF-8, une commande = une ligne terminée par '\n' ; '\r\n' toléré) :
 *   Requête  : PASSAGE <carte>
 *   Réponse  : OK
 *              ERR <motif>
 *   Motifs   : COMMANDE_VIDE, COMMANDE_INCONNUE, ARGUMENT_MANQUANT, ARGUMENT_EN_TROP,
 *              ARGUMENT_INVALIDE (format de carte), CARTE_INCONNUE, AUCUN_TICKET,
 *              LIGNE_TROP_LONGUE (> 256 caractères : réponse puis fermeture), ERREUR_INTERNE
 *   Une connexion peut enchaîner plusieurs commandes. Fin de flux (le client ferme) :
 *   la connexion est fermée proprement. Inactivité > tcp.inactivite.ms : fermeture.
 *
 * Concurrence : un thread accepte les connexions ; chaque client est servi par un
 * thread d'un pool de taille fixe.
 */
public class ServeurTourniquetTcp implements AutoCloseable {
    static final int LIGNE_MAX = 256;

    private final ServerSocket serveur;
    private final ExecutorService pool;
    private final RestoService resto;
    private final int inactiviteMs;
    private volatile boolean arret;

    public ServeurTourniquetTcp(int port, RestoService resto, int taillePool, int inactiviteMs) throws IOException {
        this.serveur = new ServerSocket(port);
        this.pool = Executors.newFixedThreadPool(taillePool);
        this.resto = resto;
        this.inactiviteMs = inactiviteMs;
    }

    public int getPort() {
        return serveur.getLocalPort();
    }

    public void demarrer() {
        Thread t = new Thread(this::boucleAcceptation, "tcp-accept");
        t.setDaemon(true);
        t.start();
        Journal.info("TCP", "Serveur tourniquet en écoute sur le port " + getPort());
    }

    private void boucleAcceptation() {
        while (!arret) {
            try {
                Socket s = serveur.accept();
                pool.execute(() -> servirClient(s));
            } catch (SocketException e) {
                if (!arret) Journal.erreur("TCP", "accept : " + e.getMessage());
                return;
            } catch (IOException e) {
                Journal.erreur("TCP", "accept : " + e.getMessage());
            }
        }
    }

    private void servirClient(Socket s) {
        String client = String.valueOf(s.getRemoteSocketAddress());
        Journal.info("TCP", "Connexion de " + client);
        try (Socket socket = s;
             BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
             BufferedWriter out = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8))) {
            socket.setSoTimeout(inactiviteMs);
            socket.setTcpNoDelay(true);
            while (true) {
                String ligne;
                try {
                    ligne = lireLigne(in);
                } catch (LigneTropLongue e) {
                    repondre(out, "ERR LIGNE_TROP_LONGUE");
                    Journal.warn("TCP", client + " ligne > " + LIGNE_MAX + " caractères : connexion fermée");
                    return;
                }
                if (ligne == null) {
                    Journal.info("TCP", client + " fin de flux : connexion fermée");
                    return;
                }
                String reponse = traiter(ligne);
                Journal.info("TCP", client + " [" + ligne.trim() + "] -> " + reponse);
                repondre(out, reponse);
            }
        } catch (SocketTimeoutException e) {
            Journal.info("TCP", client + " inactif : connexion fermée");
        } catch (IOException e) {
            Journal.warn("TCP", client + " erreur d'E/S : " + e.getMessage());
        }
    }

    /** Traduit une ligne reçue en réponse du protocole. Visible pour les tests. */
    String traiter(String ligne) {
        String t = ligne.trim();
        if (t.isEmpty()) return "ERR COMMANDE_VIDE";
        String[] p = t.split("\\s+");
        if (!p[0].equalsIgnoreCase("PASSAGE")) return "ERR COMMANDE_INCONNUE";
        if (p.length < 2) return "ERR ARGUMENT_MANQUANT";
        if (p.length > 2) return "ERR ARGUMENT_EN_TROP";
        try {
            resto.passage(p[1]);
            return "OK";
        } catch (RestoException e) {
            return "ERR " + e.getCode().name();
        } catch (RuntimeException e) {
            Journal.erreur("TCP", "erreur inattendue : " + e);
            return "ERR ERREUR_INTERNE";
        }
    }

    /** Lit jusqu'à '\n' (max 256 caractères). null = fin de flux (ligne incomplète ignorée). */
    static String lireLigne(BufferedReader in) throws IOException, LigneTropLongue {
        StringBuilder sb = new StringBuilder();
        int c;
        while ((c = in.read()) != -1) {
            if (c == '\n') {
                int n = sb.length();
                if (n > 0 && sb.charAt(n - 1) == '\r') sb.setLength(n - 1);
                return sb.toString();
            }
            if (sb.length() >= LIGNE_MAX) throw new LigneTropLongue();
            sb.append((char) c);
        }
        if (sb.length() > 0) {
            Journal.warn("TCP", "Fin de flux au milieu d'une ligne : ignorée");
        }
        return null;
    }

    /** Écrit avec '\n' explicite (println utiliserait \r\n sous Windows). */
    private static void repondre(BufferedWriter out, String message) throws IOException {
        out.write(message);
        out.write('\n');
        out.flush();
    }

    @Override
    public void close() {
        arret = true;
        try {
            serveur.close();
        } catch (IOException ignored) {
            // rien à faire
        }
        pool.shutdownNow();
        try {
            pool.awaitTermination(1, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    static class LigneTropLongue extends Exception {
        private static final long serialVersionUID = 1L;
    }
}
