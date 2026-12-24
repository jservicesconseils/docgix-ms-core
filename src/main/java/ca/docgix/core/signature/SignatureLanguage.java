package ca.docgix.core.signature;

import java.util.Locale;

/** Les textes de la page de signature et du courriel qui porte le code. */
public enum SignatureLanguage {
    FR(Locale.FRENCH, "Page de signature électronique", "Document", "Objet", "Signé par", "Fonction", "Signé le",
            "Identité confirmée", "code à usage unique envoyé à ", "Signature", "tracée à l’écran", "nom écrit au clavier",
            "image importée par le signataire", "signature enregistrée par le signataire, appliquée",
            "Version signée", "Empreinte SHA-256 de cette version", "Adresse IP", "Appareil",
            "Le signataire a lu cette version du document, a confirmé son identité avec le code reçu par courriel, "
                    + "puis a accepté de la signer électroniquement. DocGix a ajouté cette page à ce moment et conserve "
                    + "la version signée : si elle avait changé depuis, son empreinte ne serait plus la même.",
            "d MMMM yyyy 'à' HH:mm (zzz)",
            "Votre code pour signer : %s",
            """
            Bonjour %s,

            Votre code pour signer le document %s (%s) : %s

            Il est valable 10 minutes. Ne le donnez à personne.
            Si vous n’avez pas demandé à signer, ignorez ce courriel.

            DocGix, %s"""),
    EN(Locale.ENGLISH, "Electronic signature page", "Document", "Subject", "Signed by", "Position", "Signed on",
            "Identity confirmed", "one-time code sent to ", "Signature", "drawn on screen", "name typed",
            "image imported by the signer", "signature saved by the signer, applied",
            "Version signed", "SHA-256 fingerprint of this version", "IP address", "Device",
            "The signer read this version of the document, confirmed their identity with the code received by email, "
                    + "then agreed to sign it electronically. DocGix added this page at that moment and keeps the "
                    + "version signed: had it changed since, its fingerprint would no longer be the same.",
            "MMMM d, yyyy 'at' HH:mm (zzz)",
            "Your code to sign: %s",
            """
            Hello %s,

            Your code to sign the document %s (%s): %s

            It is valid for 10 minutes. Do not give it to anyone.
            If you did not ask to sign, ignore this email.

            DocGix, %s""");

    final Locale locale;
    final String title;
    final String document;
    final String subject;
    final String signer;
    final String jobTitle;
    final String signedAt;
    final String identity;
    final String code;
    final String signature;
    private final String drawn;
    private final String typed;
    private final String imported;
    private final String saved;
    final String version;
    final String fingerprint;
    final String ip;
    final String device;
    final String notice;
    final String dateFormat;
    private final String emailSubject;
    private final String emailText;

    SignatureLanguage(Locale locale, String title, String document, String subject, String signer, String jobTitle,
                      String signedAt, String identity, String code, String signature, String drawn, String typed,
                      String imported, String saved,
                      String version, String fingerprint, String ip, String device, String notice, String dateFormat,
                      String emailSubject, String emailText) {
        this.locale = locale;
        this.title = title;
        this.document = document;
        this.subject = subject;
        this.signer = signer;
        this.jobTitle = jobTitle;
        this.signedAt = signedAt;
        this.identity = identity;
        this.code = code;
        this.signature = signature;
        this.drawn = drawn;
        this.typed = typed;
        this.imported = imported;
        this.saved = saved;
        this.version = version;
        this.fingerprint = fingerprint;
        this.ip = ip;
        this.device = device;
        this.notice = notice;
        this.dateFormat = dateFormat;
        this.emailSubject = emailSubject;
        this.emailText = emailText;
    }

    String source(SignatureInk.Source source) {
        return switch (source) {
            case DRAWN -> drawn;
            case TYPED -> typed;
            case IMPORTED -> imported;
            case SAVED -> saved;
        };
    }

    /** La langue de l'organisation. */
    public static SignatureLanguage of(String language) {
        return "en".equals(language) ? EN : FR;
    }

    public String emailSubject(String reference) {
        return emailSubject.formatted(reference);
    }

    public String emailText(String name, String reference, String subject, String code, String organization) {
        return emailText.formatted(name, reference, subject, code, organization);
    }
}
