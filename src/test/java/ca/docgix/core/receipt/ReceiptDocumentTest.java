package ca.docgix.core.receipt;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class ReceiptDocumentTest {

    private final ReceiptDocument receipts = new ReceiptDocument("https://docgix.example/suivi");

    @Test
    void frenchReceipt_saysEverythingTheDepositorNeeds() throws IOException {
        assertThat(text(receipt("Afi Mensah", "Demande d’autorisation"), ReceiptLanguage.fr))
                .contains("Mairie de Novikopé", "Reçu de dépôt", "NVK-2026-004187", "K7M4-29QX", "Afi Mensah",
                        "Au nom de", "Transit Atlantique",
                        "mardi 22 décembre 2026", "Demande d’autorisation", "docgix.example/suivi");
    }

    @Test
    void englishReceipt() throws IOException {
        assertThat(text(receipt("Afi Mensah", "Permit request"), ReceiptLanguage.en))
                .contains("Deposit receipt", "Tuesday, December 22, 2026", "Items handed in");
    }

    @Test
    void unclassifiedMail_hasNoRequestTypeLine() throws IOException {
        assertThat(text(receipt("Afi Mensah", null), ReceiptLanguage.fr)).doesNotContain("Type de demande");
    }

    @Test
    void eweLetters_longNames_andUnknownCharacters_stayOnOnePage() throws IOException {
        assertThat(text(receipt("Kɔƒi Ŋuɖɔɖɔ Ʋɛtɔ 😀", "Facture"), ReceiptLanguage.fr))
                .contains("Kɔƒi Ŋuɖɔɖɔ Ʋɛtɔ ?");
        assertThat(text(receipt("Association ".repeat(16), "A".repeat(100)), ReceiptLanguage.fr))
                .contains("Voyez à quelle étape");
        text(receipt("X".repeat(200), "Facture"), ReceiptLanguage.fr);
    }

    private static ReceiptDocument.Content receipt(String depositor, String type) {
        return new ReceiptDocument.Content("Mairie de Novikopé", "NVK-2026-004187", "K7M4-29QX", depositor,
                "Transit Atlantique", LocalDate.of(2026, 12, 22), type, 3);
    }

    private String text(ReceiptDocument.Content receipt, ReceiptLanguage language) throws IOException {
        byte[] pdf = receipts.render(receipt, language);
        // Gardé dans target/ pour pouvoir le regarder.
        Files.write(Path.of("target/receipt-" + language + ".pdf"), pdf);
        try (PDDocument document = Loader.loadPDF(pdf)) {
            assertThat(document.getNumberOfPages()).isEqualTo(1);
            return new PDFTextStripper().getText(document);
        }
    }
}
