package tn.fstsbz.restou.tourniquet;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;

/**
 * Client TCP texte du tourniquet : envoie une ligne, lit la ligne de réponse.
 * Délais : connexion ET lecture limitées à delaiMs (le programme ne se bloque jamais).
 *
 * Attention "au plus une fois" : si la réponse n'arrive pas à temps (timeout de lecture),
 * on NE rejoue PAS la commande (le serveur l'a peut-être exécutée).
 */
public class ClientTcp implements AutoCloseable {
    private final String hote;
    private final int port;
    private final int delaiMs;
    private Socket socket;
    private BufferedReader in;
    private BufferedWriter out;

    public ClientTcp(String hote, int port, int delaiMs) {
        this.hote = hote;
        this.port = port;
        this.delaiMs = delaiMs;
    }

    public synchronized String envoyer(String ligne) {
        String propre = ligne.replace('\r', ' ').replace('\n', ' ');
        for (int tentative = 1; tentative <= 2; tentative++) {
            try {
                connecterSiNecessaire();
                out.write(propre);
                out.write('\n');
                out.flush();
                String reponse = in.readLine();
                if (reponse == null) {
                    throw new EOFException("connexion fermée par le serveur");
                }
                return reponse;
            } catch (SocketTimeoutException e) {
                fermerSilencieusement();
                return "ERR DELAI_DEPASSE (le serveur n'a pas répondu en " + delaiMs + " ms)";
            } catch (IOException e) {
                fermerSilencieusement();
                if (tentative == 2) {
                    return "ERR SERVEUR_INDISPONIBLE (" + e.getClass().getSimpleName() + ")";
                }
                // tentative 1 : la connexion était peut-être périmée -> on se reconnecte une fois
            }
        }
        return "ERR SERVEUR_INDISPONIBLE";
    }

    private void connecterSiNecessaire() throws IOException {
        if (socket != null && !socket.isClosed()) return;
        Socket s = new Socket();
        s.connect(new InetSocketAddress(hote, port), delaiMs);
        s.setSoTimeout(delaiMs);
        socket = s;
        in = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
        out = new BufferedWriter(new OutputStreamWriter(s.getOutputStream(), StandardCharsets.UTF_8));
    }

    private void fermerSilencieusement() {
        try {
            if (socket != null) socket.close();
        } catch (IOException ignored) {
            // rien à faire
        }
        socket = null;
    }

    @Override
    public synchronized void close() {
        fermerSilencieusement();
    }
}
