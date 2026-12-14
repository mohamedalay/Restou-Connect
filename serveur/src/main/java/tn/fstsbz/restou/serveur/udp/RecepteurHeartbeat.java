package tn.fstsbz.restou.serveur.udp;

import tn.fstsbz.restou.commun.util.Journal;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

/**
 * Reçoit les datagrammes UDP "HEARTBEAT <idTourniquet>" (UTF-8, un par datagramme).
 *
 * DÉLAI DE RÉCEPTION (A2) : setSoTimeout(1000) => receive() ne bloque jamais plus
 * d'une seconde. Si un datagramme est perdu (UDP n'assure rien), la boucle continue ;
 * c'est le SuperviseurTourniquets qui conclut "hors ligne" après 6 s de silence.
 */
public class RecepteurHeartbeat implements AutoCloseable {
    private static final Pattern FORMAT_ID = Pattern.compile("[A-Za-z0-9_-]{1,20}");

    private final DatagramSocket socket;
    private final SuperviseurTourniquets superviseur;
    private final boolean logChaque;
    private volatile boolean arret;

    public RecepteurHeartbeat(int port, SuperviseurTourniquets superviseur, boolean logChaque) throws SocketException {
        this.socket = new DatagramSocket(port);
        this.socket.setSoTimeout(1000);
        this.superviseur = superviseur;
        this.logChaque = logChaque;
    }

    public int getPort() {
        return socket.getLocalPort();
    }

    public void demarrer() {
        Thread t = new Thread(this::boucle, "udp-heartbeat");
        t.setDaemon(true);
        t.start();
        Journal.info("UDP", "Récepteur heartbeat en écoute sur le port " + getPort());
    }

    private void boucle() {
        byte[] tampon = new byte[256];
        while (!arret) {
            DatagramPacket paquet = new DatagramPacket(tampon, tampon.length);
            try {
                socket.receive(paquet);
            } catch (SocketTimeoutException e) {
                continue; // rien reçu pendant 1 s : on boucle (pas de blocage)
            } catch (IOException e) {
                if (!arret) Journal.erreur("UDP", "réception : " + e.getMessage());
                continue;
            }
            String message = new String(paquet.getData(), 0, paquet.getLength(), StandardCharsets.UTF_8).trim();
            String[] p = message.split("\\s+");
            if (p.length == 2 && p[0].equals("HEARTBEAT") && FORMAT_ID.matcher(p[1]).matches()) {
                if (logChaque) Journal.info("UDP", "heartbeat de " + p[1] + " (" + paquet.getAddress().getHostAddress() + ")");
                superviseur.heartbeatRecu(p[1]);
            } else {
                Journal.warn("UDP", "datagramme invalide ignoré : [" + message + "]");
            }
        }
    }

    @Override
    public void close() {
        arret = true;
        socket.close();
    }
}
