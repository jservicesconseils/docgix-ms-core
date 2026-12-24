package ca.docgix.core.depositor;

import ca.docgix.core.caller.CurrentCaller;
import ca.docgix.core.caller.IdentityClient;
import ca.docgix.core.caller.Permission;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/** Retrouver au guichet l'organisation d'un déposant, puis son nom. */
@RestController
@RequestMapping("/api/v1/depositors/organizations")
public class DepositorController {

    private final DepositorService depositors;
    private final CurrentCaller current;

    public DepositorController(DepositorService depositors, CurrentCaller current) {
        this.depositors = depositors;
        this.current = current;
    }

    @GetMapping
    public List<DepositorService.FoundOrganization> search(@AuthenticationPrincipal Jwt jwt,
                                                           @RequestParam String query) {
        return depositors.search(current.withAny(jwt, Permission.FRONT_DESK_REGISTER), query);
    }

    /** Quelques noms seulement, à partir de trois lettres (OrganizationSearchController, docgix-ms-identity). */
    @GetMapping("/{id}/people")
    public List<IdentityClient.PersonMatch> searchPeople(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
                                                         @RequestParam String query) {
        return depositors.searchPeople(current.withAny(jwt, Permission.FRONT_DESK_REGISTER), id, query);
    }
}
