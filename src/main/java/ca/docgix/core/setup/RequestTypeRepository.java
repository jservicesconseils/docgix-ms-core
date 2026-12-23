package ca.docgix.core.setup;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RequestTypeRepository extends JpaRepository<RequestType, UUID> {

    Optional<RequestType> findByIdAndOrganizationId(UUID id, UUID organizationId);

    List<RequestType> findByOrganizationIdOrderByName(UUID organizationId);

    Optional<RequestType> findByOrganizationIdAndNameIgnoreCase(UUID organizationId, String name);
}
