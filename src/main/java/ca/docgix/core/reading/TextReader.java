package ca.docgix.core.reading;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

/**
 * Le texte d'un PDF : celui qu'il contient déjà, ou sinon celui que Tesseract
 * lit sur l'image. Tesseract est un logiciel libre qui tourne sur notre serveur :
 * le courrier n'est envoyé à aucun service extérieur.
 */
@Component
public class TextReader {

    private static final Logger LOG = LoggerFactory.getLogger(TextReader.class);

    /** L'objet et le déposant sont au début ; lire tout un dossier ferait attendre l'agent pour rien. */
    private static final int MAX_PAGES = 3;
    /** En dessous, le « texte » d'une page n'est qu'un tampon ou un numéro ajouté à une image. */
    private static final int MIN_TEXT = 40;
    private static final float DPI = 300;
    private static final float MAX_SIDE = 3600;
    private static final int TIMEOUT_SECONDS = 30;

    private final String command;
    private final String languages;
    /** Une lecture occupe un processeur entier. */
    private final Semaphore slots = new Semaphore(Math.max(1, Runtime.getRuntime().availableProcessors() - 1));

    public TextReader(@Value("${docgix.reading.command}") String command,
                      @Value("${docgix.reading.languages}") String languages) {
        this.command = command;
        this.languages = languages;
    }

    /** Vide si rien n'est lisible. Une lecture ratée ne doit jamais empêcher d'enregistrer un courrier. */
    public String read(byte[] pdf) {
        StringBuilder text = new StringBuilder();
        try (PDDocument document = Loader.loadPDF(pdf)) {
            PDFRenderer renderer = new PDFRenderer(document);
            for (int page = 0; page < Math.min(MAX_PAGES, document.getNumberOfPages()); page++) {
                String written = writtenText(document, page);
                text.append(written.strip().length() >= MIN_TEXT ? written : recognize(renderer, document, page))
                        .append('\n');
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (IOException | RuntimeException e) {
            // Sans le contenu : le courrier d'un client n'a rien à faire dans un journal.
            LOG.warn("Lecture d'un document impossible : {}", e.toString());
        }
        return text.toString().strip();
    }

    private static String writtenText(PDDocument document, int page) throws IOException {
        PDFTextStripper stripper = new PDFTextStripper();
        stripper.setSortByPosition(true);
        stripper.setStartPage(page + 1);
        stripper.setEndPage(page + 1);
        return stripper.getText(document);
    }

    private String recognize(PDFRenderer renderer, PDDocument document, int page)
            throws IOException, InterruptedException {
        PDRectangle size = document.getPage(page).getCropBox();
        float scale = Math.min(DPI / 72, MAX_SIDE / Math.max(size.getWidth(), size.getHeight()));
        slots.acquire();
        Path image = Files.createTempFile("docgix-page", ".png");
        Path output = Files.createTempFile("docgix-text", ".txt");
        try {
            BufferedImage picture = renderer.renderImage(page, scale, ImageType.GRAY);
            ImageIO.write(picture, "png", image.toFile());
            ProcessBuilder builder = new ProcessBuilder(command, image.toString(), "stdout", "-l", languages,
                    "--dpi", String.valueOf(Math.round(scale * 72)));
            builder.environment().put("OMP_THREAD_LIMIT", "1");
            Process process = builder.redirectOutput(output.toFile())
                    .redirectError(ProcessBuilder.Redirect.DISCARD).start();
            if (!process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                throw new IOException("Tesseract n'a pas fini en " + TIMEOUT_SECONDS + " s");
            }
            if (process.exitValue() != 0) {
                throw new IOException("Tesseract a échoué, code " + process.exitValue());
            }
            return Files.readString(output, StandardCharsets.UTF_8);
        } finally {
            slots.release();
            Files.deleteIfExists(image);
            Files.deleteIfExists(output);
        }
    }
}
