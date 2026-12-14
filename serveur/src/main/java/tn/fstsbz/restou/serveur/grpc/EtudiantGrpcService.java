package tn.fstsbz.restou.serveur.grpc;

import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.stub.ServerCallStreamObserver;
import io.grpc.stub.StreamObserver;
import tn.fstsbz.restou.commun.exception.RestoException;
import tn.fstsbz.restou.commun.modele.CarteDTO;
import tn.fstsbz.restou.commun.util.Journal;
import tn.fstsbz.restou.grpc.AcheterTicketReponse;
import tn.fstsbz.restou.grpc.AcheterTicketRequete;
import tn.fstsbz.restou.grpc.CarteEtat;
import tn.fstsbz.restou.grpc.ConsulterSoldeRequete;
import tn.fstsbz.restou.grpc.MenuMessage;
import tn.fstsbz.restou.grpc.RestoUEtudiantGrpc;
import tn.fstsbz.restou.grpc.SuivreMenusRequete;
import tn.fstsbz.restou.serveur.metier.CacheIdempotence;
import tn.fstsbz.restou.serveur.metier.MenuDuJour;
import tn.fstsbz.restou.serveur.metier.RestoService;

import java.util.UUID;

/**
 * Implémentation serveur du service gRPC étudiant.
 *
 * Correspondance erreurs métier -> codes gRPC :
 *   CARTE_INCONNUE                        -> NOT_FOUND
 *   ARGUMENT_INVALIDE (carte, requestId)  -> INVALID_ARGUMENT
 *   LIMITE_ATTEINTE / SOLDE_INSUFFISANT   -> FAILED_PRECONDITION
 */
public class EtudiantGrpcService extends RestoUEtudiantGrpc.RestoUEtudiantImplBase {

    private final RestoService resto;
    private final MenuDuJour menu;
    private final CacheIdempotence<AcheterTicketReponse> cache = new CacheIdempotence<>(5000);

    public EtudiantGrpcService(RestoService resto, MenuDuJour menu) {
        this.resto = resto;
        this.menu = menu;
    }

    @Override
    public void consulterSolde(ConsulterSoldeRequete requete, StreamObserver<CarteEtat> reponse) {
        try {
            CarteDTO c = resto.consulter(requete.getNumeroCarte());
            reponse.onNext(versEtat(c));
            reponse.onCompleted();
        } catch (RestoException e) {
            reponse.onError(versStatus(e));
        }
    }

    @Override
    public void acheterTicket(AcheterTicketRequete requete, StreamObserver<AcheterTicketReponse> reponse) {
        String requestId = requete.getRequestId();
        if (!uuidValide(requestId)) {
            reponse.onError(Status.INVALID_ARGUMENT
                    .withDescription("requestId absent ou ce n'est pas un UUID valide.").asRuntimeException());
            return;
        }
        try {
            AcheterTicketReponse rep = cache.executer(requestId, () -> {
                RestoService.ResultatAchat r = resto.acheterTicket(requete.getNumeroCarte());
                return AcheterTicketReponse.newBuilder()
                        .setCarte(versEtat(r.carte()))
                        .setSoldeFaible(r.soldeFaible())
                        .setMessage("Ticket acheté avec succès.")
                        .build();
            });
            reponse.onNext(rep);
            reponse.onCompleted();
        } catch (RestoException e) {
            reponse.onError(versStatus(e));
        } catch (Exception e) {
            Journal.erreur("GRPC", "AcheterTicket : " + e);
            reponse.onError(Status.INTERNAL.withDescription("Erreur interne du serveur.").asRuntimeException());
        }
    }

    @Override
    public void suivreMenus(SuivreMenusRequete requete, StreamObserver<MenuMessage> reponse) {
        ServerCallStreamObserver<MenuMessage> flux = (ServerCallStreamObserver<MenuMessage>) reponse;
        MenuDuJour.Abonne abonne = (texte, horodatage) -> {
            synchronized (flux) { // un StreamObserver n'est pas thread-safe
                if (flux.isCancelled()) {
                    throw new IllegalStateException("flux annulé par le client");
                }
                flux.onNext(MenuMessage.newBuilder().setMenu(texte).setDatePublication(horodatage).build());
            }
        };
        flux.setOnCancelHandler(() -> {
            menu.desabonner(abonne);
            Journal.info("GRPC", "SuivreMenus : client parti (abonnés restants " + menu.nombreAbonnes() + ")");
        });
        menu.abonner(abonne);
        Journal.info("GRPC", "SuivreMenus : nouvel abonné (total " + menu.nombreAbonnes() + ")");
    }

    private static boolean uuidValide(String s) {
        if (s == null || s.length() != 36) return false;
        try {
            UUID.fromString(s);
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static CarteEtat versEtat(CarteDTO c) {
        return CarteEtat.newBuilder()
                .setNumeroCarte(c.getNumero())
                .setSoldeMillimes(c.getSoldeMillimes())
                .setAchatsAujourdhui(c.getAchatsAujourdhui())
                .setTicketsValides(c.getTicketsValides())
                .setLimiteJournaliere(c.getLimiteJournaliere())
                .build();
    }

    static StatusRuntimeException versStatus(RestoException e) {
        Status statut = switch (e.getCode()) {
            case CARTE_INCONNUE -> Status.NOT_FOUND;
            case ARGUMENT_INVALIDE -> Status.INVALID_ARGUMENT;
            case SOLDE_INSUFFISANT, LIMITE_ATTEINTE, AUCUN_TICKET -> Status.FAILED_PRECONDITION;
            case CARTE_EXISTANTE -> Status.ALREADY_EXISTS;
            default -> Status.INTERNAL;
        };
        return statut.withDescription(e.getMessage()).asRuntimeException();
    }
}
