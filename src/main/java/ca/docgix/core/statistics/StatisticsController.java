package ca.docgix.core.statistics;

import ca.docgix.core.caller.Caller;
import ca.docgix.core.caller.CurrentCaller;
import ca.docgix.core.caller.Permission;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.time.LocalDate;

/** Le tableau de bord de l'organisation : délais, services, et employés pour qui a ce droit. */
@RestController
@RequestMapping("/api/v1/statistics")
public class StatisticsController {

    private final StatisticsRepository rows;
    private final CurrentCaller current;

    public StatisticsController(StatisticsRepository rows, CurrentCaller current) {
        this.rows = rows;
        this.current = current;
    }

    /** {@code to} est aujourd'hui par défaut, et ne va jamais au-delà. */
    @GetMapping
    public Statistics statistics(@AuthenticationPrincipal Jwt jwt, @RequestParam LocalDate from,
                                 @RequestParam(required = false) LocalDate to) {
        Caller caller = current.withAny(jwt, Permission.STATISTICS_READ);
        LocalDate today = caller.today();
        Period period = new Period(from, to == null || to.isAfter(today) ? today : to);
        Instant since = period.previous().from().atStartOfDay(caller.timeZone()).toInstant();
        return Statistics.of(period, rows.mails(caller.organizationId(), since),
                rows.stays(caller.organizationId(), since), caller.timeZone(),
                caller.has(Permission.STATISTICS_PEOPLE));
    }
}
