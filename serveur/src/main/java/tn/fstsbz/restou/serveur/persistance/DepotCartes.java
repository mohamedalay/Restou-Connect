package tn.fstsbz.restou.serveur.persistance;

import tn.fstsbz.restou.commun.util.Journal;
import tn.fstsbz.restou.serveur.metier.Carte;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Sauvegarde des cartes dans un fichier TEXTE UTF-8 (jamais de sérialisation d'objets).
 *
 * Format (une carte par ligne, champs séparés par ';') :
 *   # commentaire
 *   numero;soldeMillimes;dateJour(AAAA-MM-JJ);achatsAujourdhui;ticketsValides
 *   ETU001;1900;2026-12-08;2;1
 *
 * Écriture ATOMIQUE : on écrit dans cartes.csv.tmp puis on renomme. Si le serveur
 * s'arrête en plein milieu, l'ancien fichier reste intact.
 */
public class DepotCartes {
    private final Path fichier;

    public DepotCartes(Path fichier) {
        this.fichier = fichier;
    }

    public Map<String, Carte> charger() throws IOException {
        Map<String, Carte> resultat = new HashMap<>();
        if (!Files.exists(fichier)) {
            Journal.info("DEPOT", "Aucun fichier " + fichier + " : démarrage avec 0 carte.");
            return resultat;
        }
        int numeroLigne = 0;
        for (String ligne : Files.readAllLines(fichier, StandardCharsets.UTF_8)) {
            numeroLigne++;
            String l = ligne.trim();
            if (l.isEmpty() || l.startsWith("#")) continue;
            try {
                String[] p = l.split(";");
                if (p.length != 5) throw new IllegalArgumentException("5 champs attendus");
                Carte c = new Carte(p[0], Long.parseLong(p[1]), LocalDate.parse(p[2]),
                        Integer.parseInt(p[3]), Integer.parseInt(p[4]));
                resultat.put(c.numero(), c);
            } catch (RuntimeException e) {
                Journal.warn("DEPOT", "Ligne " + numeroLigne + " ignorée (" + e.getMessage() + ") : " + l);
            }
        }
        Journal.info("DEPOT", resultat.size() + " carte(s) rechargée(s) depuis " + fichier);
        return resultat;
    }

    public void sauvegarder(Collection<Carte> cartes) throws IOException {
        List<String> lignes = new ArrayList<>();
        lignes.add("# RestoU Connect - cartes (format v1)");
        lignes.add("# numero;soldeMillimes;dateJour;achatsAujourdhui;ticketsValides");
        cartes.stream().sorted(Comparator.comparing(Carte::numero)).forEach(c ->
                lignes.add(c.numero() + ";" + c.solde() + ";" + c.jour() + ";" + c.achats() + ";" + c.valides()));

        Path parent = fichier.toAbsolutePath().getParent();
        if (parent != null) Files.createDirectories(parent);
        Path tmp = fichier.resolveSibling(fichier.getFileName() + ".tmp");
        Files.write(tmp, lignes, StandardCharsets.UTF_8);
        try {
            Files.move(tmp, fichier, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(tmp, fichier, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
