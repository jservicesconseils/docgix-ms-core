package ca.docgix.core.deposit;

import ca.docgix.core.common.WorkDays;
import ca.docgix.core.mail.Mail;
import ca.docgix.core.mail.MailStatus;
import ca.docgix.core.mail.PlannedStep;
import ca.docgix.core.mail.Stay;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

/**
 * Un document vu par l'organisation qui l'a déposé ailleurs. Celle qui l'a reçu
 * choisit les étapes montrées : ni les autres, ni leur nombre, ni le nom des
 * agents, ni les notes ne doivent apparaître ici.
 *
 * @param holder     l'organisation qui a reçu le document
 * @param expectedOn la fin prévue, à titre indicatif ; nulle avant la transmission et une fois traité
 * @param days       jours ouvrables passés là-bas, jusqu'à la fin du traitement ou jusqu'à aujourd'hui
 */
public record Deposit(UUID id, String reference, Holder holder, String requestType, String subject,
                      String depositorName, LocalDate receivedOn, Instant registeredAt, Status status,
                      LocalDate expectedOn, Instant completedAt, int days, List<Step> steps) {

    public record Holder(UUID id, String name) {
    }

    public enum Status { RECEIVED, IN_PROGRESS, COMPLETED, DUPLICATE }

    public enum StepState { DONE, CURRENT, UPCOMING }

    /**
     * @param from nul si l'étape n'est pas atteinte
     * @param to   nul si elle n'est pas finie
     */
    public record Step(String action, String department, StepState state, Instant from, Instant to, int days) {
    }

    /** {@code visible} et {@code stays} : ceux de ce document, dans l'ordre. */
    static Deposit of(Mail mail, Holder holder, List<PlannedStep> visible, List<Stay> stays, ZoneId zone,
                      LocalDate today) {
        Status status = statusOf(mail);
        Instant completedAt = status == Status.COMPLETED ? mail.getCompletedAt() : null;
        LocalDate end = completedAt == null ? today : day(completedAt, zone);
        return new Deposit(mail.getId(), mail.getReference(), holder,
                mail.getRequestType() == null ? null : mail.getRequestType().getName(), mail.getSubject(),
                mail.getDepositorName(), mail.getReceivedOn(), mail.getRegisteredAt(), status,
                status == Status.IN_PROGRESS ? mail.getFinalDueOn() : null, completedAt,
                status == Status.DUPLICATE ? 0 : WorkDays.between(day(mail.getRegisteredAt(), zone), end),
                status == Status.DUPLICATE ? List.of()
                        : visible.stream().map(step -> step(mail, step, stays, zone, today)).toList());
    }

    private static Status statusOf(Mail mail) {
        if (mail.getStatus() == MailStatus.DUPLICATE) {
            return Status.DUPLICATE;
        }
        if (mail.getStatus() == MailStatus.COMPLETED) {
            return Status.COMPLETED;
        }
        // Un document revenu au guichet après une signature refusée reste en traitement.
        return mail.getFinalDueOn() == null ? Status.RECEIVED : Status.IN_PROGRESS;
    }

    private static Step step(Mail mail, PlannedStep step, List<Stay> stays, ZoneId zone, LocalDate today) {
        List<Stay> here = stays.stream()
                .filter(stay -> stay.getRoutePosition() != null && stay.getRoutePosition() == step.getPosition())
                .toList();
        String department = step.getDepartment().getName();
        // Un détour ou une signature à refaire ramène le document avant une étape déjà atteinte.
        if (step.getPosition() > mail.getRoutePosition()) {
            return new Step(step.getAction(), department, StepState.UPCOMING, null, null, 0);
        }
        // Un document transmis avant que ses étapes soient datées.
        if (here.isEmpty()) {
            return new Step(step.getAction(), department, StepState.DONE, null, null, 0);
        }
        Instant from = here.getFirst().getStartedAt();
        Instant to = here.getLast().getEndedAt();
        return new Step(step.getAction(), department, to == null ? StepState.CURRENT : StepState.DONE, from, to,
                WorkDays.between(day(from, zone), to == null ? today : day(to, zone)));
    }

    private static LocalDate day(Instant at, ZoneId zone) {
        return at.atZone(zone).toLocalDate();
    }
}
