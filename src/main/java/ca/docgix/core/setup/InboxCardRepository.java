package ca.docgix.core.setup;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface InboxCardRepository extends JpaRepository<InboxCard, UUID> {

    List<InboxCard> findByOrganizationIdOrderByPosition(UUID organizationId);

    Optional<InboxCard> findByIdAndOrganizationIdAndKindAndShownTrue(UUID id, UUID organizationId, InboxCard.Kind kind);
}
