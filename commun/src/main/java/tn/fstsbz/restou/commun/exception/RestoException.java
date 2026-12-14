package tn.fstsbz.restou.commun.exception;

/**
 * Exception MÉTIER de RestoU Connect.
 * Elle est checked + Serializable (héritée de Exception), donc elle peut
 * traverser Java RMI. Le champ {@link Code} permet à chaque couche
 * (TCP, gRPC, RMI) de la traduire dans son propre vocabulaire.
 */
public class RestoException extends Exception {
    private static final long serialVersionUID = 1L;

    public enum Code {
        CARTE_INCONNUE,
        CARTE_EXISTANTE,
        ARGUMENT_INVALIDE,
        SOLDE_INSUFFISANT,
        LIMITE_ATTEINTE,
        AUCUN_TICKET,
        ERREUR_INTERNE
    }

    private final Code code;

    public RestoException(Code code, String message) {
        super(message);
        this.code = code;
    }

    public Code getCode() {
        return code;
    }
}
