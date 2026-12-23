package ca.docgix.core.receipt;

import java.util.Locale;

/** Les textes du reçu. En minuscules, comme le paramètre {@code language} de l'API. */
public enum ReceiptLanguage {
    fr(Locale.FRENCH, "Bureau du courrier", "Reçu de dépôt", "Nous avons bien reçu votre courrier.", "Référence",
            "Code secret, à garder pour vous", "Déposé par", "Reçu le", "Type de demande", "Pièces remises",
            "Suivre votre courrier", "Scannez le code ou ouvrez ", "Entrez la référence et votre code secret",
            "Voyez à quelle étape se trouve votre courrier",
            "Ce reçu confirme le dépôt. Il ne veut pas dire que le dossier est complet ou accepté.",
            "EEEE d MMMM yyyy"),
    en(Locale.ENGLISH, "Mail office", "Deposit receipt", "We have received your mail.", "Reference",
            "Secret code, keep it to yourself", "Deposited by", "Received on", "Request type", "Items handed in",
            "Track your mail", "Scan the code or open ", "Enter the reference and your secret code",
            "See which step your mail has reached",
            "This receipt confirms the deposit. It does not mean the file is complete or accepted.",
            "EEEE, MMMM d, yyyy");

    final Locale locale;
    final String office;
    final String title;
    final String intro;
    final String reference;
    final String code;
    final String depositor;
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
                    String depositor, String receivedOn, String requestType, String items, String tracking,
                    String step1, String step2, String step3, String notice, String dateFormat) {
        this.locale = locale;
        this.office = office;
        this.title = title;
        this.intro = intro;
        this.reference = reference;
        this.code = code;
        this.depositor = depositor;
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
