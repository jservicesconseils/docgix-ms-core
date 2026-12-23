package ca.docgix.core.setup;

import java.util.List;

/**
 * Les listes du guichet dont chaque choix a un effet dans l'application, plus les
 * lieux de rangement. L'organisation choisit les mots ; {@code kinds} dit quels
 * effets existent (MailChannel, Originals et MovementKind).
 */
public enum MailroomList {
    /** Comment le courrier est arrivé. */
    CHANNELS("COUNTER", "POST", "ONLINE"),
    /** Ce que deviennent les documents originaux. */
    ORIGINALS("KEPT", "RETURNED", "NONE"),
    /** Où part l'original papier. */
    MOVEMENTS("STORED", "HANDED_OVER", "RETURNED"),
    PLACES;

    private final List<String> kinds;

    MailroomList(String... kinds) {
        this.kinds = List.of(kinds);
    }

    boolean accepts(String kind) {
        return kinds.isEmpty() ? kind == null : kinds.contains(kind);
    }

    /** Sans aucun choix, le formulaire ne pourrait plus être rempli. Un lieu, lui, peut s'écrire à la main. */
    boolean needsAChoice() {
        return !kinds.isEmpty();
    }
}
