package ca.docgix.core.email;

/** Envoie un courriel en texte simple. Lève une exception si le service d'envoi le refuse. */
public interface Mailer {

    void send(String to, String subject, String text);
}
