package ca.docgix.core.receipt;

import java.util.Locale;

/** Les textes du reçu. En minuscules, comme le paramètre {@code language} de l'API. */
public enum ReceiptLanguage {
    fr(Locale.FRENCH, "Guichet", "Reçu de dépôt", "Nous avons bien reçu votre document.", "Référence",
            "Code secret, à garder pour vous", "Déposé par", "Au nom de", "Reçu le", "Type de document", "Pièces remises",
            "Suivre votre document", "Scannez le code ou ouvrez ", "Entrez la référence et votre code secret",
            "Voyez à quelle étape se trouve votre document",
            "Ce reçu confirme le dépôt. Il ne veut pas dire que le dossier est complet ou accepté.",
            "EEEE d MMMM yyyy"),
    en(Locale.ENGLISH, "Front desk", "Deposit receipt", "We have received your document.", "Reference",
            "Secret code, keep it to yourself", "Deposited by", "On behalf of", "Received on", "Document type", "Items handed in",
            "Track your document", "Scan the code or open ", "Enter the reference and your secret code",
            "See which step your document has reached",
            "This receipt confirms the deposit. It does not mean the file is complete or accepted.",
            "EEEE, MMMM d, yyyy");

    final Locale locale;
    final String office;
    final String title;
    final String intro;
    final String reference;
    final String code;
    final String depositor;
    final String organization;
    final String receivedOn;
    final String requestType;
    final String items;
    final String tracking;
    final String step1;
    final String step2;
    final String step3;
    final String notice;
    final String dateFormat;

    ReceiptLanguage(Locale locale, String office, String title, String intro, String reference, String code,
                    String depositor, String organization, String receivedOn, String requestType, String items, String tracking,
                    String step1, String step2, String step3, String notice, String dateFormat) {
        this.locale = locale;
        this.office = office;
        this.title = title;
        this.intro = intro;
        this.reference = reference;
        this.code = code;
        this.depositor = depositor;
        this.organization = organization;
        this.receivedOn = receivedOn;
        this.requestType = requestType;
        this.items = items;
        this.tracking = tracking;
        this.step1 = step1;
        this.step2 = step2;
        this.step3 = step3;
        this.notice = notice;
        this.dateFormat = dateFormat;
    }
}
