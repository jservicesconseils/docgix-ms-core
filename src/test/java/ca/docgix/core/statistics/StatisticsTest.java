package ca.docgix.core.statistics;

import ca.docgix.core.common.ApiException;
import ca.docgix.core.statistics.StatisticsRepository.MailRow;
import ca.docgix.core.statistics.StatisticsRepository.StayRow;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Mars 2026 commence un dimanche : du 2 au 6, du 9 au 13 et du 16 au 20 sont des semaines ouvrables. */
class StatisticsTest {

    private static final ZoneId LOME = ZoneId.of("Africa/Lome");
    private static final Period MARCH = new Period(LocalDate.of(2026, 3, 1), LocalDate.of(2026, 3, 20));
    private static final UUID PLANNING = UUID.randomUUID();
    private static final UUID FINANCE = UUID.randomUUID();
    private static final UUID YAO = UUID.randomUUID();
    private static final UUID EDO = UUID.randomUUID();

    private final List<MailRow> mails = new ArrayList<>();
    private final List<StayRow> stays = new ArrayList<>();

    @Test
    void totals_compareWithThePeriodJustBefore() {
        mail("2026-02-10", "2026-02-12", "2026-02-20");
        mail("2026-03-02", "2026-03-04", "2026-03-06");
        mail("2026-03-02", "2026-03-12", "2026-03-06");
        mail("2026-03-10", null, "2026-03-31");

        Statistics result = statistics(MARCH);

        assertThat(result.totals()).isEqualTo(new Statistics.Totals(3, 2, 1, 0, 5.0, 0.5));
        assertThat(result.previous()).isEqualTo(new Statistics.Totals(1, 1, 0, 0, 2.0, 1.0));
        assertThat(result.outcome()).isEqualTo(new Statistics.Outcome(1, 1, 1, 0));
        assertThat(result.evolution()).hasSize(20);
        assertThat(result.evolution().get(11).completed()).isEqualTo(1);
        assertThat(result.evolution().get(11).open()).isEqualTo(1);
    }

    @Test
    void handingOverToAColleague_isOneVisitForTheDepartment_andTwoForPeople() {
        UUID mail = mail("2026-03-02", null, null);
        // Trois jours en attente, puis deux chez Yao et cinq chez Edo, avec la même échéance.
        stay(mail, PLANNING, null, "2026-03-02", "2026-03-05", "2026-03-06");
        stay(mail, PLANNING, YAO, "2026-03-05", "2026-03-09", "2026-03-06");
        stay(mail, PLANNING, EDO, "2026-03-09", "2026-03-16", "2026-03-06");
        stay(mail, FINANCE, null, "2026-03-16", null, "2026-03-25");

        Statistics result = statistics(MARCH);

        Statistics.Line planning = line(result.departments(), PLANNING);
        assertThat(planning.completed()).isEqualTo(1);
        assertThat(planning.averageDays()).isEqualTo(10);
        assertThat(planning.allowedDays()).isEqualTo(4);
        assertThat(planning.lateDays()).isEqualTo(6);
        assertThat(planning.onTimeRate()).isZero();
        assertThat(line(result.departments(), FINANCE).open()).isEqualTo(1);
        assertThat(line(result.departments(), FINANCE).onTimeRate()).isNull();

        assertThat(line(result.people(), YAO).averageDays()).isEqualTo(2);
        assertThat(line(result.people(), YAO).department()).isEqualTo("Urbanisme");
        assertThat(line(result.people(), EDO).averageDays()).isEqualTo(5);
    }

    @Test
    void bottleneckIsWhereLateDaysPileUp_andTheBestIsPunctualOnEnoughDocuments() {
        for (int i = 0; i < 3; i++) {
            stay(mail("2026-03-02", null, null), FINANCE, null, "2026-03-02", "2026-03-03", "2026-03-06");
        }
        // Toujours là, sept jours après l'échéance.
        stay(mail("2026-03-02", null, null), PLANNING, YAO, "2026-03-02", null, "2026-03-11");

        Statistics result = statistics(MARCH);

        assertThat(result.bottleneck().id()).isEqualTo(PLANNING);
        assertThat(result.bottleneck().late()).isEqualTo(1);
        assertThat(result.bottleneck().lateDays()).isEqualTo(7);
        assertThat(result.best().id()).isEqualTo(FINANCE);
        assertThat(result.totals().late()).isEqualTo(1);
        assertThat(result.outcome().openLate()).isEqualTo(1);
    }

    @Test
    void nobodyStandsOut_withoutLateDaysNorEnoughDocuments() {
        stay(mail("2026-03-02", null, null), FINANCE, null, "2026-03-02", "2026-03-03", "2026-03-06");

        Statistics result = statistics(MARCH);

        assertThat(result.bottleneck()).isNull();
        assertThat(result.best()).isNull();
    }

    @Test
    void aPastPeriod_isSeenAsItWasOnItsLastDay() {
        UUID mail = mail("2026-02-02", "2026-03-10", "2026-02-10");
        stay(mail, FINANCE, YAO, "2026-02-02", "2026-03-10", "2026-02-10");

        Statistics result = statistics(new Period(LocalDate.of(2026, 2, 1), LocalDate.of(2026, 2, 20)));

        assertThat(result.totals()).isEqualTo(new Statistics.Totals(1, 0, 1, 1, null, null));
        assertThat(line(result.people(), YAO).lateDays()).isEqualTo(8);
    }

    @Test
    void slicesFollowTheLengthOfThePeriod() {
        LocalDate wednesday = LocalDate.of(2026, 1, 14);
        Period weeks = new Period(wednesday, wednesday.plusDays(60));
        assertThat(weeks.granularity()).isEqualTo(Period.Granularity.WEEK);
        assertThat(weeks.slices().get(1).from()).isEqualTo(LocalDate.of(2026, 1, 19));
        assertThat(weeks.slices().getLast().to()).isEqualTo(weeks.to());

        Period months = new Period(wednesday, wednesday.plusMonths(6));
        assertThat(months.slices()).hasSize(7);
        assertThat(months.slices().get(1).from()).isEqualTo(LocalDate.of(2026, 2, 1));

        assertThatThrownBy(() -> new Period(wednesday, wednesday.minusDays(1))).isInstanceOf(ApiException.class);
    }

    private Statistics statistics(Period period) {
        return Statistics.of(period, mails, stays, LOME, true);
    }

    private UUID mail(String registeredOn, String completedOn, String finalDueOn) {
        UUID id = UUID.randomUUID();
        mails.add(new MailRow(id, at(registeredOn), at(completedOn),
                finalDueOn == null ? null : LocalDate.parse(finalDueOn), null, null));
        return id;
    }

    private void stay(UUID mail, UUID department, UUID person, String from, String to, String dueOn) {
        stays.add(new StayRow(mail, department, department == PLANNING ? "Urbanisme" : "Finances", person,
                person == null ? null : "Yao Mensah", LocalDate.parse(dueOn), at(from), at(to)));
    }

    private static Instant at(String day) {
        return day == null ? null : Instant.parse(day + "T10:00:00Z");
    }

    private static Statistics.Line line(List<Statistics.Line> lines, UUID id) {
        return lines.stream().filter(line -> id.equals(line.id())).findFirst().orElseThrow();
    }
}
