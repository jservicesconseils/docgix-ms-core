package ca.docgix.core.caller;

import java.util.UUID;

/** La réponse de {@code GET /me} de docgix-ms-identity (AccountResponse), réduite à ce qui sert ici. */
public record IdentityAccount(UUID id, String role, String fullName, boolean mfaEnabled, boolean mfaRequired,
                              Organization organization) {

    public record Organization(UUID id, String name, String countryCode, String language, String timeZone) {
    }
}
