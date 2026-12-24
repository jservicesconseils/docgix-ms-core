package ca.docgix.core.statistics;

import ca.docgix.core.common.ApiException;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;

/** Du premier au dernier jour, compris. */
record Period(LocalDate from, LocalDate to) {

    enum Granularity { DAY, WEEK, MONTH }

    Period {
        if (to.isBefore(from) || from.plusYears(3).isBefore(to)) {
            throw ApiException.invalidPeriod();
        }
    }

    boolean contains(LocalDate day) {
        return day != null && !day.isBefore(from) && !day.isAfter(to);
    }

    /** La période de même durée juste avant, pour comparer. */
    Period previous() {
        long days = ChronoUnit.DAYS.between(from, to) + 1;
        return new Period(from.minusDays(days), from.minusDays(1));
    }

    /** Assez de points pour une courbe, pas trop pour la lire. */
    Granularity granularity() {
        long days = ChronoUnit.DAYS.between(from, to) + 1;
        return days <= 31 ? Granularity.DAY : days <= 100 ? Granularity.WEEK : Granularity.MONTH;
    }

    /** Les jours, les semaines (du lundi) ou les mois de la période ; le premier et le dernier peuvent être incomplets. */
    List<Period> slices() {
        List<Period> slices = new ArrayList<>();
        for (LocalDate start = from; !start.isAfter(to); start = slices.getLast().to().plusDays(1)) {
            LocalDate end = switch (granularity()) {
                case DAY -> start;
                case WEEK -> start.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY));
                case MONTH -> start.with(TemporalAdjusters.lastDayOfMonth());
            };
            slices.add(new Period(start, end.isAfter(to) ? to : end));
        }
        return slices;
    }
}
