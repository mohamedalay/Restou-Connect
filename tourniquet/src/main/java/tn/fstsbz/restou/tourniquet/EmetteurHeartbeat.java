package tn.fstsbz.restou.tourniquet;

import tn.fstsbz.restou.commun.util.Journal;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/** Envoie "HEARTBEAT <id>" en UDP toutes les intervalleMs (2 s) : fire-and-forget. */
public class EmetteurHeartbeat implements AutoCloseable {
    private final String id;
    private final String hote;
    private final int port;
    private final int intervalleMs;
    private final ScheduledExecutorService planificateur = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "heartbeat");
        t.setDaemon(true);
        return t;
    });
    private DatagramSocket socket;

    public EmetteurHeartbeat(String id, String hote, int port, int intervalleMs) {
        this.id = id;
        this.hote = hote;
        this.port = port;
        this.intervalleMs = intervalleMs;
    }

    public void demarrer() throws IOException {
        socket = new DatagramSocket();
        byte[] donnees = ("HEARTBEAT " + id).getBytes(StandardCharsets.UTF_8);
        planificateur.scheduleAtFixedRate(() -> {
            try {
                InetAddress adresse = InetAddress.getByName(hote);
                socket.send(new DatagramPacket(donnees, donnees.length, adresse, port));
            } catch (IOException e) {
                Journal.warn("HEARTBEAT", "envoi impossible : " + e.getMessage());
            }
        }, 0, intervalleMs, TimeUnit.MILLISECONDS);
    }

    @Override
    public void close() {
        planificateur.shutdownNow();
        if (socket != null) socket.close();
    }
}
