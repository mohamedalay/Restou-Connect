package tn.fstsbz.restou.serveur.udp;

import tn.fstsbz.restou.commun.util.Journal;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Mémorise le dernier heartbeat de chaque tourniquet. Un tourniquet silencieux
 * depuis plus de "delaiHorsLigneMs" (6 s) est déclaré HORS LIGNE.
 * On utilise System.nanoTime (horloge monotone, insensible aux changements d'heure).
 */
public class SuperviseurTourniquets {

    public interface Ecouteur {
        void horsLigne(String idTourniquet);
        void enLigne(String idTourniquet);
    }

    private static final class Etat {
        long dernierNs;
        boolean enLigne;
    }

    private final Map<String, Etat> etats = new ConcurrentHashMap<>();
    private final long delaiHorsLigneNs;
    private final Ecouteur ecouteur;
    private final ScheduledExecutorService planificateur;

    public SuperviseurTourniquets(long delaiHorsLigneMs, Ecouteur ecouteur) {
        this.delaiHorsLigneNs = TimeUnit.MILLISECONDS.toNanos(delaiHorsLigneMs);
        this.ecouteur = ecouteur;
        this.planificateur = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "superviseur-tourniquets");
            t.setDaemon(true);
            return t;
        });
    }

    public void demarrer() {
        planificateur.scheduleWithFixedDelay(this::verifier, 500, 500, TimeUnit.MILLISECONDS);
    }

    public void arreter() {
        planificateur.shutdownNow();
    }

    public void heartbeatRecu(String id) {
        Etat e = etats.computeIfAbsent(id, k -> new Etat());
        boolean devientEnLigne;
        synchronized (e) {
            e.dernierNs = System.nanoTime();
            devientEnLigne = !e.enLigne;
            e.enLigne = true;
        }
        if (devientEnLigne) {
            Journal.info("UDP", "Tourniquet " + id + " EN LIGNE");
            ecouteur.enLigne(id);
        }
    }

    public boolean estEnLigne(String id) {
        Etat e = etats.get(id);
        if (e == null) return false;
        synchronized (e) {
            return e.enLigne;
        }
    }

    private void verifier() {
        long maintenant = System.nanoTime();
        for (Map.Entry<String, Etat> entree : etats.entrySet()) {
            Etat e = entree.getValue();
            boolean tombe = false;
            synchronized (e) {
                if (e.enLigne && maintenant - e.dernierNs > delaiHorsLigneNs) {
                    e.enLigne = false;
                    tombe = true;
                }
            }
            if (tombe) {
                Journal.warn("UDP", "Tourniquet " + entree.getKey() + " HORS LIGNE (aucun heartbeat depuis "
                        + TimeUnit.NANOSECONDS.toMillis(delaiHorsLigneNs) + " ms)");
                ecouteur.horsLigne(entree.getKey());
            }
        }
    }
}
