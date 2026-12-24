package ca.docgix.core.deposit;

import ca.docgix.core.caller.CurrentCaller;
import ca.docgix.core.caller.Permission;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Suivre ses dossiers déposés dans d'autres organisations. Rien ne s'y modifie. */
@RestController
@RequestMapping("/api/v1/deposits")
public class DepositController {

    private final DepositService deposits;
    private final CurrentCaller current;

    public DepositController(DepositService deposits, CurrentCaller current) {
        this.deposits = deposits;
        this.current = current;
    }

    @GetMapping
    public List<Deposit> list(@AuthenticationPrincipal Jwt jwt) {
        return deposits.list(current.withAny(jwt, Permission.DEPOSITS_READ));
    }
}
