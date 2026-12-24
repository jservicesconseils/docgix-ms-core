package ca.docgix.core.mail;

import ca.docgix.core.caller.CurrentCaller;
import ca.docgix.core.caller.Permission;
import ca.docgix.core.signature.SignatureInk;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.UUID;

/**
 * « Ma signature » : dessinée ou importée une fois, puis appliquée. Aucune adresse
 * ne donne celle d'un collègue, et l'appliquer demande toujours le code reçu par courriel.
 */
@RestController
@RequestMapping("/api/v1/my-signature")
public class SavedSignatureController {

    /** Tout est nul tant que rien n'est enregistré. {@code image} : PNG en « data: ». */
    public record Saved(String image, Instant savedAt) {

        static Saved from(SavedSignature signature) {
            return new Saved(SignatureInk.toDataUrl(signature.getImage()), signature.getSavedAt());
        }
    }

    public record Image(@NotNull String image) {
    }

    private final SavedSignatureRepository signatures;
    private final CurrentCaller current;

    public SavedSignatureController(SavedSignatureRepository signatures, CurrentCaller current) {
        this.signatures = signatures;
        this.current = current;
    }

    @GetMapping
    public Saved get(@AuthenticationPrincipal Jwt jwt) {
        return signatures.findById(signer(jwt)).map(Saved::from).orElse(new Saved(null, null));
    }

    @PutMapping
    public Saved save(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody Image request) {
        byte[] png = SignatureInk.drawn(request.image(), SignatureInk.Source.SAVED).drawing();
        return Saved.from(signatures.save(new SavedSignature(signer(jwt), png, Instant.now())));
    }

    /** Les documents déjà signés gardent leur signature. */
    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal Jwt jwt) {
        signatures.deleteById(signer(jwt));
    }

    private UUID signer(Jwt jwt) {
        return current.withAny(jwt, Permission.INBOX_SIGN).accountId();
    }
}
