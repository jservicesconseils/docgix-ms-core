package ca.docgix.core.mail;

/** Les étapes de l'historique. Seules celles marquées publiques pourront être montrées au déposant (DFD-61, DFD-63). */
public enum MailEventKind {
    RECEIVED(true),
    CLASSIFIED(false),
    FORWARDED(true),
    ASSIGNED(false),
    /** Une étape est finie ; le document passe à la suivante. */
    STEP_DONE(false),
    /** Changé d'étape de travail, chez la même personne. */
    PLACED(false),
    SIGNED(false),
    /** Refusé, avec un motif : le document revient au guichet. */
    SIGNATURE_REFUSED(false),
    /** La copie a été remplacée : ce qui avait été signé ne vaut plus. */
    SIGNATURES_VOIDED(false),
    COMPLETED(true),
    RECEIPT_ISSUED(false),
    /** L'organisation du déposant a été invitée à s'inscrire. */
    ORGANIZATION_INVITED(false),
    SCAN_WAIVED(false),
    SCAN_REQUESTED(false),
    DUPLICATE_LINKED(false),
    DUPLICATE_UNLINKED(false);

    private final boolean isPublic;

    MailEventKind(boolean isPublic) {
        this.isPublic = isPublic;
    }

    public boolean isPublic() {
        return isPublic;
    }
}
