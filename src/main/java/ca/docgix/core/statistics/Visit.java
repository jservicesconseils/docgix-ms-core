package ca.docgix.core.statistics;

import ca.docgix.core.common.WorkDays;
import ca.docgix.core.statistics.StatisticsRepository.StayRow;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;

/**
 * Le passage d'un document chez quelqu'un, du jour où il arrive au jour où il en
 * part. Pour un service, confier le document à un collègue ou enchaîner deux
 * étapes sur place reste un seul passage.
 *
 * @param holder nul : au guichet
 * @param left   nul : le document y est encore
 */
record Visit(UUID mailId, Holder holder, LocalDate arrived, LocalDate left, List<Deadline> deadlines) {

    /** {@code id} est nul si le service a été supprimé depuis : le nom le remplace. */
    record Holder(UUID id, String name) {

        Object key() {
            return id == null ? name : id;
        }
    }

    /** Une échéance, à compter du jour où elle a été donnée. {@code until} est nul si elle court encore. */
    record Deadline(LocalDate from, LocalDate dueOn, LocalDate until) {
    }

    boolean isOpenOn(LocalDate day) {
        return !arrived.isAfter(day) && (left == null || left.isAfter(day));
    }

    boolean isLateOn(LocalDate day) {
        return isOpenOn(day) && deadlines.stream()
                .filter(deadline -> !deadline.from().isAfter(day)
                        && (deadline.until() == null || deadline.until().isAfter(day)))
                .anyMatch(deadline -> WorkDays.between(deadline.dueOn(), day) > 0);
    }

    /** Jours ouvrables passés, jusqu'au départ ou jusqu'à {@code day}. */
    int days(LocalDate day) {
        return WorkDays.between(arrived, end(left, day));
    }

    /** Jours ouvrables accordés. */
    int allowedDays() {
        return deadlines.stream().mapToInt(deadline -> WorkDays.between(deadline.from(), deadline.dueOn())).sum();
    }

    int lateDays(LocalDate day) {
        return deadlines.stream().filter(deadline -> !deadline.from().isAfter(day))
                .mapToInt(deadline -> WorkDays.between(deadline.dueOn(), end(deadline.until(), day))).sum();
    }

    private static LocalDate end(LocalDate left, LocalDate day) {
        return left == null || left.isAfter(day) ? day : left;
    }

    static List<Visit> byDepartment(List<StayRow> stays, ZoneId zone) {
        return visits(stays, stay -> stay.department() == null ? null
                : new Holder(stay.departmentId(), stay.department()), zone);
    }

    /** Un document encore confié à personne n'est compté qu'au service. */
    static List<Visit> byPerson(List<StayRow> stays, ZoneId zone) {
        return visits(stays, stay -> stay.personId() == null ? null
                : new Holder(stay.personId(), stay.person()), zone).stream()
                .filter(visit -> visit.holder() != null).toList();
    }

    /** {@code stays} : rangés par document, puis dans l'ordre du parcours. */
    private static List<Visit> visits(List<StayRow> stays, Function<StayRow, Holder> holderOf, ZoneId zone) {
        List<Visit> visits = new ArrayList<>();
        for (StayRow stay : stays) {
            Holder holder = holderOf.apply(stay);
            LocalDate from = day(stay.startedAt(), zone);
            LocalDate until = day(stay.endedAt(), zone);
            Visit last = visits.isEmpty() ? null : visits.getLast();
            if (last == null || !last.mailId().equals(stay.mailId()) || !Objects.equals(key(last.holder()), key(holder))) {
                visits.add(new Visit(stay.mailId(), holder, from, until,
                        List.of(new Deadline(from, stay.dueOn(), until))));
                continue;
            }
            List<Deadline> deadlines = new ArrayList<>(last.deadlines());
            if (deadlines.getLast().dueOn().equals(stay.dueOn())) {
                // Passé à un collègue : la même échéance continue.
                from = deadlines.removeLast().from();
            }
            deadlines.add(new Deadline(from, stay.dueOn(), until));
            visits.set(visits.size() - 1, new Visit(stay.mailId(), holder, last.arrived(), until, deadlines));
        }
        return visits;
    }

    private static Object key(Holder holder) {
        return holder == null ? null : holder.key();
    }

    static LocalDate day(Instant at, ZoneId zone) {
        return at == null ? null : at.atZone(zone).toLocalDate();
    }
}
