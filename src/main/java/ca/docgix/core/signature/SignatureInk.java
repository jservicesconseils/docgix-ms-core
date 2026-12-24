package ca.docgix.core.signature;

import ca.docgix.core.common.ApiException;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Base64;
import java.util.Iterator;

/** Ce que le signataire a donné : une image (PNG), ou son nom écrit. L'un des deux est nul. */
public record SignatureInk(byte[] drawing, String typedName, Source source) {

    /** Tracée à l'écran, nom écrit au clavier, image importée, ou signature enregistrée à l'avance. */
    public enum Source {DRAWN, TYPED, IMPORTED, SAVED}

    private static final String PREFIX = "data:image/png;base64,";
    private static final int MAX_LENGTH = 400_000;
    private static final int MAX_SIDE = 4000;

    public static SignatureInk drawn(String dataUrl, Source source) {
        if (!dataUrl.startsWith(PREFIX) || dataUrl.length() > MAX_LENGTH) {
            throw ApiException.invalidSignature();
        }
        try {
            byte[] png = Base64.getDecoder().decode(dataUrl.substring(PREFIX.length()));
            requireReasonableSize(png);
            if (ImageIO.read(new ByteArrayInputStream(png)) == null) {
                throw ApiException.invalidSignature();
            }
            return new SignatureInk(png, null, source);
        } catch (IOException | IllegalArgumentException e) {
            throw ApiException.invalidSignature();
        }
    }

    public static SignatureInk typed(String name) {
        return new SignatureInk(null, name.trim(), Source.TYPED);
    }

    /** Déjà vérifiée quand la personne l'a enregistrée. */
    public static SignatureInk saved(byte[] png) {
        return new SignatureInk(png, null, Source.SAVED);
    }

    public static String toDataUrl(byte[] png) {
        return PREFIX + Base64.getEncoder().encodeToString(png);
    }

    /** Lit l'en-tête seulement : une petite image peut en annoncer une immense. */
    private static void requireReasonableSize(byte[] png) throws IOException {
        try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(png))) {
            Iterator<ImageReader> readers = ImageIO.getImageReadersByFormatName("png");
            ImageReader reader = readers.next();
            try {
                reader.setInput(in);
                if (reader.getWidth(0) > MAX_SIDE || reader.getHeight(0) > MAX_SIDE) {
                    throw ApiException.invalidSignature();
                }
            } finally {
                reader.dispose();
            }
        }
    }
}
