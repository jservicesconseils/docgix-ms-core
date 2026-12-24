package ca.docgix.core.mail;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

/**
 * Le parcours d'un document : chez qui il a été, combien de jours, et ce qui
 * l'attend. Les jours sont ceux du calendrier de l'organisation, week-ends compris.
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
     * @param to         nul : c'est là que se trouve le document
     */
    public record Step(String department, String assignee, String action, boolean planned, String instruction,
                       Instant from, String sentBy, LocalDate dueOn, Instant to, String doneBy, String note,
                       int days, int lateDays) {
    }

    public record Next(String department, String assignee, String action, int days, LocalDate expectedOn) {
    }

    static Journey of(Mail mail, List<Stay> stays, List<PlannedStep> plan, ZoneId zone, LocalDate today) {
        List<Step> steps = new ArrayList<>();
        for (Stay stay : stays) {
            LocalDate end = stay.getEndedAt() == null ? today : day(stay.getEndedAt(), zone);
            steps.add(new Step(stay.getDepartment(), stay.getAssignee(), stay.getAction(), stay.isPlanned(),
                    stay.getInstruction(), stay.getStartedAt(), stay.getStartedByName(), stay.getDueOn(),
                    stay.getEndedAt(), stay.getEndedByName(), stay.getNote(),
                    between(day(stay.getStartedAt(), zone), end), between(stay.getDueOn(), end)));
        }

        List<Next> upcoming = new ArrayList<>();
        // En retard, la suite ne peut pas commencer avant aujourd'hui.
        LocalDate expected = mail.getDueOn().isBefore(today) ? today : mail.getDueOn();
        if (mail.getStatus() == MailStatus.FORWARDED) {
            for (PlannedStep step : plan) {
                if (step.getPosition() > mail.getRoutePosition()) {
                    expected = expected.plusDays(step.getDays());
                    upcoming.add(new Next(step.getDepartment().getName(), step.getAssigneeName(), step.getAction(),
                            step.getDays(), expected));
                }
            }
        }

        Instant completedAt = mail.getCompletedAt();
        LocalDate end = completedAt == null ? today : day(completedAt, zone);
        return new Journey(!plan.isEmpty(), between(day(mail.getRegisteredAt(), zone), end), mail.getFinalDueOn(),
                mail.getFinalDueOn() == null ? 0 : between(mail.getFinalDueOn(), end),
                plan.isEmpty() || completedAt != null ? null : expected, completedAt, steps, upcoming);
    }

    private static LocalDate day(Instant at, ZoneId zone) {
        return at.atZone(zone).toLocalDate();
    }

    /** Jamais négatif : finir avant l'échéance n'est pas un retard. */
    private static int between(LocalDate from, LocalDate to) {
        return (int) Math.max(0, ChronoUnit.DAYS.between(from, to));
    }
}
