package ca.docgix.core.notification;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface NotificationRepository extends JpaRepository<Notification, UUID> {

    @EntityGraph(attributePaths = {"mail", "mail.department"})
    List<Notification> findByAccountIdOrderByCreatedAtDesc(UUID accountId, Limit limit);

    long countByAccountIdAndReadAtIsNull(UUID accountId);

    @Modifying
    @Query("update Notification n set n.readAt = :now where n.accountId = :accountId and n.readAt is null")
    void readAll(UUID accountId, Instant now);

    @Modifying
    @Query("""
            update Notification n set n.readAt = :now
            where n.accountId = :accountId and n.mail.id = :mailId and n.readAt is null""")
    void readFor(UUID accountId, UUID mailId, Instant now);

    @Modifying
    @Query("delete from Notification n where n.mail.id = :mailId")
    void deleteFor(UUID mailId);
}
