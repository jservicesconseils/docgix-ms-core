package ca.docgix.core.mail;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ScanDraftRepository extends JpaRepository<ScanDraft, UUID> {

    Optional<ScanDraft> findByIdAndOrganizationId(UUID id, UUID organizationId);

    List<ScanDraft> findByOrganizationIdAndCreatedAtBefore(UUID organizationId, Instant limit);

    /** 1 si ce brouillon existait encore : deux appels simultanés ne peuvent pas le prendre tous les deux. */
    @Modifying
    @Query("delete from ScanDraft d where d.id = :id")
    int take(UUID id);
}
