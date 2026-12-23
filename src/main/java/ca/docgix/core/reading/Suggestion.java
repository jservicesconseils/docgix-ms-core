package ca.docgix.core.reading;

import java.util.UUID;

/**
 * Ce qui a été lu sur un document. Un champ nul n'a pas été trouvé. Ce ne sont
 * que des propositions : rien n'est enregistré sans la validation d'un agent.
 *
 * @param readable faux si rien n'a été reconnu (photo floue, écriture à la main)
 */
public record Suggestion(boolean readable, String subject, String depositorName, String depositorPhone,
                         String depositorEmail, Integer itemCount, UUID requestTypeId, UUID departmentId) {

    public static final Suggestion NONE = new Suggestion(false, null, null, null, null, null, null, null);

    public Suggestion withDepartment(UUID department) {
        return new Suggestion(readable, subject, depositorName, depositorPhone, depositorEmail, itemCount,
                requestTypeId, department);
    }
}
