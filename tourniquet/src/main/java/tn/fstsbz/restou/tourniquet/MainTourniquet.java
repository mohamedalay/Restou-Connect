package tn.fstsbz.restou.tourniquet;

import tn.fstsbz.restou.commun.config.ConfigRestoU;
import tn.fstsbz.restou.commun.util.Journal;

import java.nio.charset.StandardCharsets;
import java.util.Scanner;

/** Usage : java -jar tourniquet.jar [idTourniquet]   (par défaut T1) */
public class MainTourniquet {

    public static void main(String[] args) throws Exception {
        String id = args.length > 0 ? args[0] : "T1";
        ConfigRestoU cfg = ConfigRestoU.charger();
        Journal.init("tourniquet-" + id, cfg.dossierLogs);
        Journal.info("TOURNIQUET", id + " démarre : serveur " + cfg.hoteServeur
                + " (TCP " + cfg.portTcp + ", UDP " + cfg.portUdp + ")");

        try (EmetteurHeartbeat heartbeat = new EmetteurHeartbeat(id, cfg.hoteServeur, cfg.portUdp, cfg.heartbeatIntervalleMs);
             ClientTcp tcp = new ClientTcp(cfg.hoteServeur, cfg.portTcp, cfg.tcpDelaiMs);
             Scanner clavier = new Scanner(System.in, StandardCharsets.UTF_8)) {

            heartbeat.demarrer();
            Journal.info("TOURNIQUET", "Heartbeat UDP envoyé toutes les " + cfg.heartbeatIntervalleMs + " ms");

            boolean continuer = true;
            while (continuer) {
                System.out.println();
                System.out.println("=== Tourniquet " + id + " ===");
                System.out.println("1. Passage d'une carte");
                System.out.println("2. Envoyer une commande brute (test de commande invalide)");
                System.out.println("0. Quitter (arrête aussi les heartbeats)");
                System.out.print("Votre choix : ");
                if (!clavier.hasNextLine()) break;
                String choix = clavier.nextLine().trim();
                switch (choix) {
                    case "1" -> {
                        System.out.print("Numéro de carte : ");
                        String carte = clavier.nextLine().trim();
                        afficher(tcp.envoyer("PASSAGE " + carte));
                    }
                    case "2" -> {
                        System.out.print("Commande brute : ");
                        afficher(tcp.envoyer(clavier.nextLine()));
                    }
                    case "0" -> continuer = false;
                    default -> System.out.println("Choix inconnu.");
                }
            }
        }
        Journal.info("TOURNIQUET", id + " arrêté.");
    }

    private static void afficher(String reponse) {
        Journal.info("TOURNIQUET", "Réponse du serveur : " + reponse);
        if (reponse.equals("OK")) {
            System.out.println("[OK] Passage autorisé : la barrière s'ouvre.");
        } else {
            System.out.println("[REFUSÉ] " + reponse);
        }
    }
}
