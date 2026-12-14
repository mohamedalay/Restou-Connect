package tn.fstsbz.restou.commun.modele;

import java.io.Serializable;

/** Bilan des ventes d'une journée (RMI). */
public class VentesDuJourDTO implements Serializable {
    private static final long serialVersionUID = 1L;

    private final String date;
    private final int nbTickets;
    private final long montantMillimes;

    public VentesDuJourDTO(String date, int nbTickets, long montantMillimes) {
        this.date = date;
        this.nbTickets = nbTickets;
        this.montantMillimes = montantMillimes;
    }

    public String getDate() { return date; }
    public int getNbTickets() { return nbTickets; }
    public long getMontantMillimes() { return montantMillimes; }
}
