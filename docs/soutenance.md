# Préparation à la soutenance (à travailler SANS IA)

## Rôle de chaque module
- **commun** : DTO, exception métier, interfaces RMI, `.proto`, config, journal. Aucun traitement.
- **serveur** : seul endroit où vit la logique ; 4 portes d'entrée (TCP, UDP, RMI, gRPC) vers UN `RestoService`.
- **etudiant** : client gRPC. **gestionnaire** : client RMI + objet callback. **tourniquet** : client TCP + émetteur UDP.

## Concepts à savoir expliquer
- **TCP** : flux d'octets fiable et ordonné, sans notion de message ; il faut donc délimiter (ici `\n`) et gérer fin de flux (`readLine` → null).
- **UDP** : datagrammes sans garantie (perte, doublon, désordre) ; d'où `setSoTimeout` et la détection par silence.
- **RMI** : appel de méthode distante ; stub/skeleton, registre, sérialisation Java des DTO, `RemoteException`. Callback = le client exporte un objet distant que le serveur rappelle.
- **gRPC** : contrat `.proto` (Protobuf), HTTP/2, unaire vs flux serveur, `Status` et `deadline`.
- **Idempotence** : un retry après timeout ne doit pas débiter deux fois → requestId + cache.

## Questions possibles
1. Pourquoi `synchronized` sur toutes les méthodes de `RestoService` ? (atomicité vérifier + débiter)
2. Pourquoi des millimes `long` et pas `double` ?
3. Pourquoi pas d'`ObjectInputStream` sur une socket ? (désérialisation = exécution de code, faille)
4. Pourquoi `putIfAbsent` dans `CacheIdempotence` ?
5. Différence NOT_FOUND / INVALID_ARGUMENT / FAILED_PRECONDITION ?
6. Pourquoi `\n` explicite et pas `println` ? (`\r\n` sous Windows)
7. Pourquoi écrire dans `.tmp` puis renommer ?
8. À quoi sert `java.rmi.server.hostname` ? Pourquoi `DelaisRmi` ?
9. Pourquoi `nanoTime` pour le heartbeat ?

## « Que se passe-t-il si… ? »
- … on supprime `synchronized` d'`acheterTicket` ? → deux threads passent le test Lmax en même temps : dépassement / double débit.
- … on enlève `setSoTimeout` du récepteur UDP ? → `receive()` bloque pour toujours, l'arrêt propre devient impossible ; la détection hors ligne reste (thread séparé).
- … on change `port.udp` côté serveur seulement ? → les heartbeats se perdent, tous les tourniquets passent hors ligne après 6 s.
- … le client envoie 2 fois le même requestId ? → une exécution, même réponse. Avec un requestId différent ? → un 2e achat.
- … le serveur s'arrête pendant `AcheterTicket` ? → `UNAVAILABLE`/`DEADLINE_EXCEEDED`, le client rejoue avec le même requestId ; si le serveur a redémarré, le cache est vide (limite → D2).
- … un gestionnaire est tué sans se désabonner ? → au prochain callback `RemoteException`, il est retiré.
- … le fichier `cartes.csv` contient une ligne corrompue ? → ligne ignorée avec WARN, les autres cartes sont chargées.
- … on envoie 300 caractères au tourniquet ? → `ERR LIGNE_TROP_LONGUE` puis fermeture.

## Exercices de modification en direct (s'entraîner)
- Passer Lmax à 3 (par `config.properties`, puis en changeant `groupe.n`).
- Changer le délai hors ligne à 4 s et le tester.
- Ajouter la commande TCP `SOLDE <carte>` → `OK <millimes>`.
- Ajouter une 4e réponse d'erreur TCP `ERR CARTE_BLOQUEE`.
- Changer le prix du ticket à 0,300 DT (une seule ligne de config).
- Afficher le nombre d'abonnés au menu quand on publie.
