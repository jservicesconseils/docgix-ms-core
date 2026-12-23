package ca.docgix.core.caller;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;

/** Le membre d'une organisation qui fait l'appel. {@code today} suit le fuseau de l'organisation, pas celui du serveur. */
public record Caller(UUID accountId, String fullName, UUID organizationId, String organizationName, String language,
                     ZoneId timeZone, String countryCode, String role, String token) {

    /** Consulte tout le registre. Les autres ne voient que les courriers qui leur sont adressés. */
    public boolean isMailReader() {
        return CurrentCaller.READERS.contains(role);
    }

    public boolean isMailAgent() {
        return CurrentCaller.MAIL_AGENTS.contains(role);
    }

    /** Sans le jeton, qui ne doit pas finir dans un journal. */
    @Override
    public String toString() {
        return "Caller[" + accountId + "]";
    }

    public LocalDate today() {
        return LocalDate.now(timeZone);
    }
}
