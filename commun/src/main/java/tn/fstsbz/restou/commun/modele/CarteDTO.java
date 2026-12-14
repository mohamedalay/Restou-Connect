package tn.fstsbz.restou.commun.modele;

import java.io.Serializable;

/** Photographie (immuable) d'une carte, échangée par RMI. Les montants sont en millimes. */
public class CarteDTO implements Serializable {
    private static final long serialVersionUID = 1L;

    private final String numero;
    private final long soldeMillimes;
    private final int achatsAujourdhui;
    private final int ticketsValides;
    private final int limiteJournaliere;

    public CarteDTO(String numero, long soldeMillimes, int achatsAujourdhui,
                    int ticketsValides, int limiteJournaliere) {
        this.numero = numero;
        this.soldeMillimes = soldeMillimes;
        this.achatsAujourdhui = achatsAujourdhui;
        this.ticketsValides = ticketsValides;
        this.limiteJournaliere = limiteJournaliere;
    }

    public String getNumero() { return numero; }
    public long getSoldeMillimes() { return soldeMillimes; }
    public int getAchatsAujourdhui() { return achatsAujourdhui; }
    public int getTicketsValides() { return ticketsValides; }
    public int getLimiteJournaliere() { return limiteJournaliere; }

    @Override
    public String toString() {
        return "Carte " + numero + " | solde " + tn.fstsbz.restou.commun.util.Montants.formater(soldeMillimes)
                + " | achats " + achatsAujourdhui + "/" + limiteJournaliere
                + " | tickets valides " + ticketsValides;
    }
}
