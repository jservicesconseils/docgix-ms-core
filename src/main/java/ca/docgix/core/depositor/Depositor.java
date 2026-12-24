package ca.docgix.core.depositor;

import java.util.UUID;

/**
 * Qui dépose un document.
 *
 * @param organization   nulle pour un particulier
 * @param organizationId nul si l'organisation n'est pas inscrite sur DocGix
 * @param accountId      nul si la personne n'y a pas de compte
 */
public record Depositor(String name, String organization, UUID organizationId, UUID accountId) {
}
