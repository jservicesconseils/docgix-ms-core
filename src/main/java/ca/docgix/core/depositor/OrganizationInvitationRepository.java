package ca.docgix.core.depositor;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface OrganizationInvitationRepository extends JpaRepository<OrganizationInvitation, UUID> {

    List<OrganizationInvitation> findByOrganizationIdOrderBySentAt(UUID organizationId);

    /** La dernière envoyée à cette organisation. */
    Optional<OrganizationInvitation> findFirstByOrganizationIdAndNameIgnoreCaseOrderBySentAtDesc(UUID organizationId,
                                                                                                 String name);

    boolean existsByOrganizationIdAndEmailAndSentAtAfter(UUID organizationId, String email, Instant since);

    long countByOrganizationIdAndSentAtAfter(UUID organizationId, Instant since);
}
