package ca.docgix.core.caller;

import java.util.Set;
import java.util.UUID;

/** La réponse de {@code GET /me} de docgix-ms-identity (AccountResponse), réduite à ce qui sert ici. */
public record IdentityAccount(UUID id, Set<String> permissions, String email, String fullName, String jobTitle,
                              boolean mfaEnabled, boolean mfaRequired, Organization organization) {

    public IdentityAccount {
        permissions = permissions == null ? Set.of() : Set.copyOf(permissions);
    }

    public record Organization(UUID id, String name, String countryCode, String language, String timeZone) {
    }
}
