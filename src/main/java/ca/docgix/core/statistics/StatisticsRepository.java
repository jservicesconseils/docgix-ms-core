package ca.docgix.core.statistics;

import ca.docgix.core.mail.Mail;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Seulement les colonnes utiles, sans les doublons ni les documents finis avant {@code since}. */
public interface StatisticsRepository extends Repository<Mail, UUID> {

    record MailRow(UUID id, Instant registeredAt, Instant completedAt, LocalDate finalDueOn, UUID typeId, String type) {
    }

    record StayRow(UUID mailId, UUID departmentId, String department, UUID personId, String person, LocalDate dueOn,
                   Instant startedAt, Instant endedAt) {
    }

    @Query("""
            select new ca.docgix.core.statistics.StatisticsRepository$MailRow(
                m.id, m.registeredAt, m.completedAt, m.finalDueOn, t.id, t.name)
            from Mail m left join m.requestType t
            where m.organizationId = :organizationId and m.duplicateOf is null
              and (m.completedAt is null or m.completedAt >= :since)""")
    List<MailRow> mails(UUID organizationId, Instant since);

    /** Dans l'ordre du parcours de chaque document. */
    @Query("""
            select new ca.docgix.core.statistics.StatisticsRepository$StayRow(
                s.mailId, s.departmentId, coalesce(d.name, s.department), s.assigneeId, s.assignee, s.dueOn,
                s.startedAt, s.endedAt)
            from Stay s join Mail m on m.id = s.mailId left join Department d on d.id = s.departmentId
            where m.organizationId = :organizationId and m.duplicateOf is null
              and (m.completedAt is null or m.completedAt >= :since)
            order by s.mailId, s.position""")
    List<StayRow> stays(UUID organizationId, Instant since);
}
