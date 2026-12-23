package ca.docgix.core.caller;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;

/** Le membre d'une organisation qui fait l'appel. {@code today} suit le fuseau de l'organisation, pas celui du serveur. */
public record Caller(UUID accountId, String fullName, UUID organizationId, String organizationName, String language,
                     ZoneId timeZone) {

    public LocalDate today() {
        return LocalDate.now(timeZone);
    }
}
