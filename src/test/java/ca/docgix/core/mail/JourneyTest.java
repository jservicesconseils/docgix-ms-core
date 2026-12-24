package ca.docgix.core.mail;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class JourneyTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 3, 20);

    @Test
    void daysAreCountedOnTheCalendarOfTheOrganization_andLateDaysAfterTheDueDate() {
        // 23 h 30 à Montréal le 2, déjà le 3 en temps universel.
        Stay done = stay("2026-03-03T04:30:00Z", LocalDate.of(2026, 3, 5), "2026-03-09T15:00:00Z");
        Stay inTime = stay("2026-03-09T15:00:00Z", LocalDate.of(2026, 3, 12), "2026-03-09T18:00:00Z");
        Stay current = stay("2026-03-09T18:00:00Z", LocalDate.of(2026, 3, 18), null);
        Mail mail = mock(Mail.class);
        when(mail.getDueOn()).thenReturn(LocalDate.of(2026, 3, 18));
        when(mail.getRegisteredAt()).thenReturn(Instant.parse("2026-03-03T04:30:00Z"));
        when(mail.getFinalDueOn()).thenReturn(LocalDate.of(2026, 3, 22));
        when(mail.getStatus()).thenReturn(MailStatus.FORWARDED);

        Journey journey = Journey.of(mail, List.of(done, inTime, current), List.of(), ZoneId.of("America/Toronto"),
                TODAY);

        assertThat(journey.steps()).extracting(Journey.Step::days).containsExactly(7, 0, 11);
        assertThat(journey.steps()).extracting(Journey.Step::lateDays).containsExactly(4, 0, 2);
        assertThat(journey.days()).isEqualTo(18);
        assertThat(journey.lateDays()).isZero();
    }

    private static Stay stay(String from, LocalDate dueOn, String to) {
        Stay stay = mock(Stay.class);
        when(stay.getStartedAt()).thenReturn(Instant.parse(from));
        when(stay.getDueOn()).thenReturn(dueOn);
        when(stay.getEndedAt()).thenReturn(to == null ? null : Instant.parse(to));
        return stay;
    }
}
