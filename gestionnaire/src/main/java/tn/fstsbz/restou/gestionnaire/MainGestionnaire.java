package tn.fstsbz.restou.gestionnaire;

import tn.fstsbz.restou.commun.config.ConfigRestoU;
import tn.fstsbz.restou.commun.exception.RestoException;
import tn.fstsbz.restou.commun.modele.CarteDTO;
import tn.fstsbz.restou.commun.modele.VentesDuJourDTO;
import tn.fstsbz.restou.commun.rmi.GestionnaireService;
import tn.fstsbz.restou.commun.util.Constantes;
import tn.fstsbz.restou.commun.util.DelaisRmi;
import tn.fstsbz.restou.commun.util.Journal;
import tn.fstsbz.restou.commun.util.Montants;

import java.nio.charset.StandardCharsets;
import java.rmi.RemoteException;
import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.rmi.server.UnicastRemoteObject;
import java.util.Scanner;

/** Console du gestionnaire (client RMI + réception des alertes par callback). */
public class MainGestionnaire {

    public static void main(String[] args) {
        ConfigRestoU cfg = ConfigRestoU.charger();
        Journal.init("gestionnaire", cfg.dossierLogs);
        System.setProperty("java.rmi.server.hostname", cfg.hoteRmi);
        DelaisRmi.installer(cfg.rmiDelaiMs);

        ObservateurImpl observateur = null;
        GestionnaireService service = null;
        try {
            Registry registre = LocateRegistry.getRegistry(cfg.hoteServeur, cfg.portRmi);
            service = (GestionnaireService) registre.lookup(Constantes.NOM_SERVICE_RMI);
            observateur = new ObservateurImpl();
            service.abonner(observateur);
            Journal.info("GESTIONNAIRE", "Connecté au serveur RMI " + cfg.hoteServeur + ":" + cfg.portRmi
                    + " ; abonné aux alertes.");
        } catch (Exception e) {
            Journal.erreur("GESTIONNAIRE", "Serveur injoignable (" + e.getClass().getSimpleName()
                    + "). Le serveur est-il lancé ? Ports/config corrects ?");
            System.exit(1);
        }

        try (Scanner clavier = new Scanner(System.in, StandardCharsets.UTF_8)) {
            boolean continuer = true;
            while (continuer) {
                System.out.println();
                System.out.println("=== RestoU Connect - Espace gestionnaire ===");
                System.out.println("1. Créer une carte");
                System.out.println("2. Recharger une carte");
                System.out.println("3. Publier le menu du jour");
                System.out.println("4. Consulter les ventes du jour");
                System.out.println("0. Quitter");
                System.out.print("Votre choix : ");
                if (!clavier.hasNextLine()) break;
                String choix = clavier.nextLine().trim();
                try {
                    switch (choix) {
                        case "1" -> {
                            System.out.print("Numéro de carte : ");
                            String numero = clavier.nextLine();
                            System.out.print("Solde initial (DT, ex. 2,300) : ");
                            long solde = Montants.parserDt(clavier.nextLine());
                            CarteDTO c = service.creerCarte(numero, solde);
                            System.out.println("Carte créée -> " + c);
                        }
                        case "2" -> {
                            System.out.print("Numéro de carte : ");
                            String numero = clavier.nextLine();
                            System.out.print("Montant à recharger (DT) : ");
                            long montant = Montants.parserDt(clavier.nextLine());
                            CarteDTO c = service.recharger(numero, montant);
                            System.out.println("Carte rechargée -> " + c);
                        }
                        case "3" -> {
                            System.out.print("Menu du jour (une ligne) : ");
                            service.publierMenu(clavier.nextLine());
                            System.out.println("Menu publié : les étudiants abonnés le reçoivent.");
                        }
                        case "4" -> {
                            VentesDuJourDTO v = service.ventesDuJour();
                            System.out.println("Ventes du " + v.getDate() + " : " + v.getNbTickets()
                                    + " ticket(s), total " + Montants.formater(v.getMontantMillimes()));
                        }
                        case "0" -> continuer = false;
                        default -> System.out.println("Choix inconnu.");
                    }
                } catch (RestoException e) {
                    System.out.println("Refusé : " + e.getMessage() + " [" + e.getCode() + "]");
                } catch (IllegalArgumentException e) {
                    System.out.println("Saisie invalide : " + e.getMessage());
                } catch (RemoteException e) {
                    Journal.erreur("GESTIONNAIRE", "Appel RMI échoué : " + e.getClass().getSimpleName()
                            + " - serveur arrêté ou injoignable ?");
                    System.out.println("Le serveur ne répond pas (délai " + cfg.rmiDelaiMs + " ms).");
                }
            }
        }

        // Désabonnement propre (A6) puis retrait de l'objet exporté pour que la JVM s'arrête
        try {
            service.desabonner(observateur);
        } catch (RemoteException e) {
            Journal.warn("GESTIONNAIRE", "Désabonnement impossible : " + e.getClass().getSimpleName());
        }
        try {
            UnicastRemoteObject.unexportObject(observateur, true);
        } catch (Exception ignored) {
            // déjà retiré
        }
        Journal.info("GESTIONNAIRE", "Au revoir.");
    }
}
