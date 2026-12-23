package ca.docgix.core.setup;

import java.text.Normalizer;
import java.util.Locale;

/** Les trois lettres qui ouvrent les références : « Mairie de Novikopé » donne NVK. */
final class ReferencePrefix {

    private static final int LENGTH = 3;

    private ReferencePrefix() {
    }

    static String from(String organizationName) {
        String ascii = Normalizer.normalize(organizationName, Normalizer.Form.NFD).replaceAll("\\p{M}", "")
                .toUpperCase(Locale.ROOT);
        String word = "";
        for (String candidate : ascii.split("[^A-Z]+")) {
            // Le dernier mot est d'habitude le nom propre ; les mots plus courts disent peu.
            if (candidate.length() >= LENGTH) {
                word = candidate;
            }
        }
        if (word.isEmpty()) {
            return "ORG";
        }
        String consonants = word.charAt(0) + word.substring(1).replaceAll("[AEIOUY]", "");
        return (consonants.length() >= LENGTH ? consonants : word).substring(0, LENGTH);
    }
}
