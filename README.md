# RestoU Connect — commandes terminal Windows (ordre de lancement)

Projet de TP « Applications Réparties » — FST Sidi Bouzid. Cette version du dépôt est la variante **V1** : étudiant en gRPC, gestionnaire en Java RMI (+ callbacks), tourniquet en TCP texte + UDP heartbeat.

## A. Préparer le projet

1. Décompresser `RestoU-Connect.zip`.
2. Ouvrir **CMD** ou le terminal de VS Code.
3. Aller dans le dossier racine du projet (celui qui contient `pom.xml`, `config.properties` et les fichiers `.bat`).

```bat
cd /d "C:\CHEMIN\VERS\RestoU-Connect"
```

Remplacer le chemin d'exemple par le vrai chemin sur votre PC. Toutes les commandes suivantes doivent être lancées depuis ce dossier.

Vérifier les outils :

```bat
java -version
mvn -version
```

Prérequis : JDK 17+ et Maven 3.8+.

## B. Étape 1 — Compiler le projet

Dans un terminal :

```bat
cd /d "C:\CHEMIN\VERS\RestoU-Connect"
1-compiler.bat
```

Attendre `BUILD SUCCESS`. Cette étape génère les JAR nécessaires dans les dossiers `target`.

Équivalent sans fichier `.bat` :

```bat
mvn clean package -DskipTests
```

Ne pas lancer les autres programmes avant la fin de la compilation.

## C. Étape 2 — Lancer les tests automatiques

Après la compilation, dans un terminal séparé :

```bat
cd /d "C:\CHEMIN\VERS\RestoU-Connect"
6-tests-automatiques.bat
```

Lire le bilan affiché à la fin :

```text
=== BILAN : ... réussi(s), ... échec(s) ===
```

Le dépôt annonce **60 vérifications** pour les règles métier et les exigences TCP, UDP, concurrence, persistance, idempotence et RMI. Le résultat réel est celui affiché par le programme. Les vérifications gRPC (A7) se font manuellement avec l'application Étudiant.

## D. Étape 3 — Démarrer les programmes pour la démonstration

**Ouvrir un terminal distinct pour chaque programme.** Ne pas fermer le terminal du serveur pendant la démonstration.

Dans chaque terminal, commencer par :

```bat
cd /d "C:\CHEMIN\VERS\RestoU-Connect"
```

Lancer les programmes dans cet ordre :

| Ordre | Terminal | Commande |
|---|---|---|
| 1 | Serveur | `2-serveur.bat` |
| 2 | Tourniquet T1 | `3-tourniquet.bat T1` |
| 3 | Tourniquet T2 | `3-tourniquet.bat T2` |
| 4 | Gestionnaire | `4-gestionnaire.bat` |
| 5 | Étudiant | `5-etudiant.bat` |

Exemples à copier dans les terminaux séparés :

**Terminal 1 — Serveur**
```bat
cd /d "C:\CHEMIN\VERS\RestoU-Connect"
2-serveur.bat
```

**Terminal 2 — Tourniquet T1**
```bat
cd /d "C:\CHEMIN\VERS\RestoU-Connect"
3-tourniquet.bat T1
```

**Terminal 3 — Tourniquet T2**
```bat
cd /d "C:\CHEMIN\VERS\RestoU-Connect"
3-tourniquet.bat T2
```

**Terminal 4 — Gestionnaire**
```bat
cd /d "C:\CHEMIN\VERS\RestoU-Connect"
4-gestionnaire.bat
```

**Terminal 5 — Étudiant**
```bat
cd /d "C:\CHEMIN\VERS\RestoU-Connect"
5-etudiant.bat
```

Les fichiers `.bat` règlent automatiquement le dossier de travail et l'encodage UTF-8. Si le pare-feu Windows demande une autorisation, autoriser Java sur le réseau privé utilisé pour la démonstration.

## E. Scénario de démonstration — dans l'ordre

Avec la configuration provisoire `groupe.n=1` :

1. Démarrer le serveur, puis T1 et T2. Vérifier dans le terminal serveur la réception des `heartbeat`.
2. Dans Gestionnaire, option 1 : créer `ETU001` avec un solde de `2,300`, puis `ETU002` avec `5`.
3. Dans Gestionnaire, option 2 : recharger `ETU002` de `1`.
4. Dans Gestionnaire, option 3 : publier `Couscous, salade, fruit`. Vérifier que l'Étudiant reçoit le menu.
5. Dans Étudiant (carte `ETU001`), option 3 pour acheter un ticket, puis option 4 pour rejouer le même `requestId` : un seul débit doit être effectué.
6. Dans Étudiant, refaire l'option 3 : le solde passe sous le seuil `S`, un message de solde faible et une alerte Gestionnaire sont attendus.
7. Tenter un achat supplémentaire : il doit être refusé si `Lmax` est atteint.
8. Dans Tourniquet T1, option 1 et saisir `ETU001` : les passages sont acceptés tant qu'il reste des tickets, puis refusés avec `ERR AUCUN_TICKET`.
9. Dans Tourniquet T1, tester une commande inconnue avec l'option 2 : elle doit être refusée.
10. Quitter T2 avec l'option 0. Après environ 6 secondes sans heartbeat, le serveur doit le déclarer hors ligne.
11. Arrêter le serveur avec `Ctrl+C`, puis le redémarrer : les cartes et leurs soldes doivent être rechargés depuis le fichier.

## F. Vérification gRPC manuelle

Le projet indique que A7 (gRPC) n'est pas inclus dans les 60 vérifications automatiques. Le tester depuis l'application Étudiant :

- Carte inconnue : réponse `NOT_FOUND`.
- Limite journalière atteinte ou solde insuffisant : réponse `FAILED_PRECONDITION`.
- Serveur arrêté : message « Serveur indisponible » sans blocage de l'application.

## G. Paramètre à confirmer avec l'enseignant

Dans `config.properties`, `groupe.n=1` est une valeur **provisoire**. La variante V1 exige un numéro de groupe impair. Confirmer le numéro auprès de l'enseignant et modifier `groupe.n` avant la démonstration si nécessaire. Si le numéro est pair, la variante attendue est V2.

## 6. Protocoles
**TCP (tourniquet → serveur)** : texte UTF-8, une commande par ligne terminée par `\n` (`\r\n` toléré), 256 caractères max.
`PASSAGE <carte>` → `OK` ou `ERR <motif>`. Motifs : `COMMANDE_VIDE`, `COMMANDE_INCONNUE`, `ARGUMENT_MANQUANT`, `ARGUMENT_EN_TROP`, `ARGUMENT_INVALIDE`, `CARTE_INCONNUE`, `AUCUN_TICKET`, `LIGNE_TROP_LONGUE`, `ERREUR_INTERNE`. Fin de flux : connexion fermée proprement ; inactivité (`tcp.inactivite.ms`) : fermeture.

**UDP (tourniquet → serveur)** : un datagramme UTF-8 `HEARTBEAT <idTourniquet>` toutes les 2 s. Le serveur reçoit avec un délai de 1 s (jamais bloqué) et déclare un tourniquet hors ligne après 6 s sans signal.

**Fichier des cartes** `data/cartes.csv` : `numero;soldeMillimes;dateJour;achatsAujourdhui;ticketsValides` (texte, écriture atomique, rechargé au démarrage).

**Codes gRPC** : `NOT_FOUND` carte inconnue · `INVALID_ARGUMENT` carte ou requestId invalide · `FAILED_PRECONDITION` limite Lmax atteinte ou solde insuffisant.

## 7. Où est chaque exigence ?
| Réf. | Fichiers principaux |
|---|---|
| A1 TCP | `serveur/.../tcp/ServeurTourniquetTcp`, `tourniquet/.../ClientTcp` |
| A2 UDP + délai | `serveur/.../udp/RecepteurHeartbeat` (`setSoTimeout`), `SuperviseurTourniquets`, `tourniquet/.../EmetteurHeartbeat` |
| A3 concurrence | `serveur/.../metier/RestoService` (méthodes `synchronized`), pool de threads TCP |
| A4 format + fichier | `serveur/.../persistance/DepotCartes` (aucun `ObjectInputStream` sur socket) |
| A5 au plus une fois | `serveur/.../metier/CacheIdempotence`, `EtudiantGrpcService.acheterTicket`, `ClientGrpc.acheter` (rejeu avec le même UUID) |
| A6 RMI | `commun/.../rmi/*`, `CarteDTO`, `RestoException`, `serveur/.../rmi/GestionnaireServiceImpl` |
| A7 gRPC | `commun/src/main/proto/restou.proto`, `EtudiantGrpcService`, `ClientGrpc` (`withDeadlineAfter`) |
| A8 Maven, config, logs | poms, `config.properties`, `commun/.../util/Journal` (`logs/*.log`) |

Délais : gRPC `withDeadlineAfter` ; TCP `connect`/`setSoTimeout` ; UDP `setSoTimeout` ; RMI `DelaisRmi` (RMISocketFactory avec délai de connexion et de lecture, car RMI n'a pas de deadline native).

## 8. Tests automatiques
```
6-tests-automatiques.bat      (ou : java -cp serveur/target/serveur.jar tn.fstsbz.restou.serveur.tests.VerificationExigences)
```
Couvre métier, A1, A2, A3, A4, A5, A6 (60 vérifications). **A7 (gRPC) se teste à la main** avec l'application étudiant : carte inconnue → NOT_FOUND ; achat au-delà de Lmax ou sans solde → FAILED_PRECONDITION ; arrêter le serveur → « Serveur indisponible » sans blocage.

## 9. Limites connues
- Le cache des requestId est en mémoire (perdu au redémarrage, non purgé) : sa persistance est le défi D2.
- Le menu du jour n'est pas sauvegardé (seules les cartes le sont).
- Une alerte RMI n'est détectée comme « observateur mort » qu'à la notification suivante.
- Pas de TLS ni d'authentification (défi D3).
- Si la sauvegarde du fichier échoue, l'erreur est journalisée mais l'opération en mémoire est conservée.
