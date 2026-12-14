package tn.fstsbz.restou.commun.util;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.rmi.server.RMISocketFactory;

/**
 * Java RMI n'a pas de "deadline" par appel comme gRPC. On impose donc un délai
 * de connexion ET de lecture à TOUTES les sockets RMI sortantes via une
 * RMISocketFactory. Effet : un serveur ou un observateur qui ne répond pas
 * provoque une RemoteException au bout de N ms au lieu de bloquer indéfiniment.
 */
public final class DelaisRmi {
    private DelaisRmi() { }

    public static void installer(int delaiMs) {
        try {
            RMISocketFactory.setSocketFactory(new RMISocketFactory() {
                @Override
                public Socket createSocket(String hote, int port) throws IOException {
                    Socket s = new Socket();
                    s.connect(new InetSocketAddress(hote, port), delaiMs);
                    s.setSoTimeout(delaiMs);
                    return s;
                }

                @Override
                public ServerSocket createServerSocket(int port) throws IOException {
                    return new ServerSocket(port);
                }
            });
        } catch (IOException | SecurityException e) {
            Journal.warn("RMI", "Délais RMI non installés : " + e.getMessage());
        }
    }
}
