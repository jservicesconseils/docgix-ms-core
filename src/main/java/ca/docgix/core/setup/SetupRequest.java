package ca.docgix.core.setup;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.UUID;

/** Corps des demandes sur les services et les autres listes. {@code active} est ignoré à la création. */
public final class SetupRequest {

    private SetupRequest() {
    }

    public record DepartmentDetails(@NotBlank @Size(max = 100) String name, @NotNull Boolean active) {
    }

    /** {@code steps} : le circuit à suivre, facultatif. Le délai du type est alors la somme de ses étapes. */
    public record RequestTypeDetails(@NotBlank @Size(max = 100) String name,
                                     @NotNull @Min(1) @Max(365) Integer processingDays, @NotNull Boolean active,
                                     @Size(max = 20) List<@Valid @NotNull RouteStepDetails> steps) {
    }

    /** Une étape du circuit. Sans {@code assigneeId}, tout le service est averti. {@code signature} : elle ne se termine qu'en signant. {@code visibleToDepositor} : le demandeur la voit. Nul : non. */
    public record RouteStepDetails(@NotBlank @Size(max = 100) String action, @NotNull UUID departmentId,
                                   UUID assigneeId, @NotNull @Min(1) @Max(365) Integer days,
                                   Boolean signature, Boolean visibleToDepositor) {

        boolean asksForSignature() {
            return Boolean.TRUE.equals(signature);
        }

        boolean isShown() {
            return Boolean.TRUE.equals(visibleToDepositor);
        }
    }

    /** {@code kind} : l'effet du choix, voir {@link MailroomList}. */
    public record ListItemDetails(@NotBlank @Size(max = 100) String name, String kind, @NotNull Boolean active) {
    }
}
