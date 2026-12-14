package tn.fstsbz.restou.commun.util;

import java.math.BigDecimal;
import java.util.Locale;

/** Les montants sont des long en MILLIMES (1 DT = 1000) : pas d'erreur d'arrondi. */
public final class Montants {
    private Montants() { }

    /** 200 -> "0,200 DT" */
    public static String formater(long millimes) {
        long abs = Math.abs(millimes);
        return (millimes < 0 ? "-" : "") + (abs / 1000) + ","
                + String.format(Locale.ROOT, "%03d", abs % 1000) + " DT";
    }

    /** "2,5" ou "2.500" -> 2500 ; lève IllegalArgumentException si invalide (max 3 décimales). */
    public static long parserDt(String texte) {
        if (texte == null || texte.isBlank()) {
            throw new IllegalArgumentException("Montant vide.");
        }
        try {
            return new BigDecimal(texte.trim().replace(',', '.')).movePointRight(3).longValueExact();
        } catch (ArithmeticException | NumberFormatException e) {
            throw new IllegalArgumentException("Montant invalide (3 décimales maximum) : " + texte);
        }
    }
}
