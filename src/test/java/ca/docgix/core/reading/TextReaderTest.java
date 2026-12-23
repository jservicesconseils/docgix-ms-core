package ca.docgix.core.reading;

import ca.docgix.core.scan.ScannedFile;
import ca.docgix.core.scan.ScannedFileTest;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;

import javax.imageio.ImageIO;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class TextReaderTest {

    private final TextReader reader = new TextReader("tesseract", "fra+eng");

    /** Il faut Tesseract et son français sur la machine (README). */
    static boolean tesseractInstalled() {
        try {
            Process process = new ProcessBuilder("tesseract", "--list-langs").redirectErrorStream(true).start();
            String languages = new String(process.getInputStream().readAllBytes());
            return process.waitFor() == 0 && languages.contains("fra") && languages.contains("eng");
        } catch (IOException e) {
            return false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    @Test
    @EnabledIf("tesseractInstalled")
    void photoOfALetter_isRead() throws IOException {
        String text = reader.read(ScannedFile.from(List.of(photo())).content());
        assertThat(text).contains("Objet : Demande d").contains("Mensah").contains("90 12 34 56");
    }

    @Test
    void missingTesseract_orBlankPage_givesNoText() throws IOException {
        byte[] photo = ScannedFile.from(List.of(photo())).content();
        assertThat(new TextReader("/introuvable/tesseract", "fra").read(photo)).isEmpty();
        assertThat(reader.read(ScannedFileTest.pdf(1, null))).isEmpty();
    }

    private static byte[] photo() throws IOException {
        try (PDDocument document = Loader.loadPDF(LetterParserTest.letter(LetterParserTest.LETTER))) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(new PDFRenderer(document).renderImageWithDPI(0, 180), "jpg", out);
            return out.toByteArray();
        }
    }
}
