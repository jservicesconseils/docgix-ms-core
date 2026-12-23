package ca.docgix.core.mail;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.UUID;

/** Corps des demandes sur un courrier. */
public final class MailRequest {

    private MailRequest() {
    }

    /**
     * {@code id} est tiré au hasard par l'interface. {@code requestTypeId} et
     * {@code departmentId} peuvent manquer : le courrier est alors à classer.
     */
    public record Registration(
            @NotNull UUID id,
            @NotNull MailChannel channel,
            UUID requestTypeId,
            UUID departmentId,
            @NotBlank @Size(max = 200) String subject,
            @NotNull LocalDate receivedOn,
            @NotBlank @Size(max = 200) String depositorName,
            @Pattern(regexp = "\\+[1-9][0-9]{6,14}") String depositorPhone,
            @Email @Size(min = 1, max = 320) String depositorEmail,
            // La personne n'a ni courriel ni téléphone : dit exprès, pour ne pas confondre avec un oubli.
            boolean noContact,
            @NotNull @Min(1) @Max(999) Integer itemCount,
            @NotNull Originals originals,
            @Size(max = 200) String storagePlace
    ) {
        @AssertTrue(message = "contact manquant")
        public boolean isContactGiven() {
            return noContact == (depositorPhone == null && depositorEmail == null);
        }
    }

    /** {@code reason} est exigé pour corriger un classement déjà fait. */
    public record Classification(@NotNull UUID requestTypeId, @NotNull UUID departmentId,
                                 @Size(max = 500) String reason) {
    }

    public record Forwarding(@NotNull UUID departmentId, @NotNull LocalDate dueOn, @Size(max = 500) String instruction) {
    }

    public record Duplicate(@NotBlank @Size(max = 20) String originalReference, @NotBlank @Size(max = 400) String reason) {
    }

    public record ScanRequirement(@NotNull Boolean required) {
    }

    public record Move(@NotNull MovementKind kind, @NotBlank @Size(max = 200) String place) {

        @AssertTrue(message = "la réception est notée à l'enregistrement")
        public boolean isKindAllowed() {
            return kind != MovementKind.RECEIVED;
        }
    }
}
