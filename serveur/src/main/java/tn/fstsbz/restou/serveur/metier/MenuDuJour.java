package tn.fstsbz.restou.serveur.metier;

import tn.fstsbz.restou.commun.exception.RestoException;
import tn.fstsbz.restou.commun.util.Journal;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Menu du jour + liste des abonnés (flux gRPC SuivreMenus).
 * Un nouvel abonné reçoit tout de suite le dernier menu publié, puis chaque nouveau.
 */
public class MenuDuJour {

    public interface Abonne {
        /** Peut lever une RuntimeException si le flux est mort : l'abonné sera retiré. */
        void menuPublie(String menu, String horodatage);
    }

    private static final DateTimeFormatter FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private final CopyOnWriteArrayList<Abonne> abonnes = new CopyOnWriteArrayList<>();
    private String menu;
    private String horodatage;

    public synchronized void publier(String texte) throws RestoException {
        if (texte == null || texte.isBlank() || texte.length() > 1000) {
            throw new RestoException(RestoException.Code.ARGUMENT_INVALIDE,
                    "Le menu doit contenir entre 1 et 1000 caractères.");
        }
        menu = texte.trim();
        horodatage = LocalDateTime.now().format(FORMAT);
        Journal.info("MENU", "Menu publié (" + abonnes.size() + " abonné(s)) : " + menu);
        for (Abonne a : abonnes) {
            notifier(a);
        }
    }

    public synchronized void abonner(Abonne a) {
        abonnes.add(a);
        if (menu != null) {
            notifier(a);
        }
    }

    public void desabonner(Abonne a) {
        abonnes.remove(a);
    }

    public int nombreAbonnes() {
        return abonnes.size();
    }

    private void notifier(Abonne a) {
        try {
            a.menuPublie(menu, horodatage);
        } catch (RuntimeException e) {
            abonnes.remove(a);
            Journal.warn("MENU", "Abonné retiré (flux mort) : " + e.getMessage());
        }
    }
}
