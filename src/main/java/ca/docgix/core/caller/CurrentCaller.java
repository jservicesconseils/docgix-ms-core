package ca.docgix.core.caller;

import ca.docgix.core.common.ApiException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

import java.time.ZoneId;
import java.util.Set;

/**
 * Qui appelle, et avec quel droit. Les autres rôles n'ont pas accès au registre :
 * ils recevront leurs courriers dans leur boîte de tâches (DFD-46).
 */
@Component
public class CurrentCaller {

    private static final String ADMIN = "ORGANIZATION_ADMIN";
    private static final Set<String> MAIL_AGENTS = Set.of(ADMIN, "FRONT_DESK", "SUPERVISOR");
    private static final Set<String> READERS = Set.of(ADMIN, "FRONT_DESK", "SUPERVISOR", "AUDITOR");

    private final IdentityClient identity;

    public CurrentCaller(IdentityClient identity) {
        this.identity = identity;
    }

    public Caller admin(Jwt jwt) {
        return withRole(jwt, Set.of(ADMIN));
    }

    /** Enregistre, numérise, classe et transmet. */
    public Caller mailAgent(Jwt jwt) {
        return withRole(jwt, MAIL_AGENTS);
    }

    /** Consulte sans rien changer : un auditeur en fait partie. */
    public Caller reader(Jwt jwt) {
        return withRole(jwt, READERS);
    }

    private Caller withRole(Jwt jwt, Set<String> roles) {
        IdentityAccount account = identity.account(jwt.getTokenValue());
        IdentityAccount.Organization organization = account.organization();
        if (organization == null || !roles.contains(account.role())) {
            throw ApiException.forbidden();
        }
        if (account.mfaRequired() && !account.mfaEnabled()) {
            throw ApiException.mfaRequired();
        }
        return new Caller(account.id(), account.fullName(), organization.id(), organization.name(),
                organization.language(), ZoneId.of(organization.timeZone()));
    }
}
