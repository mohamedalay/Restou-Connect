package tn.fstsbz.restou.commun.util;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/** Journal horodaté : affiche à la console ET ajoute une ligne dans logs/<module>.log. */
public final class Journal {
    private static final DateTimeFormatter FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS");
    private static final Object VERROU = new Object();
    private static volatile Path fichier;
    private static volatile boolean console = true;

    private Journal() { }

    public static void init(String module, String dossier) {
        try {
            Path dir = Path.of(dossier);
            Files.createDirectories(dir);
            fichier = dir.resolve(module + ".log");
        } catch (IOException e) {
            System.err.println("Journal fichier indisponible : " + e.getMessage());
        }
    }

    public static void setConsole(boolean actif) { console = actif; }

    public static void info(String composant, String message) { ecrire("INFO ", composant, message); }

    public static void warn(String composant, String message) { ecrire("WARN ", composant, message); }

    public static void erreur(String composant, String message) { ecrire("ERREUR", composant, message); }

    private static void ecrire(String niveau, String composant, String message) {
        String ligne = LocalDateTime.now().format(FORMAT) + " [" + niveau + "] [" + composant + "] " + message;
        synchronized (VERROU) {
            if (console) {
                System.out.println(ligne);
            }
            Path f = fichier;
            if (f != null) {
                try {
                    Files.writeString(f, ligne + System.lineSeparator(), StandardCharsets.UTF_8,
                            StandardOpenOption.CREATE, StandardOpenOption.APPEND);
                } catch (IOException e) {
                    System.err.println("Écriture du journal impossible : " + e.getMessage());
                }
            }
        }
    }
}
