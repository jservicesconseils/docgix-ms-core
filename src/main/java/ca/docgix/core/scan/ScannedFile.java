package ca.docgix.core.scan;

import ca.docgix.core.common.ApiException;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.multipdf.PDFMergerUtility;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.graphics.image.JPEGFactory;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;

/**
 * Une copie numérisée, contrôlée et ramenée à un seul PDF. Le contenu décide du
 * format, pas le nom du fichier. L'antivirus viendra avec DFD-52.
 */
public record ScannedFile(byte[] content, int pageCount, String sha256) {

    /** Un PDF seul est gardé octet pour octet ; plusieurs morceaux sont assemblés dans l'ordre reçu. */
    public static ScannedFile from(List<byte[]> parts) {
        if (parts.isEmpty()) {
            throw ApiException.unreadableFile();
        }
        try {
            if (parts.size() == 1 && isPdf(parts.getFirst())) {
                try (PDDocument document = Loader.loadPDF(parts.getFirst())) {
                    return checked(parts.getFirst(), document.getNumberOfPages());
                }
            }
            try (PDDocument assembled = new PDDocument()) {
                for (byte[] part : parts) {
                    append(assembled, part);
                }
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                assembled.save(out);
                return checked(out.toByteArray(), assembled.getNumberOfPages());
            }
        } catch (IOException | IllegalArgumentException e) {
            // PDF abîmé ou protégé par mot de passe, image tronquée.
            throw ApiException.unreadableFile();
        }
    }

    private static void append(PDDocument assembled, byte[] part) throws IOException {
        if (isPdf(part)) {
            try (PDDocument document = Loader.loadPDF(part)) {
                new PDFMergerUtility().appendDocument(assembled, document);
            }
        } else if (isJpeg(part)) {
            appendPhoto(assembled, part);
        } else {
            throw ApiException.unreadableFile();
        }
    }

    /** La photo remplit une page A4, couchée ou debout selon sa forme. Le JPEG n'est pas recompressé. */
    private static void appendPhoto(PDDocument assembled, byte[] jpeg) throws IOException {
        PDImageXObject image = JPEGFactory.createFromByteArray(assembled, jpeg);
        PDRectangle a4 = image.getWidth() > image.getHeight()
                ? new PDRectangle(PDRectangle.A4.getHeight(), PDRectangle.A4.getWidth()) : PDRectangle.A4;
        PDPage page = new PDPage(a4);
        assembled.addPage(page);
        float scale = Math.min(a4.getWidth() / image.getWidth(), a4.getHeight() / image.getHeight());
        float width = image.getWidth() * scale;
        float height = image.getHeight() * scale;
        try (PDPageContentStream content = new PDPageContentStream(assembled, page)) {
            content.drawImage(image, (a4.getWidth() - width) / 2, (a4.getHeight() - height) / 2, width, height);
        }
    }

    private static ScannedFile checked(byte[] content, int pageCount) {
        if (pageCount == 0) {
            throw ApiException.unreadableFile();
        }
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(content);
            return new ScannedFile(content, pageCount, HexFormat.of().formatHex(digest));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static boolean isPdf(byte[] file) {
        return startsWith(file, '%', 'P', 'D', 'F', '-');
    }

    private static boolean isJpeg(byte[] file) {
        return startsWith(file, 0xFF, 0xD8, 0xFF);
    }

    private static boolean startsWith(byte[] file, int... signature) {
        for (int i = 0; i < signature.length; i++) {
            if (i >= file.length || (file[i] & 0xFF) != signature[i]) {
                return false;
            }
        }
        return true;
    }
}
