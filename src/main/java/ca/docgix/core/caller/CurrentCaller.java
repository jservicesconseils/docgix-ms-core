package ca.docgix.core.caller;

import ca.docgix.core.common.ApiException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

import java.time.ZoneId;
import java.util.Arrays;
import java.util.Collection;
import java.util.EnumSet;
import java.util.Set;

/**
 * Qui appelle, et avec quel droit. Les droits viennent des groupes de la
 * personne, gérés dans docgix-ms-identity.
 */
@Component
public class CurrentCaller {

    static final Set<Permission> READERS =
            EnumSet.of(Permission.REGISTRY_READ, Permission.FRONT_DESK_REGISTER, Permission.SCAN_ADD);

    private final IdentityClient identity;

    public CurrentCaller(IdentityClient identity) {
        this.identity = identity;
    }

    /** Un membre dont au moins un groupe donne l'un de ces droits. */
    public Caller withAny(Jwt jwt, Permission... permissions) {
        return withAny(jwt, Arrays.asList(permissions));
    }

    /** Consulte tout le registre sans rien changer. */
    public Caller reader(Jwt jwt) {
        return withAny(jwt, READERS);
    }

    private Caller withAny(Jwt jwt, Collection<Permission> permissions) {
        Caller caller = member(jwt);
        if (permissions.stream().noneMatch(caller::has)) {
            throw ApiException.forbidden();
        }
        return caller;
    }

    /** Tout membre d'une organisation : il voit les courriers adressés à lui ou à son service. */
    public Caller member(Jwt jwt) {
        IdentityAccount account = identity.account(jwt.getTokenValue());
        IdentityAccount.Organization organization = account.organization();
        if (organization == null) {
            throw ApiException.forbidden();
        }
        if (account.mfaRequired() && !account.mfaEnabled()) {
            throw ApiException.mfaRequired();
        }
        return new Caller(account.id(), account.email(), account.fullName(), account.jobTitle(),
                organization.id(), organization.name(),
                organization.language(), ZoneId.of(organization.timeZone()),
                organization.countryCode(), Permission.of(account.permissions()), jwt.getTokenValue());
    }
}
