package tn.fstsbz.restou.etudiant;

import io.grpc.ManagedChannel;
import io.grpc.ManagedChannelBuilder;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.stub.StreamObserver;
import tn.fstsbz.restou.commun.util.Journal;
import tn.fstsbz.restou.grpc.AcheterTicketReponse;
import tn.fstsbz.restou.grpc.AcheterTicketRequete;
import tn.fstsbz.restou.grpc.CarteEtat;
import tn.fstsbz.restou.grpc.ConsulterSoldeRequete;
import tn.fstsbz.restou.grpc.MenuMessage;
import tn.fstsbz.restou.grpc.RestoUEtudiantGrpc;
import tn.fstsbz.restou.grpc.SuivreMenusRequete;

import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/** Client gRPC. CHAQUE appel reçoit une échéance (withDeadlineAfter) : jamais de blocage infini. */
public class ClientGrpc implements AutoCloseable {
    private final ManagedChannel canal;
    private final long delaiMs;
    private final long delaiMenuS;

    public ClientGrpc(String hote, int port, long delaiMs, long delaiMenuS) {
        this.canal = ManagedChannelBuilder.forAddress(hote, port).usePlaintext().build();
        this.delaiMs = delaiMs;
        this.delaiMenuS = delaiMenuS;
    }

    /** Un stub avec échéance est à usage unique : l'échéance est absolue, on en recrée un par appel. */
    private RestoUEtudiantGrpc.RestoUEtudiantBlockingStub stub() {
        return RestoUEtudiantGrpc.newBlockingStub(canal).withDeadlineAfter(delaiMs, TimeUnit.MILLISECONDS);
    }

    public CarteEtat consulter(String numeroCarte) {
        return stub().consulterSolde(ConsulterSoldeRequete.newBuilder().setNumeroCarte(numeroCarte).build());
    }

    /**
     * Achat avec requestId fourni par l'appelant. En cas de DEADLINE_EXCEEDED ou UNAVAILABLE,
     * on REJOUE UNE FOIS avec LE MÊME requestId : le serveur ne débitera pas deux fois.
     */
    public AcheterTicketReponse acheter(String numeroCarte, String requestId) {
        AcheterTicketRequete requete = AcheterTicketRequete.newBuilder()
                .setNumeroCarte(numeroCarte).setRequestId(requestId).build();
        for (int tentative = 1; ; tentative++) {
            try {
                return stub().acheterTicket(requete);
            } catch (StatusRuntimeException e) {
                Status.Code code = e.getStatus().getCode();
                boolean rejouable = code == Status.Code.DEADLINE_EXCEEDED || code == Status.Code.UNAVAILABLE;
                if (!rejouable || tentative >= 2) {
                    throw e;
                }
                Journal.warn("GRPC", "AcheterTicket : " + code + ", nouvelle tentative avec le MÊME requestId " + requestId);
            }
        }
    }

    /** Ouvre le flux serveur SuivreMenus (échéance globale delaiMenuS secondes). */
    public void suivreMenus(Consumer<MenuMessage> surMenu, Consumer<Status> surFin) {
        RestoUEtudiantGrpc.newStub(canal)
                .withDeadlineAfter(delaiMenuS, TimeUnit.SECONDS)
                .suivreMenus(SuivreMenusRequete.getDefaultInstance(), new StreamObserver<MenuMessage>() {
                    @Override
                    public void onNext(MenuMessage m) {
                        surMenu.accept(m);
                    }

                    @Override
                    public void onError(Throwable t) {
                        surFin.accept(Status.fromThrowable(t));
                    }

                    @Override
                    public void onCompleted() {
                        surFin.accept(Status.OK);
                    }
                });
    }

    @Override
    public void close() {
        canal.shutdown();
        try {
            if (!canal.awaitTermination(2, TimeUnit.SECONDS)) {
                canal.shutdownNow();
            }
        } catch (InterruptedException e) {
            canal.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }
}
