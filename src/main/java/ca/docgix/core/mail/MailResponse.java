package ca.docgix.core.mail;

import ca.docgix.core.depositor.OrganizationInvitation;
import ca.docgix.core.people.Person;
import ca.docgix.core.reading.Suggestion;
import ca.docgix.core.setup.Department;
import ca.docgix.core.setup.InboxCard;
import ca.docgix.core.setup.InboxCards;
import ca.docgix.core.setup.RequestType;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Une ligne du registre. */
public record MailResponse(
        UUID id,
        String reference,
        MailChannel channel,
        Choice requestType,
        Choice department,
        // Nul : tout le service le voit.
        Choice assignee,
        String subject,
        LocalDate receivedOn,
        Instant registeredAt,
        String depositorName,
        // L'organisation pour laquelle il dépose ; sans id, elle n'est pas inscrite sur DocGix.
        Choice depositorOrganization,
        MailStatus status,
        LocalDate dueOn,
        boolean late,
        boolean scanRequired,
        int scanVersion,
        // La personne qui l'a doit le signer.
        boolean toSign,
        // L'étape de travail ; nulle quand le document n'est dans aucune.
        Choice step
) {

    public record Choice(UUID id, String name) {

        static Choice from(RequestType type) {
            return type == null ? null : new Choice(type.getId(), type.getName());
        }

        static Choice from(Department department) {
            return department == null ? null : new Choice(department.getId(), department.getName());
        }

        static Choice from(InboxCard step) {
            return step == null ? null : new Choice(step.getId(), step.getName());
        }
    }

    static MailResponse from(Mail mail, LocalDate today) {
        return new MailResponse(mail.getId(), mail.getReference(), mail.getChannel(),
                Choice.from(mail.getRequestType()), Choice.from(mail.getDepartment()),
                mail.getAssigneeId() == null ? null : new Choice(mail.getAssigneeId(), mail.getAssigneeName()),
                mail.getSubject(),
                mail.getReceivedOn(), mail.getRegisteredAt(), mail.getDepositorName(),
                mail.getDepositorOrganization() == null ? null
                        : new Choice(mail.getDepositorOrganizationId(), mail.getDepositorOrganization()),
                mail.getStatus(),
                mail.getDueOn(), mail.isLate(today), mail.isScanRequired(), mail.getScanVersion(),
                mail.isToSign(),
                Choice.from(mail.getStep()));
    }

    /** La fiche complète. Tout est interne : rien d'ici ne doit partir tel quel vers le portail public. */
    public record Details(
            MailResponse mail,
            String registeredBy,
            // Le mot de l'organisation ; nul sur un courrier d'avant les listes modifiables.
            String channelName,
            String depositorPhone,
            String depositorEmail,
            // La dernière envoyée à son organisation, si elle n'était pas inscrite.
            Invitation depositorInvitation,
            int itemCount,
            Originals originals,
            String originalsName,
            String duplicateOf,
            int receiptCount,
            List<Event> events,
            List<Move> movements,
            List<Copy> scans,
            List<Signed> signatures,
            Journey journey
    ) {
    }

    public record Invitation(String email, Instant sentAt) {

        static Invitation from(OrganizationInvitation invitation) {
            return new Invitation(invitation.getEmail(), invitation.getSentAt());
        }
    }

    public record Event(MailEventKind kind, Instant at, String by, String requestType, String department,
                        String assignee, String note) {

        static Event from(MailEvent event) {
            return new Event(event.getKind(), event.getAt(), event.getByName(), event.getRequestType(),
                    event.getDepartment(), event.getAssignee(), event.getNote());
        }
    }

    public record Move(MovementKind kind, String kindName, String place, Instant at, String by) {

        static Move from(Movement movement) {
            return new Move(movement.getKind(), movement.getKindName(), movement.getPlace(), movement.getAt(),
                    movement.getByName());
        }
    }

    public record Copy(int version, int pageCount, long sizeBytes, Instant at, String by) {

        static Copy from(Scan scan) {
            return new Copy(scan.getVersion(), scan.getPageCount(), scan.getSizeBytes(), scan.getAt(),
                    scan.getByName());
        }
    }

    /**
     * @param signedVersion la version lue et signée
     * @param version       celle qui porte la signature
     * @param voided        la copie a été remplacée ensuite
     */
    public record Signed(String by, String jobTitle, Instant at, int signedVersion, int version, boolean voided) {

        static Signed from(Signature signature) {
            return new Signed(signature.getSignerName(), signature.getJobTitle(), signature.getSignedAt(),
                    signature.getSignedVersion(), signature.getVersion(), signature.isVoided());
        }
    }

    public record CodeSent(String email, long resendInSeconds) {
    }

    /**
     * Ce qui attend l'appelant, et ce qu'il a déjà traité.
     *
     * @param departments  ses services
     * @param destinations tous les services à qui il peut transmettre, avec {@code people}
     * @param cards        les cartes à montrer, dans l'ordre
     */
    public record Inbox(List<Choice> departments, List<MailResponse> mails, List<MailResponse> handled,
                        List<Choice> destinations, List<Person> people, List<InboxCards.Card> cards) {
    }

    /** Un document numérisé avant l'enregistrement, avec ce qui y a été lu. */
    public record Draft(UUID id, int pageCount, Suggestion suggestion) {
    }
}
