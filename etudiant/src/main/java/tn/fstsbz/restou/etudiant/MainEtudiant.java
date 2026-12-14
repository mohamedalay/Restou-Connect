package tn.fstsbz.restou.etudiant;

import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import tn.fstsbz.restou.commun.config.ConfigRestoU;
import tn.fstsbz.restou.commun.util.Journal;
import tn.fstsbz.restou.commun.util.Montants;
import tn.fstsbz.restou.grpc.AcheterTicketReponse;
import tn.fstsbz.restou.grpc.CarteEtat;
import tn.fstsbz.restou.grpc.MenuMessage;

import java.nio.charset.StandardCharsets;
import java.util.Scanner;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/** Console de l'étudiant (client gRPC). */
public class MainEtudiant {
    private static volatile String dernierMenu;
    private static volatile String dateDernierMenu;
    private static volatile boolean actif = true;
    private static ClientGrpc client;
    private static final ScheduledExecutorService PLANIFICATEUR = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "reabonnement-menu");
        t.setDaemon(true);
        return t;
    });

    public static void main(String[] args) {
        ConfigRestoU cfg = ConfigRestoU.charger();
        Journal.init("etudiant", cfg.dossierLogs);
        client = new ClientGrpc(cfg.hoteServeur, cfg.portGrpc, cfg.grpcDelaiMs, cfg.grpcDelaiMenuS);

        try (Scanner clavier = new Scanner(System.in, StandardCharsets.UTF_8)) {
            String carte = identifier(clavier);
            if (carte == null) {
                return;
            }
            abonnerMenus();

            String derniereRequete = null;   // requestId du dernier achat (pour le rejeu)
            boolean continuer = true;
            while (continuer) {
                System.out.println();
                System.out.println("=== RestoU Connect - Espace étudiant (carte " + carte + ") ===");
                System.out.println("1. Consulter mon solde");
                System.out.println("2. Consulter le menu du jour");
                System.out.println("3. Acheter un ticket");
                System.out.println("4. Rejouer la dernière demande d'achat (même requestId)");
                System.out.println("5. Changer de carte");
                System.out.println("0. Quitter");
                System.out.print("Votre choix : ");
                if (!clavier.hasNextLine()) break;
                switch (clavier.nextLine().trim()) {
                    case "1" -> consulter(carte);
                    case "2" -> afficherMenu();
                    case "3" -> {
                        derniereRequete = UUID.randomUUID().toString();
                        acheter(carte, derniereRequete);
                    }
                    case "4" -> {
                        if (derniereRequete == null) {
                            System.out.println("Aucun achat à rejouer : faites d'abord l'option 3.");
                        } else {
                            System.out.println("Rejeu du requestId " + derniereRequete);
                            acheter(carte, derniereRequete);
                        }
                    }
                    case "5" -> {
                        String nouvelle = identifier(clavier);
                        if (nouvelle != null) {
                            carte = nouvelle;
                            derniereRequete = null;
                        }
                    }
                    case "0" -> continuer = false;
                    default -> System.out.println("Choix inconnu.");
                }
            }
        } finally {
            actif = false;
            PLANIFICATEUR.shutdownNow();
            client.close();
        }
    }

    /** Demande la carte et vérifie qu'elle existe (NOT_FOUND => on redemande). */
    private static String identifier(Scanner clavier) {
        while (true) {
            System.out.print("Numéro de carte (vide pour quitter) : ");
            if (!clavier.hasNextLine()) return null;
            String saisie = clavier.nextLine().trim();
            if (saisie.isEmpty()) return null;
            try {
                CarteEtat etat = client.consulter(saisie);
                System.out.println("Bonjour ! Carte reconnue.");
                return etat.getNumeroCarte();
            } catch (StatusRuntimeException e) {
                System.out.println(message(e));
                if (e.getStatus().getCode() == Status.Code.UNAVAILABLE
                        || e.getStatus().getCode() == Status.Code.DEADLINE_EXCEEDED) {
                    return null;
                }
            }
        }
    }

    private static void consulter(String carte) {
        try {
            afficherEtat(client.consulter(carte));
        } catch (StatusRuntimeException e) {
            System.out.println(message(e));
        }
    }

    private static void acheter(String carte, String requestId) {
        try {
            AcheterTicketReponse r = client.acheter(carte, requestId);
            System.out.println(r.getMessage());
            afficherEtat(r.getCarte());
            if (r.getSoldeFaible()) {
                System.out.println("/!\\ ATTENTION : votre solde est faible, pensez à recharger votre carte.");
            }
        } catch (StatusRuntimeException e) {
            System.out.println(message(e));
        }
    }

    private static void afficherEtat(CarteEtat e) {
        System.out.println("Solde : " + Montants.formater(e.getSoldeMillimes())
                + " | tickets achetés aujourd'hui : " + e.getAchatsAujourdhui() + "/" + e.getLimiteJournaliere()
                + " | tickets valides non utilisés : " + e.getTicketsValides());
    }

    private static void afficherMenu() {
        if (dernierMenu == null) {
            System.out.println("Aucun menu publié pour le moment (vous le recevrez dès sa publication).");
        } else {
            System.out.println("Menu du jour (publié le " + dateDernierMenu + ") : " + dernierMenu);
        }
    }

    // ---------- flux SuivreMenus ----------

    private static void abonnerMenus() {
        client.suivreMenus(MainEtudiant::menuRecu, MainEtudiant::fluxTermine);
    }

    private static void menuRecu(MenuMessage m) {
        if (m.getDatePublication().equals(dateDernierMenu)) return; // doublon après reconnexion
        dernierMenu = m.getMenu();
        dateDernierMenu = m.getDatePublication();
        Journal.info("MENU", "Menu reçu : " + m.getMenu());
        System.out.println("\n>>> MENU DU JOUR REÇU : " + m.getMenu());
    }

    private static void fluxTermine(Status statut) {
        if (!actif) return;
        Journal.warn("MENU", "Flux des menus interrompu (" + statut.getCode() + "). Nouvelle tentative dans 3 s.");
        PLANIFICATEUR.schedule(() -> {
            if (actif) abonnerMenus();
        }, 3, TimeUnit.SECONDS);
    }

    /** Message métier lisible pour chaque code gRPC. */
    private static String message(StatusRuntimeException e) {
        String d = e.getStatus().getDescription() == null ? "" : e.getStatus().getDescription();
        return switch (e.getStatus().getCode()) {
            case NOT_FOUND -> "Carte introuvable : " + d;
            case INVALID_ARGUMENT -> "Requête invalide : " + d;
            case FAILED_PRECONDITION -> "Achat refusé : " + d;
            case DEADLINE_EXCEEDED -> "Délai dépassé : le serveur n'a pas répondu à temps.";
            case UNAVAILABLE -> "Serveur indisponible : vérifiez qu'il est lancé.";
            default -> "Erreur " + e.getStatus().getCode() + " : " + d;
        };
    }
}
