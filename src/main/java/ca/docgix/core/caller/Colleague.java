package ca.docgix.core.caller;

import java.util.UUID;

/** Une ligne de {@code GET /directory} de docgix-ms-identity (DirectoryController). */
public record Colleague(UUID id, String fullName, String jobTitle, String status) {

    public boolean isDisabled() {
        return "DISABLED".equals(status);
    }
}
