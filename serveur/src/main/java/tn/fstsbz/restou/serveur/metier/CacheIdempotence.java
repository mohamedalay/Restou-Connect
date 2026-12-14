package tn.fstsbz.restou.serveur.metier;

import tn.fstsbz.restou.commun.util.Journal;

import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

/**
 * Sémantique "AU PLUS UNE FOIS" (exigence A5).
 *
 * Pour un requestId donné, l'action n'est exécutée QU'UNE SEULE FOIS ; le résultat
 * (réponse ou exception) est mémorisé et renvoyé tel quel aux répétitions.
 * putIfAbsent est atomique : si deux requêtes avec le même requestId arrivent en
 * même temps, une seule exécute, l'autre attend le résultat.
 *
 * Limite assumée : la mémoire est volatile (perdue au redémarrage) et non purgée.
 * La persistance des requestId est le défi D2.
 */
public class CacheIdempotence<T> {
    private final ConcurrentHashMap<String, CompletableFuture<T>> memoire = new ConcurrentHashMap<>();
    private final long attenteMs;

    public CacheIdempotence(long attenteMs) {
        this.attenteMs = attenteMs;
    }

    public T executer(String requestId, Callable<T> action) throws Exception {
        CompletableFuture<T> nouveau = new CompletableFuture<>();
        CompletableFuture<T> existant = memoire.putIfAbsent(requestId, nouveau);

        if (existant != null) {
            Journal.info("IDEMPOTENCE", "requestId déjà vu (" + requestId
                    + ") -> réponse mémorisée renvoyée, aucun nouveau débit");
            try {
                return existant.get(attenteMs, TimeUnit.MILLISECONDS);
            } catch (ExecutionException e) {
                if (e.getCause() instanceof Exception cause) {
                    throw cause;
                }
                throw e;
            }
        }

        try {
            T resultat = action.call();
            nouveau.complete(resultat);
            return resultat;
        } catch (Throwable t) {
            nouveau.completeExceptionally(t);
            throw t;
        }
    }

    public int taille() {
        return memoire.size();
    }
}
