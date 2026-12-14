package tn.fstsbz.restou.serveur.metier;

import tn.fstsbz.restou.commun.exception.RestoException;
import tn.fstsbz.restou.commun.exception.RestoException.Code;
import tn.fstsbz.restou.commun.modele.CarteDTO;
import tn.fstsbz.restou.commun.modele.VentesDuJourDTO;
import tn.fstsbz.restou.commun.util.Journal;
import tn.fstsbz.restou.commun.util.Montants;
import tn.fstsbz.restou.serveur.persistance.DepotCartes;

import java.io.IOException;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/**
 * CŒUR MÉTIER, partagé par TCP, gRPC et RMI.
 *
 * Concurrence (A3) : TOUTES les méthodes publiques sont synchronized sur le même
 * objet. Un achat (vérifier Lmax + vérifier solde + débiter + compter) est donc
 * indivisible : impossible de dépasser Lmax ou de débiter deux fois.
 */
public class RestoService {

    /** Résultat d'un achat : état de la carte + vrai si solde < S. */
    public record ResultatAchat(CarteDTO carte, boolean soldeFaible) { }

    /** Notifié (de façon NON bloquante) quand une carte passe sous le seuil S. */
    public interface AlerteListener {
        void soldeFaible(String numero, long soldeMillimes);
    }

    private static final Pattern FORMAT_CARTE = Pattern.compile("[A-Z0-9_-]{3,20}");
    private static final long MONTANT_MAX = 1_000_000L; // 1000 DT

    private final Map<String, Carte> cartes = new HashMap<>();
    private final int lmax;
    private final long prix;
    private final long seuil;
    private final DepotCartes depot;
    private final Supplier<LocalDate> horloge;
    private volatile AlerteListener listener;

    public RestoService(int lmax, long prixMillimes, long seuilMillimes,
                        DepotCartes depot, Supplier<LocalDate> horloge) throws IOException {
        this.lmax = lmax;
        this.prix = prixMillimes;
        this.seuil = seuilMillimes;
        this.depot = depot;
        this.horloge = horloge;
        this.cartes.putAll(depot.charger());
        for (Carte c : cartes.values()) {
            c.setAlerteEnvoyee(c.solde() < seuil); // pas de rafale d'alertes au redémarrage
        }
    }

    public void setAlerteListener(AlerteListener l) {
        this.listener = l;
    }

    /** Majuscules + format [A-Z0-9_-]{3,20}, sinon ARGUMENT_INVALIDE. */
    public static String normaliser(String numero) throws RestoException {
        if (numero == null) {
            throw new RestoException(Code.ARGUMENT_INVALIDE, "Numéro de carte absent.");
        }
        String s = numero.trim().toUpperCase(Locale.ROOT);
        if (!FORMAT_CARTE.matcher(s).matches()) {
            throw new RestoException(Code.ARGUMENT_INVALIDE,
                    "Numéro de carte invalide (3 à 20 caractères : lettres, chiffres, '-' ou '_').");
        }
        return s;
    }

    public synchronized CarteDTO creerCarte(String numero, long soldeInitial) throws RestoException {
        String n = normaliser(numero);
        if (soldeInitial < 0 || soldeInitial > MONTANT_MAX) {
            throw new RestoException(Code.ARGUMENT_INVALIDE, "Solde initial invalide (0 à 1000 DT).");
        }
        if (cartes.containsKey(n)) {
            throw new RestoException(Code.CARTE_EXISTANTE, "La carte " + n + " existe déjà.");
        }
        Carte c = new Carte(n, soldeInitial, horloge.get(), 0, 0);
        cartes.put(n, c);
        sauvegarder();
        Journal.info("METIER", "Carte créée : " + n + " solde " + Montants.formater(soldeInitial));
        return c.versDto(lmax);
    }

    public synchronized CarteDTO recharger(String numero, long montant) throws RestoException {
        Carte c = trouver(numero);
        if (montant <= 0 || montant > MONTANT_MAX) {
            throw new RestoException(Code.ARGUMENT_INVALIDE, "Montant de recharge invalide (0 à 1000 DT).");
        }
        c.crediter(montant);
        if (c.solde() >= seuil) {
            c.setAlerteEnvoyee(false);
        }
        sauvegarder();
        Journal.info("METIER", "Recharge " + c.numero() + " +" + Montants.formater(montant)
                + " -> " + Montants.formater(c.solde()));
        return c.versDto(lmax);
    }

    public synchronized CarteDTO consulter(String numero) throws RestoException {
        Carte c = trouver(numero);
        c.rafraichir(horloge.get());
        return c.versDto(lmax);
    }

    /** Vérifie Lmax puis le solde, débite, crédite un ticket valide, sauvegarde, alerte si besoin. */
    public synchronized ResultatAchat acheterTicket(String numero) throws RestoException {
        Carte c = trouver(numero);
        c.rafraichir(horloge.get());
        if (c.achats() >= lmax) {
            throw new RestoException(Code.LIMITE_ATTEINTE,
                    "Limite journalière atteinte : " + lmax + " ticket(s) par jour.");
        }
        if (c.solde() < prix) {
            throw new RestoException(Code.SOLDE_INSUFFISANT, "Solde insuffisant : " + Montants.formater(c.solde())
                    + " pour un ticket à " + Montants.formater(prix) + ".");
        }
        c.debiter(prix);
        c.enregistrerAchat();
        sauvegarder();
        Journal.info("METIER", "Achat ticket " + c.numero() + " -> solde " + Montants.formater(c.solde())
                + ", achats " + c.achats() + "/" + lmax);

        boolean faible = c.solde() < seuil;
        if (faible && !c.alerteEnvoyee()) {
            c.setAlerteEnvoyee(true);
            AlerteListener l = listener;
            if (l != null) {
                l.soldeFaible(c.numero(), c.solde());
            }
        }
        return new ResultatAchat(c.versDto(lmax), faible);
    }

    /** Passage au tourniquet : consomme UN ticket valide du jour (un ticket = un passage). */
    public synchronized void passage(String numero) throws RestoException {
        Carte c = trouver(numero);
        c.rafraichir(horloge.get());
        if (c.valides() <= 0) {
            throw new RestoException(Code.AUCUN_TICKET, "Aucun ticket valide aujourd'hui pour " + c.numero());
        }
        c.consommerTicket();
        sauvegarder();
        Journal.info("METIER", "Passage accepté " + c.numero() + " (tickets restants : " + c.valides() + ")");
    }

    public synchronized VentesDuJourDTO ventesDuJour() {
        LocalDate aujourdhui = horloge.get();
        int tickets = 0;
        for (Carte c : cartes.values()) {
            if (aujourdhui.equals(c.jour())) {
                tickets += c.achats();
            }
        }
        return new VentesDuJourDTO(aujourdhui.toString(), tickets, tickets * prix);
    }

    private Carte trouver(String numero) throws RestoException {
        String n = normaliser(numero);
        Carte c = cartes.get(n);
        if (c == null) {
            throw new RestoException(Code.CARTE_INCONNUE, "Carte inconnue : " + n);
        }
        return c;
    }

    private void sauvegarder() {
        try {
            depot.sauvegarder(cartes.values());
        } catch (IOException e) {
            Journal.erreur("DEPOT", "Sauvegarde impossible : " + e.getMessage());
        }
    }
}
