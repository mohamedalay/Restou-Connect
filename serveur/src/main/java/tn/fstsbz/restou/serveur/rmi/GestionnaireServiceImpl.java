package tn.fstsbz.restou.serveur.rmi;

import tn.fstsbz.restou.commun.exception.RestoException;
import tn.fstsbz.restou.commun.modele.CarteDTO;
import tn.fstsbz.restou.commun.modele.VentesDuJourDTO;
import tn.fstsbz.restou.commun.rmi.AlerteObservateur;
import tn.fstsbz.restou.commun.rmi.GestionnaireService;
import tn.fstsbz.restou.commun.util.Journal;
import tn.fstsbz.restou.serveur.metier.MenuDuJour;
import tn.fstsbz.restou.serveur.metier.RestoService;
import tn.fstsbz.restou.serveur.udp.SuperviseurTourniquets;

import java.rmi.RemoteException;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Objet distant RMI du gestionnaire + gestion des CALLBACKS.
 *
 * Abonnement : abonner / desabonner. Diffusion : chaque observateur est appelé dans
 * un thread séparé (un observateur lent ne bloque ni le serveur ni les autres).
 * Si l'appel échoue (RemoteException : client arrêté, réseau coupé, délai dépassé),
 * l'observateur est considéré MORT et retiré de la liste.
 */
public class GestionnaireServiceImpl implements GestionnaireService,
        RestoService.AlerteListener, SuperviseurTourniquets.Ecouteur {

    @FunctionalInterface
    private interface Notification {
        void envoyer(AlerteObservateur o) throws RemoteException;
    }

    private final RestoService resto;
    private final MenuDuJour menu;
    private final CopyOnWriteArrayList<AlerteObservateur> observateurs = new CopyOnWriteArrayList<>();
    private final ExecutorService diffuseur = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "rmi-callback");
        t.setDaemon(true);
        return t;
    });

    public GestionnaireServiceImpl(RestoService resto, MenuDuJour menu) {
        this.resto = resto;
        this.menu = menu;
    }

    // ----- méthodes distantes -----

    @Override
    public CarteDTO creerCarte(String numero, long soldeInitialMillimes) throws RemoteException, RestoException {
        return resto.creerCarte(numero, soldeInitialMillimes);
    }

    @Override
    public CarteDTO recharger(String numero, long montantMillimes) throws RemoteException, RestoException {
        return resto.recharger(numero, montantMillimes);
    }

    @Override
    public void publierMenu(String texte) throws RemoteException, RestoException {
        menu.publier(texte);
    }

    @Override
    public VentesDuJourDTO ventesDuJour() throws RemoteException {
        return resto.ventesDuJour();
    }

    @Override
    public void abonner(AlerteObservateur observateur) throws RemoteException {
        if (observateur != null && observateurs.addIfAbsent(observateur)) {
            Journal.info("RMI", "Observateur abonné (total " + observateurs.size() + ")");
        }
    }

    @Override
    public void desabonner(AlerteObservateur observateur) throws RemoteException {
        if (observateurs.remove(observateur)) {
            Journal.info("RMI", "Observateur désabonné (total " + observateurs.size() + ")");
        }
    }

    // ----- événements internes -> callbacks -----

    @Override
    public void soldeFaible(String numero, long soldeMillimes) {
        Journal.warn("ALERTE", "Solde faible : carte " + numero + " (" + soldeMillimes + " millimes)");
        diffuser(o -> o.soldeFaible(numero, soldeMillimes));
    }

    @Override
    public void horsLigne(String idTourniquet) {
        diffuser(o -> o.tourniquetHorsLigne(idTourniquet));
    }

    @Override
    public void enLigne(String idTourniquet) {
        // rien à notifier : l'événement est déjà journalisé par le superviseur
    }

    private void diffuser(Notification n) {
        for (AlerteObservateur o : observateurs) {
            diffuseur.execute(() -> {
                try {
                    n.envoyer(o);
                } catch (RemoteException e) {
                    observateurs.remove(o);
                    Journal.warn("RMI", "Observateur mort retiré (" + e.getClass().getSimpleName()
                            + ") ; restent " + observateurs.size());
                }
            });
        }
    }

    public int nombreObservateurs() {
        return observateurs.size();
    }

    public void arreter() {
        diffuseur.shutdownNow();
    }
}
