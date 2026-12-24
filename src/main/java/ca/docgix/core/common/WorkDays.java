package ca.docgix.core.common;

import java.time.DayOfWeek;
import java.time.LocalDate;

/** Les délais se comptent en jours ouvrables, du lundi au vendredi. Les jours fériés viendront avec DFD-23. */
public final class WorkDays {

    private WorkDays() {
    }

    public static LocalDate after(LocalDate day, int count) {
        LocalDate result = day;
        for (int left = count; left > 0; ) {
            result = result.plusDays(1);
            if (isWorked(result)) {
                left--;
            }
        }
        return result;
    }

    /** Jours ouvrables après {@code from}, jusqu'à {@code to} compris. Zéro si {@code to} est avant. */
    public static int between(LocalDate from, LocalDate to) {
        return (int) from.plusDays(1).datesUntil(to.isAfter(from) ? to.plusDays(1) : from.plusDays(1))
                .filter(WorkDays::isWorked).count();
    }

    private static boolean isWorked(LocalDate day) {
        return day.getDayOfWeek() != DayOfWeek.SATURDAY && day.getDayOfWeek() != DayOfWeek.SUNDAY;
    }
}
