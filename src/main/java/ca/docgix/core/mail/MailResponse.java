package ca.docgix.core.mail;

import ca.docgix.core.setup.Department;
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
        String subject,
        LocalDate receivedOn,
        Instant registeredAt,
        String depositorName,
        MailStatus status,
        LocalDate dueOn,
        boolean late,
        boolean scanRequired,
        int scanVersion
) {

    public record Choice(UUID id, String name) {

        static Choice from(RequestType type) {
            return type == null ? null : new Choice(type.getId(), type.getName());
        }

        static Choice from(Department department) {
            return department == null ? null : new Choice(department.getId(), department.getName());
        }
    }

    static MailResponse from(Mail mail, LocalDate today) {
        return new MailResponse(mail.getId(), mail.getReference(), mail.getChannel(),
                Choice.from(mail.getRequestType()), Choice.from(mail.getDepartment()), mail.getSubject(),
                mail.getReceivedOn(), mail.getRegisteredAt(), mail.getDepositorName(), mail.getStatus(),
                mail.getDueOn(), mail.isLate(today), mail.isScanRequired(), mail.getScanVersion());
    }

    /** La fiche complète. Tout est interne : rien d'ici ne doit partir tel quel vers le portail public. */
    public record Details(
            MailResponse mail,
            String registeredBy,
            String depositorPhone,
            String depositorEmail,
            int itemCount,
            Originals originals,
            String duplicateOf,
            int receiptCount,
            List<Event> events,
            List<Move> movements,
            List<Copy> scans
    ) {
    }

    public record Event(MailEventKind kind, Instant at, String by, String requestType, String department, String note) {

        static Event from(MailEvent event) {
            return new Event(event.getKind(), event.getAt(), event.getByName(), event.getRequestType(),
                    event.getDepartment(), event.getNote());
        }
    }

    public record Move(MovementKind kind, String place, Instant at, String by) {

        static Move from(Movement movement) {
            return new Move(movement.getKind(), movement.getPlace(), movement.getAt(), movement.getByName());
        }
    }

    public record Copy(int version, int pageCount, long sizeBytes, Instant at, String by) {

        static Copy from(Scan scan) {
            return new Copy(scan.getVersion(), scan.getPageCount(), scan.getSizeBytes(), scan.getAt(),
                    scan.getByName());
        }
    }
}
