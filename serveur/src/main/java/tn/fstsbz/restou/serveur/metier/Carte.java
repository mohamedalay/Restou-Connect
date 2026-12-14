package tn.fstsbz.restou.serveur.metier;

import tn.fstsbz.restou.commun.modele.CarteDTO;

import java.time.LocalDate;

/**
 * Une carte étudiante. Classe NON thread-safe volontairement : toute la
 * protection est assurée par RestoService (méthodes synchronized).
 */
public final class Carte {
    private final String numero;
    private long solde;               // en millimes
    private LocalDate jour;           // jour auquel se rapportent achats et tickets
    private int achats;               // tickets achetés ce jour (limité par Lmax)
    private int valides;              // tickets du jour pas encore utilisés
    private boolean alerteEnvoyee;    // non persisté : évite de répéter l'alerte

    public Carte(String numero, long solde, LocalDate jour, int achats, int valides) {
        this.numero = numero;
        this.solde = solde;
        this.jour = jour;
        this.achats = achats;
        this.valides = valides;
    }

    /** Nouveau jour => compteurs remis à zéro et tickets de la veille périmés. */
    void rafraichir(LocalDate aujourdhui) {
        if (!aujourdhui.equals(jour)) {
            jour = aujourdhui;
            achats = 0;
            valides = 0;
        }
    }

    void debiter(long montant) { solde -= montant; }
    void crediter(long montant) { solde += montant; }
    void enregistrerAchat() { achats++; valides++; }
    void consommerTicket() { valides--; }

    public String numero() { return numero; }
    public long solde() { return solde; }
    public LocalDate jour() { return jour; }
    public int achats() { return achats; }
    public int valides() { return valides; }
    boolean alerteEnvoyee() { return alerteEnvoyee; }
    void setAlerteEnvoyee(boolean v) { alerteEnvoyee = v; }

    CarteDTO versDto(int lmax) {
        return new CarteDTO(numero, solde, achats, valides, lmax);
    }
}
