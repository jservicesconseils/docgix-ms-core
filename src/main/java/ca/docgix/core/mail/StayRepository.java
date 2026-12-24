package ca.docgix.core.mail;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface StayRepository extends JpaRepository<Stay, UUID> {

    List<Stay> findByMailIdOrderByPosition(UUID mailId);

    List<Stay> findByMailIdInOrderByPosition(Collection<UUID> mailIds);

    Optional<Stay> findFirstByMailIdOrderByPositionDesc(UUID mailId);

    /** Cette personne a-t-elle eu le document entre les mains ? */
    @Query("""
            select count(s) > 0 from Stay s
            where s.mailId = :mailId and (s.assigneeId = :accountId or s.endedBy = :accountId)""")
    boolean isKnownTo(UUID mailId, UUID accountId);
}
