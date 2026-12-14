package tn.fstsbz.restou.serveur;

import io.grpc.Server;
import io.grpc.ServerBuilder;
import tn.fstsbz.restou.commun.config.ConfigRestoU;
import tn.fstsbz.restou.commun.rmi.GestionnaireService;
import tn.fstsbz.restou.commun.util.Constantes;
import tn.fstsbz.restou.commun.util.DelaisRmi;
import tn.fstsbz.restou.commun.util.Journal;
import tn.fstsbz.restou.serveur.grpc.EtudiantGrpcService;
import tn.fstsbz.restou.serveur.metier.MenuDuJour;
import tn.fstsbz.restou.serveur.metier.RestoService;
import tn.fstsbz.restou.serveur.persistance.DepotCartes;
import tn.fstsbz.restou.serveur.rmi.GestionnaireServiceImpl;
import tn.fstsbz.restou.serveur.tcp.ServeurTourniquetTcp;
import tn.fstsbz.restou.serveur.udp.RecepteurHeartbeat;
import tn.fstsbz.restou.serveur.udp.SuperviseurTourniquets;

import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.rmi.server.UnicastRemoteObject;
import java.time.LocalDate;

/** Point d'entrée du serveur : assemble le cœur métier et les 4 canaux de communication. */
public class MainServeur {

    public static void main(String[] args) {
        try {
            ConfigRestoU cfg = ConfigRestoU.charger();
            Journal.init("serveur", cfg.dossierLogs);
            cfg.resume().forEach(l -> Journal.info("CONFIG", l));

            System.setProperty("java.rmi.server.hostname", cfg.hoteRmi);
            DelaisRmi.installer(cfg.rmiDelaiMs);

            DepotCartes depot = new DepotCartes(cfg.fichierCartes);
            RestoService resto = new RestoService(cfg.lmax, cfg.prixTicketMillimes, cfg.seuilMillimes,
                    depot, LocalDate::now);
            MenuDuJour menu = new MenuDuJour();

            GestionnaireServiceImpl rmiImpl = new GestionnaireServiceImpl(resto, menu);
            resto.setAlerteListener(rmiImpl);

            SuperviseurTourniquets superviseur = new SuperviseurTourniquets(cfg.heartbeatHorsLigneMs, rmiImpl);
            superviseur.demarrer();
            RecepteurHeartbeat udp = new RecepteurHeartbeat(cfg.portUdp, superviseur, cfg.logHeartbeat);
            udp.demarrer();

            ServeurTourniquetTcp tcp = new ServeurTourniquetTcp(cfg.portTcp, resto, cfg.poolTcp, cfg.tcpInactiviteMs);
            tcp.demarrer();

            Registry registre = LocateRegistry.createRegistry(cfg.portRmi);
            GestionnaireService stub = (GestionnaireService) UnicastRemoteObject.exportObject(rmiImpl, cfg.portRmi);
            registre.rebind(Constantes.NOM_SERVICE_RMI, stub);
            Journal.info("RMI", "Service '" + Constantes.NOM_SERVICE_RMI + "' publié sur le port " + cfg.portRmi);

            Server grpc = ServerBuilder.forPort(cfg.portGrpc)
                    .addService(new EtudiantGrpcService(resto, menu))
                    .build()
                    .start();
            Journal.info("GRPC", "Serveur gRPC en écoute sur le port " + cfg.portGrpc);

            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                Journal.info("SERVEUR", "Arrêt en cours...");
                grpc.shutdownNow();
                tcp.close();
                udp.close();
                superviseur.arreter();
                rmiImpl.arreter();
            }));

            Journal.info("SERVEUR", "RestoU Connect prêt. Ctrl+C pour arrêter.");
            grpc.awaitTermination();
        } catch (Exception e) {
            Journal.erreur("SERVEUR", "Démarrage impossible : " + e
                    + " (un port est-il déjà utilisé ? un autre serveur tourne-t-il ?)");
            System.exit(1);
        }
    }
}
