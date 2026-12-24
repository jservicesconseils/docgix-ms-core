package ca.docgix.core.mail;

import ca.docgix.core.common.WorkDays;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Le parcours d'un document : chez qui il a été, combien de jours, et ce qui
 * l'attend. Les jours sont des jours ouvrables, dans le fuseau de l'organisation.
 *
 * @param route       vrai si le document suit un circuit défini pour son type
 * @param days        jours depuis la réception, ou jusqu'à la fin
 * @param finalDueOn  le jour où tout devrait être fini ; nul avant la transmission
 * @param expectedEnd le jour où tout sera fini si chaque étape à venir prend tout son temps ; nul sans circuit
 */
public record Journey(boolean route, int days, LocalDate finalDueOn, int lateDays, LocalDate expectedEnd,
                      Instant completedAt, List<Step> steps, List<Next> upcoming) {

    /**
     * @param department nul : au guichet
     * @param visible    le demandeur voit cette étape
     * @param to         nul : c'est là que se trouve le document
     */
    public record Step(String department, String assignee, String action, boolean planned, boolean signature,
                       boolean visible,
                       String instruction, Instant from, String sentBy, LocalDate dueOn, Instant to, String doneBy, String note,
                       int days, int lateDays) {
    }

    public record Next(UUID departmentId, String department, UUID assigneeId, String assignee, String action,
                       boolean signature, boolean visible, int days, LocalDate expectedOn) {
    }

    static Journey of(Mail mail, List<Stay> stays, List<PlannedStep> plan, ZoneId zone, LocalDate today) {
        List<Step> steps = new ArrayList<>();
        for (Stay stay : stays) {
            LocalDate end = stay.getEndedAt() == null ? today : day(stay.getEndedAt(), zone);
            steps.add(new Step(stay.getDepartment(), stay.getAssignee(), stay.getAction(), stay.isPlanned(),
                    stay.isSignature(), isVisible(stay, plan),
                    stay.getInstruction(), stay.getStartedAt(), stay.getStartedByName(), stay.getDueOn(),
                    stay.getEndedAt(), stay.getEndedByName(), stay.getNote(),
                    WorkDays.between(day(stay.getStartedAt(), zone), end), WorkDays.between(stay.getDueOn(), end)));
        }

        List<Next> upcoming = new ArrayList<>();
        // En retard, la suite ne peut pas commencer avant aujourd'hui.
        LocalDate expected = mail.getDueOn().isBefore(today) ? today : mail.getDueOn();
        if (mail.getStatus() == MailStatus.FORWARDED || mail.getStatus() == MailStatus.TO_FORWARD) {
            for (PlannedStep step : plan) {
                if (step.getPosition() > mail.getRoutePosition()) {
                    expected = WorkDays.after(expected, step.getDays());
                    upcoming.add(new Next(step.getDepartment().getId(), step.getDepartment().getName(),
                            step.getAssigneeId(), step.getAssigneeName(), step.getAction(), step.isSignature(),
                            step.isVisibleToDepositor(), step.getDays(), expected));
                }
            }
        }

        Instant completedAt = mail.getCompletedAt();
        LocalDate end = completedAt == null ? today : day(completedAt, zone);
        return new Journey(!plan.isEmpty(), WorkDays.between(day(mail.getRegisteredAt(), zone), end), mail.getFinalDueOn(),
                mail.getFinalDueOn() == null ? 0 : WorkDays.between(mail.getFinalDueOn(), end),
                plan.isEmpty() || completedAt != null ? null : expected, completedAt, steps, upcoming);
    }

    private static boolean isVisible(Stay stay, List<PlannedStep> plan) {
        return stay.getRoutePosition() != null && plan.stream()
                .anyMatch(step -> step.getPosition() == stay.getRoutePosition() && step.isVisibleToDepositor());
    }

    private static LocalDate day(Instant at, ZoneId zone) {
        return at.atZone(zone).toLocalDate();
    }
}
