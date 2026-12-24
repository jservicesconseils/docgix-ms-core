package ca.docgix.core.mail;

/** Où en est le courrier. Calculé, jamais enregistré (voir Mail.getStatus). */
public enum MailStatus {
    TO_CLASSIFY,
    TO_FORWARD,
    FORWARDED,
    COMPLETED,
    DUPLICATE
}
