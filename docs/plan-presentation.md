# Plan de la présentation (8 à 12 diapositives, à transformer en PDF)
1. Titre : RestoU Connect (V1), nom, groupe, date.
2. Contexte et fonctionnalités + paramètres Lmax, S, ports.
3. Architecture V1 (docs/architecture.svg) : qui parle à qui, avec quelle technologie.
4. Cœur métier : cartes, tickets, Lmax, seuil S, millimes, `synchronized` (A3).
5. TCP + UDP : protocole `PASSAGE`, délais, heartbeat 2 s / hors ligne 6 s (A1, A2).
6. RMI : interface Remote, DTO, exception, callbacks, observateur mort (A6).
7. gRPC : `.proto`, 3 RPC, streaming, deadlines, codes d'erreur (A7).
8. Au plus une fois : requestId UUID, cache, schéma d'un rejeu (A5).
9. Persistance : format CSV, écriture atomique, rechargement (A4).
10. Démonstration en direct (scénario du README, 3 à 4 min).
11. Tests et limites (60 tests automatiques, A7 manuel) + conclusion.
Partage de la parole, respect du temps : répéter chronométré.
