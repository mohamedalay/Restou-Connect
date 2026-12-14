package tn.fstsbz.restou.commun.rmi;

import tn.fstsbz.restou.commun.exception.RestoException;
import tn.fstsbz.restou.commun.modele.CarteDTO;
import tn.fstsbz.restou.commun.modele.VentesDuJourDTO;

import java.rmi.Remote;
import java.rmi.RemoteException;

/** Interface RMI du gestionnaire (publiée dans le registre RMI du serveur). */
public interface GestionnaireService extends Remote {

    CarteDTO creerCarte(String numero, long soldeInitialMillimes) throws RemoteException, RestoException;

    CarteDTO recharger(String numero, long montantMillimes) throws RemoteException, RestoException;

    void publierMenu(String menu) throws RemoteException, RestoException;

    VentesDuJourDTO ventesDuJour() throws RemoteException;

    /** Abonnement aux alertes (le serveur rappellera l'observateur). */
    void abonner(AlerteObservateur observateur) throws RemoteException;

    void desabonner(AlerteObservateur observateur) throws RemoteException;
}
