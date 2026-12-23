package ca.docgix.core.receipt;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Le reçu remis au déposant : une page A4 en noir et blanc, lisible sur une
 * imprimante ordinaire. Noto Sans est incorporée, car elle a les lettres de
 * l'ewe et des autres langues de la région (ɖ, ɛ, ƒ, ŋ, ɔ…).
 */
@Component
public class ReceiptDocument {

    /** {@code requestType} est nul tant que le courrier n'est pas classé. */
    public record Content(String organization, String reference, String code, String depositor, LocalDate receivedOn,
                          String requestType, int itemCount) {
    }

    private static final float MARGIN = 46;
    private static final float WIDTH = PDRectangle.A4.getWidth() - 2 * MARGIN;
    private static final float LINE_HEIGHT = 1.35f;
    private static final float QR_SIZE = 145;
    private static final int MAX_LINES = 3;

    private final String trackingUrl;
    private final byte[] regular = font("NotoSans-Regular.ttf");
    private final byte[] bold = font("NotoSans-Bold.ttf");

    public ReceiptDocument(@Value("${docgix.receipt.tracking-url}") String trackingUrl) {
        this.trackingUrl = trackingUrl;
    }

    public byte[] render(Content receipt, ReceiptLanguage texts) {
        try (PDDocument document = new PDDocument()) {
            document.getDocumentInformation().setTitle(texts.title + " " + receipt.reference());
            document.getDocumentCatalog().setLanguage(texts.locale.toLanguageTag());
            PDPage page = new PDPage(PDRectangle.A4);
            document.addPage(page);
            try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                new Page(content, load(document, regular), load(document, bold)).draw(receipt, texts);
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            document.save(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static PDFont load(PDDocument document, byte[] font) throws IOException {
        return PDType0Font.load(document, new ByteArrayInputStream(font));
    }

    private static byte[] font(String name) {
        try (InputStream in = ReceiptDocument.class.getResourceAsStream("/fonts/" + name)) {
            return in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Dessine de haut en bas ; {@code y} est la position courante. */
    private final class Page {

        private final PDPageContentStream content;
        private final PDFont regular;
        private final PDFont bold;
        private float y = PDRectangle.A4.getHeight() - MARGIN;

        Page(PDPageContentStream content, PDFont regular, PDFont bold) {
            this.content = content;
            this.regular = regular;
            this.bold = bold;
        }

        void draw(Content receipt, ReceiptLanguage texts) throws IOException {
            write("DocGix", bold, 18, MARGIN + WIDTH - width("DocGix", bold, 18), y - 18);
            paragraph(receipt.organization(), bold, 19, WIDTH - 90);
            paragraph(texts.office, regular, 14, WIDTH);
            y -= 14;
            content.setLineWidth(1.6f);
            line(MARGIN, y, MARGIN + WIDTH, y);
            y -= 18;
            paragraph(texts.title, bold, 28, WIDTH);
            paragraph(texts.intro, regular, 14, WIDTH);
            y -= 18;

            float top = y;
            qrCode(MARGIN, top - QR_SIZE);
            float x = MARGIN + QR_SIZE + 26;
            write(texts.reference, regular, 12, x, top - 16);
            write(receipt.reference(), bold, 24, x, top - 44);
            write(texts.code, regular, 12, x, top - 80);
            content.setLineWidth(1.6f);
            content.addRect(x, top - 134, width(receipt.code(), bold, 24) + 30, 44);
            content.stroke();
            write(receipt.code(), bold, 24, x + 15, top - 120);
            y = top - QR_SIZE - 24;

            List<String[]> rows = new ArrayList<>();
            rows.add(new String[]{texts.depositor, receipt.depositor()});
            rows.add(new String[]{texts.receivedOn,
                    receipt.receivedOn().format(DateTimeFormatter.ofPattern(texts.dateFormat, texts.locale))});
            if (receipt.requestType() != null) {
                rows.add(new String[]{texts.requestType, receipt.requestType()});
            }
            rows.add(new String[]{texts.items, String.valueOf(receipt.itemCount())});
            table(rows);

            y -= 24;
            paragraph(texts.tracking, bold, 18, WIDTH);
            y -= 6;
            step(1, texts.step1 + trackingUrl.replaceFirst("^https?://", ""));
            step(2, texts.step2);
            step(3, texts.step3);

            y = MARGIN + 34;
            paragraph(texts.notice, regular, 11, WIDTH);
        }

        private void table(List<String[]> rows) throws IOException {
            float labelWidth = WIDTH * 0.36f;
            float top = y;
            content.setLineWidth(1);
            for (String[] row : rows) {
                List<String> lines = wrap(row[1], regular, 14, WIDTH - labelWidth - 24);
                float height = lines.size() * 14 * LINE_HEIGHT + 18;
                write(row[0], bold, 14, MARGIN + 12, y - 24);
                for (int i = 0; i < lines.size(); i++) {
                    write(lines.get(i), regular, 14, MARGIN + labelWidth + 12, y - 24 - i * 14 * LINE_HEIGHT);
                }
                y -= height;
                line(MARGIN, y, MARGIN + WIDTH, y);
            }
            line(MARGIN, top, MARGIN + WIDTH, top);
            for (float x : new float[]{MARGIN, MARGIN + labelWidth, MARGIN + WIDTH}) {
                line(x, top, x, y);
            }
        }

        private void step(int number, String text) throws IOException {
            write(number + ".", bold, 14, MARGIN, y - 14);
            for (String line : wrap(text, regular, 14, WIDTH - 24)) {
                write(line, regular, 14, MARGIN + 24, y - 14);
                y -= 14 * LINE_HEIGHT;
            }
            y -= 6;
        }

        /** Mène au portail seulement : le code ne contient ni la référence ni le code secret. */
        private void qrCode(float left, float bottom) throws IOException {
            BitMatrix modules;
            try {
                modules = new QRCodeWriter().encode(trackingUrl, BarcodeFormat.QR_CODE, 0, 0,
                        Map.of(EncodeHintType.MARGIN, 0));
            } catch (WriterException e) {
                throw new IllegalStateException(e);
            }
            float side = QR_SIZE / modules.getWidth();
            for (int row = 0; row < modules.getHeight(); row++) {
                for (int column = 0; column < modules.getWidth(); column++) {
                    if (modules.get(column, row)) {
                        content.addRect(left + column * side, bottom + QR_SIZE - (row + 1) * side, side, side);
                    }
                }
            }
            content.fill();
        }

        private void paragraph(String text, PDFont font, float size, float maxWidth) throws IOException {
            for (String line : wrap(text, font, size, maxWidth)) {
                write(line, font, size, MARGIN, y - size);
                y -= size * LINE_HEIGHT;
            }
        }

        /** Coupe entre les mots, ou dans un mot trop long. Au-delà de {@link #MAX_LINES} lignes, finit par « … ». */
        private List<String> wrap(String raw, PDFont font, float size, float maxWidth) throws IOException {
            String text = printable(raw, font);
            List<String> lines = new ArrayList<>();
            while (width(text, font, size) > maxWidth) {
                int end = text.length();
                while (end > 1 && width(text.substring(0, end), font, size) > maxWidth) {
                    end = text.offsetByCodePoints(end, -1);
                }
                int space = text.lastIndexOf(' ', end);
                int cut = space > 0 ? space : end;
                lines.add(text.substring(0, cut));
                text = text.substring(cut).trim();
            }
            lines.add(text);
            if (lines.size() > MAX_LINES) {
                lines = new ArrayList<>(lines.subList(0, MAX_LINES));
                String last = lines.removeLast();
                lines.add(last.substring(0, last.offsetByCodePoints(last.length(), -1)) + "…");
            }
            return lines;
        }

        private void write(String text, PDFont font, float size, float x, float baseline) throws IOException {
            content.beginText();
            content.setFont(font, size);
            content.newLineAtOffset(x, baseline);
            content.showText(printable(text, font));
            content.endText();
        }

        private void line(float x1, float y1, float x2, float y2) throws IOException {
            content.moveTo(x1, y1);
            content.lineTo(x2, y2);
            content.stroke();
        }

        private float width(String text, PDFont font, float size) throws IOException {
            return font.getStringWidth(text) / 1000 * size;
        }

        /** Un caractère absent de la police (un émoji, par exemple) devient « ? » : il ne doit pas empêcher le reçu. */
        private String printable(String text, PDFont font) {
            StringBuilder printable = new StringBuilder();
            Normalizer.normalize(text, Normalizer.Form.NFC).codePoints().forEach(character -> {
                String glyph = Character.toString(character);
                try {
                    font.encode(glyph);
                    printable.append(glyph);
                } catch (IOException | IllegalArgumentException e) {
                    printable.append('?');
                }
            });
            return printable.toString();
        }
    }
}
