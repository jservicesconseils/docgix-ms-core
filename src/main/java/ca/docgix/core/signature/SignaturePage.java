package ca.docgix.core.signature;

import ca.docgix.core.common.ApiException;
import ca.docgix.core.pdf.PdfText;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.util.Matrix;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/** La page ajoutée à la fin du document : la signature, et ce qui permet de la vérifier. */
public final class SignaturePage {

    /** {@code signedAt} dans le fuseau de l'organisation. {@code jobTitle} et {@code device} peuvent être nuls. */
    public record Content(String organization, String reference, String subject, String signer, String jobTitle,
                          String email, ZonedDateTime signedAt, SignatureInk ink, int version, String sha256,
                          String ip, String device) {
    }

    private static final float MARGIN = 46;
    private static final float WIDTH = PDRectangle.A4.getWidth() - 2 * MARGIN;
    private static final float LINE_HEIGHT = 1.35f;
    private static final float BOX_HEIGHT = 120;
    private static final float LABEL_WIDTH = WIDTH * 0.36f;

    private final PDPageContentStream stream;
    private final PDFont regular;
    private final PDFont bold;
    private float y = PDRectangle.A4.getHeight() - MARGIN;

    private SignaturePage(PDPageContentStream stream, PDFont regular, PDFont bold) {
        this.stream = stream;
        this.regular = regular;
        this.bold = bold;
    }

    public static byte[] append(byte[] pdf, Content content, SignatureLanguage texts) {
        try (PDDocument document = Loader.loadPDF(pdf)) {
            // Un PDF lisible sans mot de passe peut être chiffré : il ne se réenregistre pas tel quel.
            document.setAllSecurityToBeRemoved(true);
            PDPage page = new PDPage(PDRectangle.A4);
            document.addPage(page);
            PDImageXObject drawing = content.ink().drawing() == null ? null
                    : PDImageXObject.createFromByteArray(document, content.ink().drawing(), "signature");
            try (PDPageContentStream stream = new PDPageContentStream(document, page)) {
                new SignaturePage(stream, PdfText.regular(document), PdfText.bold(document))
                        .draw(content, drawing, texts);
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            document.save(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw ApiException.unreadableFile();
        }
    }

    private void draw(Content content, PDImageXObject drawing, SignatureLanguage texts) throws IOException {
        paragraph(content.organization(), bold, 15, 2);
        y -= 8;
        stream.setLineWidth(1.4f);
        line(MARGIN, y, MARGIN + WIDTH, y);
        y -= 16;
        paragraph(texts.title, bold, 22, 1);
        y -= 14;

        stream.setLineWidth(1);
        stream.addRect(MARGIN, y - BOX_HEIGHT, WIDTH, BOX_HEIGHT);
        stream.stroke();
        if (drawing == null) {
            slanted(content.ink().typedName(), y - BOX_HEIGHT / 2 - 10);
        } else {
            float scale = Math.min((WIDTH - 40) / drawing.getWidth(), (BOX_HEIGHT - 16) / drawing.getHeight());
            stream.drawImage(drawing, MARGIN + 20, y - BOX_HEIGHT + 8, drawing.getWidth() * scale,
                    drawing.getHeight() * scale);
        }
        y -= BOX_HEIGHT + 20;

        float top = y;
        line(MARGIN, top, MARGIN + WIDTH, top);
        row(texts.signer, content.signer());
        row(texts.jobTitle, content.jobTitle());
        row(texts.signedAt, content.signedAt().format(DateTimeFormatter.ofPattern(texts.dateFormat, texts.locale)));
        row(texts.document, content.reference());
        row(texts.subject, content.subject());
        row(texts.identity, texts.code + content.email());
        row(texts.signature, content.ink().drawing() == null ? texts.typed : texts.drawn);
        row(texts.version, String.valueOf(content.version()));
        row(texts.fingerprint, content.sha256());
        row(texts.ip, content.ip());
        row(texts.device, content.device());
        for (float x : new float[]{MARGIN, MARGIN + LABEL_WIDTH, MARGIN + WIDTH}) {
            line(x, top, x, y);
        }
        y -= 16;
        paragraph(texts.notice, regular, 10, 6);
    }

    private void row(String label, String value) throws IOException {
        if (value == null || value.isBlank()) {
            return;
        }
        List<String> labels = PdfText.wrap(label, bold, 11, LABEL_WIDTH - 20, 2);
        List<String> values = PdfText.wrap(value, regular, 11, WIDTH - LABEL_WIDTH - 20, 3);
        for (int i = 0; i < labels.size(); i++) {
            write(labels.get(i), bold, 11, MARGIN + 10, y - 18 - i * 11 * LINE_HEIGHT);
        }
        for (int i = 0; i < values.size(); i++) {
            write(values.get(i), regular, 11, MARGIN + LABEL_WIDTH + 10, y - 18 - i * 11 * LINE_HEIGHT);
        }
        y -= Math.max(labels.size(), values.size()) * 11 * LINE_HEIGHT + 12;
        line(MARGIN, y, MARGIN + WIDTH, y);
    }

    private void paragraph(String text, PDFont font, float size, int maxLines) throws IOException {
        for (String line : PdfText.wrap(text, font, size, WIDTH, maxLines)) {
            write(line, font, size, MARGIN, y - size);
            y -= size * LINE_HEIGHT;
        }
    }

    /** Le nom écrit au clavier, penché comme une signature et réduit s'il est long. */
    private void slanted(String name, float baseline) throws IOException {
        String text = PdfText.printable(name, regular);
        float size = Math.min(30, 30 * (WIDTH - 60) / PdfText.width(text, regular, 30));
        stream.beginText();
        stream.setFont(regular, size);
        stream.setTextMatrix(new Matrix(1, 0, 0.28f, 1, MARGIN + 20, baseline));
        stream.showText(text);
        stream.endText();
    }

    private void write(String text, PDFont font, float size, float x, float baseline) throws IOException {
        stream.beginText();
        stream.setFont(font, size);
        stream.newLineAtOffset(x, baseline);
        stream.showText(text);
        stream.endText();
    }

    private void line(float x1, float y1, float x2, float y2) throws IOException {
        stream.moveTo(x1, y1);
        stream.lineTo(x2, y2);
        stream.stroke();
    }
}
