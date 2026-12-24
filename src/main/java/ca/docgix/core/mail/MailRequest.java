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
import java.util.stream.Stream;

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
            @NotNull UUID channelId,
            UUID requestTypeId,
            UUID departmentId,
            // La personne du service qui traitera le courrier, si on la connaît.
            UUID assigneeId,
            // Transmettre tout de suite : le service est averti dès l'enregistrement.
            boolean forward,
            @NotBlank @Size(max = 200) String subject,
            @NotNull LocalDate receivedOn,
            @NotBlank @Size(max = 200) String depositorName,
            // L'organisation pour laquelle la personne dépose. Inscrite : son identifiant ; sinon : son nom.
            UUID depositorOrganizationId,
            @Size(max = 200) String depositorOrganization,
            // Le compte de la personne dans cette organisation, si on l'a trouvé.
            UUID depositorAccountId,
            @Pattern(regexp = "\\+[1-9][0-9]{6,14}") String depositorPhone,
            @Email @Size(min = 1, max = 320) String depositorEmail,
            // La personne n'a ni courriel ni téléphone : dit exprès, pour ne pas confondre avec un oubli.
            boolean noContact,
            @NotNull @Min(1) @Max(999) Integer itemCount,
            @NotNull UUID originalsId,
            @Size(max = 200) String storagePlace,
            // Le document numérisé juste avant, s'il y en a un (MailController.addDraft).
            UUID draftId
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

    public record Forwarding(@NotNull UUID departmentId, UUID assigneeId, @NotNull LocalDate dueOn,
                             @Size(max = 500) String instruction,
                             // La personne devra signer le document. Nul : non.
                             Boolean signature) {

        boolean asksForSignature() {
            return Boolean.TRUE.equals(signature);
        }
    }

    /** {@code version} : celle que la personne a sous les yeux, ici et dans {@link Signing}. */
    public record SignatureCodeRequest(@NotNull Integer version) {
    }

    /**
     * Une image ({@code image}, PNG en « data: »), un nom écrit, ou la signature enregistrée
     * ({@code saved}) : un seul des trois.
     *
     * @param imported l'image vient d'un fichier, pas d'un tracé
     */
    public record Signing(@NotNull Integer version, @NotNull @Pattern(regexp = "[0-9]{6}") String code,
                          String image, Boolean imported, @Size(max = 120) String typedName, Boolean saved,
                          @AssertTrue boolean consent) {

        @AssertTrue(message = "signature manquante")
        public boolean isSignatureGiven() {
            boolean typed = typedName != null && typedName.trim().length() >= 2;
            return Stream.of(image != null, typed, usesSaved()).filter(given -> given).count() == 1;
        }

        boolean usesSaved() {
            return Boolean.TRUE.equals(saved);
        }

        boolean isImported() {
            return Boolean.TRUE.equals(imported);
        }
    }

    public record Refusal(@NotBlank @Size(max = 500) String reason) {
    }

    /** {@code note} : ce qui a été fait. */
    public record Completion(@Size(max = 500) String note) {
    }

    /** Sans {@code stepId}, le document sort de son étape de travail. */
    public record Placement(UUID stepId) {
    }

    public record Assignment(@NotNull UUID accountId) {
    }

    public record Duplicate(@NotBlank @Size(max = 20) String originalReference, @NotBlank @Size(max = 400) String reason) {
    }

    /** Le courriel de l'organisation du déposant, à inviter. */
    public record Invitation(@NotBlank @Email @Size(max = 320) String email) {
    }

    public record ScanRequirement(@NotNull Boolean required) {
    }

    public record Move(@NotNull UUID movementId, @NotBlank @Size(max = 200) String place) {
    }
}
