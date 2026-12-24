package ca.docgix.core.statistics;

import ca.docgix.core.common.WorkDays;
import ca.docgix.core.statistics.StatisticsRepository.MailRow;
import ca.docgix.core.statistics.StatisticsRepository.StayRow;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * Le tableau de bord d'une organisation sur une période. Les durées sont des
 * jours ouvrables ; ce qui est « en cours » l'est à la fin de la période.
 *
 * @param best       le service le plus ponctuel ; nul si aucun ne ressort
 * @param bottleneck le service où s'accumulent le plus de jours de retard ; nul sans retard
 * @param people     nul si l'appelant n'a pas le droit de voir le temps des employés
 */
public record Statistics(LocalDate from, LocalDate to, Period.Granularity granularity, Totals totals, Totals previous,
                         Outcome outcome, List<Slice> evolution, List<TypeLine> types, List<Line> departments,
                         Line best, Line bottleneck, List<Line> people) {

    /** En dessous, un bon résultat peut n'être que de la chance. */
    static final int ENOUGH_VISITS = 3;
    static final double PUNCTUAL = 0.8;

    /** @param onTimeRate part des documents traités qui l'ont été à temps ; nulle si aucun ne l'a été */
    public record Totals(int received, int completed, int open, int late, Double averageDays, Double onTimeRate) {
    }

    /** Ce que sont devenus les documents reçus pendant la période. */
    public record Outcome(int completedOnTime, int completedLate, int openOnTime, int openLate) {
    }

    /** Un point des courbes. {@code open} compte les documents en cours à la fin de cette tranche. */
    public record Slice(LocalDate from, LocalDate to, int received, int completed, int open, Double averageDays) {
    }

    /** {@code name} est nul pour les documents pas encore classés. */
    public record TypeLine(UUID id, String name, int received, int completed, Double averageDays, Double onTimeRate) {
    }

    /**
     * Un service ou une personne.
     *
     * @param name            nul : le guichet, avant la transmission
     * @param department      le dernier service où cette personne a eu un document ; nul pour un service
     * @param completed       passages terminés pendant la période
     * @param averageDays     durée moyenne de ces passages
     * @param allowedDays     délai moyen qui leur était accordé
     * @param longestDays     le plus long passage, terminé ou en cours
     * @param onTimeRate      part des passages à temps ; ceux qui sont en cours et déjà en retard comptent contre
     * @param lateDays        jours de retard, passages terminés et en cours réunis
     * @param averageDaysOver un point par tranche de {@code evolution} ; nul si rien ne s'y est terminé
     */
    public record Line(UUID id, String name, String department, int completed, Double averageDays, Double allowedDays,
                       int longestDays, Double onTimeRate, int open, int late, int lateDays,
                       List<Double> averageDaysOver) {
    }

    private record Document(MailRow row, LocalDate receivedOn, LocalDate completedOn) {

        boolean isOnTime() {
            return row.finalDueOn() == null || WorkDays.between(row.finalDueOn(), completedOn) == 0;
        }

        int days() {
            return WorkDays.between(receivedOn, completedOn);
        }

        boolean isOpenOn(LocalDate day) {
            return !receivedOn.isAfter(day) && (completedOn == null || completedOn.isAfter(day));
        }
    }

    static Statistics of(Period period, List<MailRow> mails, List<StayRow> stays, ZoneId zone, boolean withPeople) {
        List<Document> documents = mails.stream().map(row -> new Document(row, Visit.day(row.registeredAt(), zone),
                Visit.day(row.completedAt(), zone))).toList();
        List<Visit> visits = Visit.byDepartment(stays, zone);
        List<Period> slices = period.slices();

        List<Line> departments = lines(visits, period, slices, holder -> null);
        Line bottleneck = departments.stream().filter(line -> line.lateDays() > 0)
                .max(Comparator.comparingInt(Line::lateDays).thenComparingInt(Line::late)).orElse(null);
        Line best = departments.stream()
                .filter(line -> line != bottleneck && line.name() != null && line.completed() >= ENOUGH_VISITS
                        && line.onTimeRate() >= PUNCTUAL)
                .max(Comparator.comparingDouble(Line::onTimeRate)
                        .thenComparing(Statistics::shareOfAllowedDays, Comparator.reverseOrder())
                        .thenComparingInt(Line::completed))
                .orElse(null);

        return new Statistics(period.from(), period.to(), period.granularity(), totals(documents, visits, period),
                totals(documents, visits, period.previous()), outcome(documents, visits, period),
                slices.stream().map(slice -> slice(documents, slice)).toList(), types(documents, period), departments,
                best, bottleneck, withPeople ? people(stays, visits, period, slices, zone) : null);
    }

    private static Totals totals(List<Document> documents, List<Visit> visits, Period period) {
        List<Document> completed = completed(documents, period);
        return new Totals(count(documents, document -> period.contains(document.receivedOn())), completed.size(),
                count(documents, document -> document.isOpenOn(period.to())),
                count(visits, visit -> visit.isLateOn(period.to())), averageDays(completed), onTimeRate(completed));
    }

    private static Outcome outcome(List<Document> documents, List<Visit> visits, Period period) {
        Set<UUID> late = visits.stream().filter(visit -> visit.isLateOn(period.to())).map(Visit::mailId)
                .collect(Collectors.toSet());
        List<Document> received = documents.stream().filter(document -> period.contains(document.receivedOn())).toList();
        int open = count(received, document -> document.isOpenOn(period.to()));
        int openLate = count(received, document -> document.isOpenOn(period.to()) && late.contains(document.row().id()));
        int onTime = count(received, document -> !document.isOpenOn(period.to()) && document.isOnTime());
        return new Outcome(onTime, received.size() - open - onTime, open - openLate, openLate);
    }

    private static Slice slice(List<Document> documents, Period slice) {
        List<Document> completed = completed(documents, slice);
        return new Slice(slice.from(), slice.to(),
                count(documents, document -> slice.contains(document.receivedOn())), completed.size(),
                count(documents, document -> document.isOpenOn(slice.to())), averageDays(completed));
    }

    private static List<TypeLine> types(List<Document> documents, Period period) {
        Map<UUID, List<Document>> byType = new LinkedHashMap<>();
        documents.stream()
                .filter(document -> period.contains(document.receivedOn()) || period.contains(document.completedOn()))
                .forEach(document -> byType.computeIfAbsent(document.row().typeId(), id -> new ArrayList<>())
                        .add(document));
        return byType.values().stream().map(group -> {
            List<Document> completed = completed(group, period);
            return new TypeLine(group.getFirst().row().typeId(), group.getFirst().row().type(),
                    count(group, document -> period.contains(document.receivedOn())), completed.size(),
                    averageDays(completed), onTimeRate(completed));
        }).sorted(Comparator.comparingInt(TypeLine::received).reversed()).toList();
    }

    private static List<Line> people(List<StayRow> stays, List<Visit> visits, Period period, List<Period> slices,
                                     ZoneId zone) {
        // Rangés par document et non par date : le dernier service est celui du passage le plus récent.
        Map<UUID, StayRow> latest = stays.stream().filter(stay -> stay.personId() != null)
                .collect(Collectors.toMap(StayRow::personId, Function.identity(),
                        (one, other) -> one.startedAt().isAfter(other.startedAt()) ? one : other));
        return lines(Visit.byPerson(stays, zone), period, slices, holder -> latest.get(holder.id()).department());
    }

    /** Le plus de jours de retard d'abord : ce qui demande une décision est en haut. */
    private static List<Line> lines(List<Visit> visits, Period period, List<Period> slices,
                                    Function<Visit.Holder, String> departmentOf) {
        Map<Object, List<Visit>> byHolder = new LinkedHashMap<>();
        visits.stream().filter(visit -> period.contains(visit.left()) || visit.isOpenOn(period.to()))
                .forEach(visit -> byHolder.computeIfAbsent(visit.holder() == null ? "" : visit.holder().key(),
                        key -> new ArrayList<>()).add(visit));
        return byHolder.values().stream()
                .map(group -> line(group, period, slices, departmentOf))
                .sorted(Comparator.comparingInt(Line::lateDays).thenComparingInt(Line::completed).reversed())
                .toList();
    }

    private static Line line(List<Visit> visits, Period period, List<Period> slices,
                             Function<Visit.Holder, String> departmentOf) {
        LocalDate end = period.to();
        Visit.Holder holder = visits.getLast().holder();
        List<Visit> finished = visits.stream().filter(visit -> !visit.isOpenOn(end)).toList();
        int late = count(visits, visit -> visit.isLateOn(end));
        int judged = finished.size() + late;
        return new Line(holder == null ? null : holder.id(), holder == null ? null : holder.name(),
                holder == null ? null : departmentOf.apply(holder), finished.size(),
                average(finished, visit -> visit.days(end)), average(finished, Visit::allowedDays),
                visits.stream().mapToInt(visit -> visit.days(end)).max().orElse(0),
                judged == 0 ? null : (double) count(finished, visit -> visit.lateDays(end) == 0) / judged,
                visits.size() - finished.size(), late, visits.stream().mapToInt(visit -> visit.lateDays(end)).sum(),
                slices.stream().map(slice -> average(finished.stream()
                        .filter(visit -> slice.contains(visit.left())).toList(), visit -> visit.days(end))).toList());
    }

    private static double shareOfAllowedDays(Line line) {
        return line.averageDays() / Math.max(line.allowedDays(), 1);
    }

    private static List<Document> completed(List<Document> documents, Period period) {
        return documents.stream().filter(document -> period.contains(document.completedOn())).toList();
    }

    private static Double averageDays(List<Document> completed) {
        return average(completed, Document::days);
    }

    private static Double onTimeRate(List<Document> completed) {
        return completed.isEmpty() ? null : (double) count(completed, Document::isOnTime) / completed.size();
    }

    private static <T> Double average(Collection<T> items, Function<T, Integer> days) {
        OptionalDouble average = items.stream().mapToInt(days::apply).average();
        return average.isPresent() ? average.getAsDouble() : null;
    }

    private static <T> int count(Collection<T> items, Predicate<T> test) {
        return (int) items.stream().filter(test).count();
    }
}
