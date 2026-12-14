package tn.fstsbz.restou.commun.rmi;

import java.rmi.Remote;
import java.rmi.RemoteException;

/** Interface du CALLBACK : implémentée côté gestionnaire, appelée par le serveur. */
public interface AlerteObservateur extends Remote {

    /** Un étudiant vient de passer sous le seuil S. */
    void soldeFaible(String numeroCarte, long soldeMillimes) throws RemoteException;

    /** Un tourniquet n'a plus donné signe de vie (heartbeat UDP manquant). */
    void tourniquetHorsLigne(String idTourniquet) throws RemoteException;
}
