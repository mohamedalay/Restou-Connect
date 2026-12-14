package tn.fstsbz.restou.gestionnaire;

import tn.fstsbz.restou.commun.rmi.AlerteObservateur;
import tn.fstsbz.restou.commun.util.Journal;
import tn.fstsbz.restou.commun.util.Montants;

import java.rmi.RemoteException;
import java.rmi.server.UnicastRemoteObject;

/** Objet distant exporté PAR LE CLIENT : c'est lui que le serveur rappelle (callback). */
public class ObservateurImpl extends UnicastRemoteObject implements AlerteObservateur {
    private static final long serialVersionUID = 1L;

    public ObservateurImpl() throws RemoteException {
        super(); // exporte l'objet sur un port anonyme
    }

    @Override
    public void soldeFaible(String numeroCarte, long soldeMillimes) {
        Journal.warn("ALERTE", "SOLDE FAIBLE : carte " + numeroCarte + " = " + Montants.formater(soldeMillimes));
        System.out.println("\n*** ALERTE : solde faible pour la carte " + numeroCarte
                + " (" + Montants.formater(soldeMillimes) + ") ***");
    }

    @Override
    public void tourniquetHorsLigne(String idTourniquet) {
        Journal.warn("ALERTE", "TOURNIQUET HORS LIGNE : " + idTourniquet);
        System.out.println("\n*** ALERTE : le tourniquet " + idTourniquet + " est HORS LIGNE ***");
    }
}
