package ca.docgix.core.scan;

import ca.docgix.core.common.ApiException;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

public class ScannedFileTest {

    @Test
    void singlePdf_isKeptAsIs() throws IOException {
        byte[] pdf = pdf(3, null);
        ScannedFile file = ScannedFile.from(List.of(pdf));
        assertThat(file.pageCount()).isEqualTo(3);
        assertThat(file.content()).isEqualTo(pdf);
        assertThat(file.sha256()).hasSize(64);
    }

    @Test
    void photosAndPdf_becomeOnePdfInOrder() throws IOException {
        ScannedFile file = ScannedFile.from(List.of(jpeg(800, 400), pdf(2, null), jpeg(400, 800)));
        assertThat(file.pageCount()).isEqualTo(4);
        try (PDDocument document = Loader.loadPDF(file.content())) {
            assertThat(document.getPage(0).getMediaBox().getWidth()).isGreaterThan(800);
            assertThat(document.getPage(3).getMediaBox().getWidth()).isLessThan(600);
        }
    }

    @Test
    void anythingElse_isRefused() throws IOException {
        byte[] pdf = pdf(1, null);
        assertRefused(List.of());
        assertRefused(List.of("<html></html>".getBytes()));
        assertRefused(List.of(Arrays.copyOf(jpeg(50, 50), 20)));
        assertRefused(List.of("%PDF-1.7 rien".getBytes()));
        assertRefused(List.of(pdf(1, "secret")));
        assertRefused(List.of(pdf, "GIF89a".getBytes()));
    }

    private static void assertRefused(List<byte[]> parts) {
        assertThat(catchThrowableOfType(ApiException.class, () -> ScannedFile.from(parts)).getCode())
                .isEqualTo("UNREADABLE_FILE");
    }

    public static byte[] jpeg(int width, int height) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), "jpg", out);
        return out.toByteArray();
    }

    public static byte[] pdf(int pages, String password) throws IOException {
        try (PDDocument document = new PDDocument()) {
            for (int i = 0; i < pages; i++) {
                document.addPage(new PDPage());
            }
            if (password != null) {
                document.protect(new StandardProtectionPolicy(password, password, new AccessPermission()));
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            document.save(out);
            return out.toByteArray();
        }
    }
}
