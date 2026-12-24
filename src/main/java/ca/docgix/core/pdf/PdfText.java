package ca.docgix.core.pdf;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType0Font;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;

/**
 * Le texte des PDF que DocGix fabrique. Noto Sans est incorporée, car elle a les
 * lettres de l'ewe et des autres langues de la région (ɖ, ɛ, ƒ, ŋ, ɔ…).
 */
public final class PdfText {

    private static final byte[] REGULAR = font("NotoSans-Regular.ttf");
    private static final byte[] BOLD = font("NotoSans-Bold.ttf");

    private PdfText() {
    }

    public static PDFont regular(PDDocument document) throws IOException {
        return PDType0Font.load(document, new ByteArrayInputStream(REGULAR));
    }

    public static PDFont bold(PDDocument document) throws IOException {
        return PDType0Font.load(document, new ByteArrayInputStream(BOLD));
    }

    /** Coupe entre les mots, ou dans un mot trop long. Au-delà de {@code maxLines} lignes, finit par « … ». */
    public static List<String> wrap(String raw, PDFont font, float size, float maxWidth, int maxLines)
            throws IOException {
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
        if (lines.size() > maxLines) {
            lines = new ArrayList<>(lines.subList(0, maxLines));
            String last = lines.removeLast();
            lines.add(last.substring(0, last.offsetByCodePoints(last.length(), -1)) + "…");
        }
        return lines;
    }

    public static float width(String text, PDFont font, float size) throws IOException {
        return font.getStringWidth(text) / 1000 * size;
    }

    /** Un caractère absent de la police (un émoji, par exemple) devient « ? » : il ne doit pas empêcher le document. */
    public static String printable(String text, PDFont font) {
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

    private static byte[] font(String name) {
        try (InputStream in = PdfText.class.getResourceAsStream("/fonts/" + name)) {
            return in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
