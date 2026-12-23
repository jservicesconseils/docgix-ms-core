package ca.docgix.core.setup;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Corps des demandes sur les services et les autres listes. {@code active} est ignoré à la création. */
public final class SetupRequest {

    private SetupRequest() {
    }

    public record DepartmentDetails(@NotBlank @Size(max = 100) String name, @NotNull Boolean active) {
    }

    public record RequestTypeDetails(@NotBlank @Size(max = 100) String name,
                                     @NotNull @Min(1) @Max(365) Integer processingDays, @NotNull Boolean active) {
    }

    /** {@code kind} : l'effet du choix, voir {@link MailroomList}. */
    public record ListItemDetails(@NotBlank @Size(max = 100) String name, String kind, @NotNull Boolean active) {
    }
}
