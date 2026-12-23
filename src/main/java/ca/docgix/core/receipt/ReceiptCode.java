package ca.docgix.core.receipt;

import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.security.SecureRandom;

/** Le code secret du reçu, qui prouve qu'on a déposé le courrier. {@code text} ne doit être ni gardé ni journalisé. */
public record ReceiptCode(String text) {

    /** Sans 0, O, 1, I, L ni U : ce qui se confond à la lecture d'un papier. */
    private static final String ALPHABET = "23456789ABCDEFGHJKMNPQRSTVWXYZ";
    private static final int HALF = 4;

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final BCryptPasswordEncoder ENCODER = new BCryptPasswordEncoder();

    public static ReceiptCode random() {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < 2 * HALF; i++) {
            if (i == HALF) {
                text.append('-');
            }
            text.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
        }
        return new ReceiptCode(text.toString());
    }

    public String hash() {
        return ENCODER.encode(text);
    }

    public boolean matches(String hash) {
        return ENCODER.matches(text, hash);
    }

    @Override
    public String toString() {
        return "ReceiptCode[secret]";
    }
}
