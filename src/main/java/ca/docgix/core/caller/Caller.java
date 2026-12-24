package ca.docgix.core.caller;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Set;
import java.util.UUID;

/** Le membre d'une organisation qui fait l'appel. {@code today} suit le fuseau de l'organisation, pas celui du serveur. */
public record Caller(UUID accountId, String email, String fullName, String jobTitle, UUID organizationId, String organizationName,
                     String language, ZoneId timeZone, String countryCode, Set<Permission> permissions, String token) {

    public boolean has(Permission permission) {
        return permissions.contains(permission);
    }

    /**
     * Voit tous les documents. Les autres ne voient que ceux qui leur sont
     * adressés. Enregistrer ou numériser un document oblige à pouvoir l'ouvrir.
     */
    public boolean readsAllMail() {
        return CurrentCaller.READERS.stream().anyMatch(this::has);
    }

    /** Agit aussi sur les documents confiés à d'autres. */
    public boolean managesAllMail() {
        return has(Permission.REGISTRY_FORWARD);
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
