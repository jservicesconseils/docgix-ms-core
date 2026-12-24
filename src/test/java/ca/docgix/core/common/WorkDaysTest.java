package ca.docgix.core.common;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class WorkDaysTest {

    private static final LocalDate FRIDAY = LocalDate.of(2026, 3, 6);
    private static final LocalDate MONDAY = FRIDAY.plusDays(3);

    @Test
    void weekendsDoNotCount() {
        assertThat(WorkDays.after(FRIDAY, 1)).isEqualTo(MONDAY);
        assertThat(WorkDays.after(FRIDAY.plusDays(1), 1)).isEqualTo(MONDAY);
        assertThat(WorkDays.after(FRIDAY, 5)).isEqualTo(FRIDAY.plusDays(7));
        assertThat(WorkDays.between(FRIDAY, FRIDAY.plusDays(2))).isZero();
        assertThat(WorkDays.between(FRIDAY, MONDAY)).isEqualTo(1);
        assertThat(WorkDays.between(MONDAY, FRIDAY)).isZero();
        assertThat(WorkDays.between(FRIDAY, FRIDAY)).isZero();
    }
}
