package tn.fstsbz.restou.commun.config;

import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Properties;

/**
 * Lit config.properties et calcule les paramètres imposés par le PDF
 * à partir du numéro de groupe n :
 *   Lmax = 1 + (n mod 3) ; S = 1 + (n mod 4) DT ; P = 20000 + 10 n.
 */
public final class ConfigRestoU {
    public final int groupe;
    public final int lmax;
    public final int seuilDt;
    public final long seuilMillimes;
    public final long prixTicketMillimes;
    public final int portTcp, portUdp, portRmi, portGrpc;
    public final String hoteServeur, hoteRmi;
    public final int heartbeatIntervalleMs, heartbeatHorsLigneMs;
    public final boolean logHeartbeat;
    public final int poolTcp, tcpInactiviteMs, tcpDelaiMs;
    public final int grpcDelaiMs, grpcDelaiMenuS, rmiDelaiMs;
    public final Path fichierCartes;
    public final String dossierLogs;
    private final Path source;

    private ConfigRestoU(Properties p, Path source) {
        this.source = source;
        groupe = entier(p, "groupe.n", 1);
        if (groupe < 1) throw new IllegalArgumentException("groupe.n doit être >= 1");
        lmax = entier(p, "lmax", 1 + groupe % 3);
        seuilDt = entier(p, "seuil.dt", 1 + groupe % 4);
        seuilMillimes = seuilDt * 1000L;
        int base = 20000 + 10 * groupe;
        portTcp = entier(p, "port.tcp", base);
        portUdp = entier(p, "port.udp", base + 1);
        portRmi = entier(p, "port.rmi", base + 2);
        portGrpc = entier(p, "port.grpc", base + 3);
        prixTicketMillimes = entier(p, "prix.ticket.millimes", 200);
        hoteServeur = texte(p, "hote.serveur", "localhost");
        hoteRmi = texte(p, "rmi.hostname", "localhost");
        heartbeatIntervalleMs = entier(p, "heartbeat.intervalle.ms", 2000);
        heartbeatHorsLigneMs = entier(p, "heartbeat.horsligne.ms", 6000);
        logHeartbeat = Boolean.parseBoolean(texte(p, "log.heartbeat", "true"));
        poolTcp = entier(p, "tcp.pool", 32);
        tcpInactiviteMs = entier(p, "tcp.inactivite.ms", 300000);
        tcpDelaiMs = entier(p, "tcp.delai.ms", 3000);
        grpcDelaiMs = entier(p, "grpc.delai.ms", 3000);
        grpcDelaiMenuS = entier(p, "grpc.delai.menu.s", 600);
        rmiDelaiMs = entier(p, "rmi.delai.ms", 3000);
        fichierCartes = Path.of(texte(p, "fichier.cartes", "data/cartes.csv"));
        dossierLogs = texte(p, "dossier.logs", "logs");
    }

    /** Cherche config.properties : -Drestou.config=..., puis ./ , puis ../ */
    public static ConfigRestoU charger() {
        String chemin = System.getProperty("restou.config");
        List<Path> candidats = chemin != null
                ? List.of(Path.of(chemin))
                : List.of(Path.of("config.properties"), Path.of("..", "config.properties"));
        for (Path c : candidats) {
            if (Files.isRegularFile(c)) {
                try (Reader r = Files.newBufferedReader(c, StandardCharsets.UTF_8)) {
                    Properties p = new Properties();
                    p.load(r);
                    return new ConfigRestoU(p, c);
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            }
        }
        throw new IllegalStateException("config.properties introuvable : lance le programme depuis "
                + "le dossier RestoU-Connect (ou utilise -Drestou.config=chemin).");
    }

    public String variante() {
        return groupe % 2 == 1 ? "V1" : "V2";
    }

    public List<String> resume() {
        return List.of(
                "Configuration lue dans : " + source.toAbsolutePath(),
                "Groupe n=" + groupe + " (variante imposée par le PDF : " + variante() + ")"
                        + (groupe % 2 == 0 ? "  /!\\ n pair => V2 attendue, ce projet est V1" : ""),
                "Lmax=" + lmax + " ticket(s)/jour | S=" + seuilDt + " DT | prix ticket=" + prixTicketMillimes + " millimes",
                "Ports : TCP=" + portTcp + " UDP=" + portUdp + " RMI=" + portRmi + " gRPC=" + portGrpc);
    }

    private static int entier(Properties p, String cle, int defaut) {
        String v = p.getProperty(cle);
        if (v == null || v.isBlank()) return defaut;
        try {
            return Integer.parseInt(v.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Valeur invalide pour " + cle + " : " + v);
        }
    }

    private static String texte(Properties p, String cle, String defaut) {
        String v = p.getProperty(cle);
        return (v == null || v.isBlank()) ? defaut : v.trim();
    }
}
