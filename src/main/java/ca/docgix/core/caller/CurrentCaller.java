package ca.docgix.core.caller;

import ca.docgix.core.common.ApiException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

import java.time.ZoneId;
import java.util.Set;

/**
 * Qui appelle, et avec quel droit.
 */
@Component
public class CurrentCaller {

    private static final String ADMIN = "ORGANIZATION_ADMIN";
    static final Set<String> MAIL_AGENTS = Set.of(ADMIN, "FRONT_DESK", "SUPERVISOR");
    static final Set<String> READERS = Set.of(ADMIN, "FRONT_DESK", "SUPERVISOR", "AUDITOR");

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

    /** Tout membre d'une organisation : il voit les courriers adressés à lui ou à son service. */
    public Caller member(Jwt jwt) {
        return withRole(jwt, null);
    }

    /** {@code roles} nul : n'importe quel rôle. */
    private Caller withRole(Jwt jwt, Set<String> roles) {
        IdentityAccount account = identity.account(jwt.getTokenValue());
        IdentityAccount.Organization organization = account.organization();
        if (organization == null || (roles != null && !roles.contains(account.role()))) {
            throw ApiException.forbidden();
        }
        if (account.mfaRequired() && !account.mfaEnabled()) {
            throw ApiException.mfaRequired();
        }
        return new Caller(account.id(), account.fullName(), organization.id(), organization.name(),
                organization.language(), ZoneId.of(organization.timeZone()),
                organization.countryCode(), account.role(), jwt.getTokenValue());
    }
}
