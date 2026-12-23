package ca.docgix.core.setup;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ListItemRepository extends JpaRepository<ListItem, UUID> {

    boolean existsByOrganizationId(UUID organizationId);

    List<ListItem> findByOrganizationIdOrderByName(UUID organizationId);

    Optional<ListItem> findByIdAndOrganizationIdAndList(UUID id, UUID organizationId, MailroomList list);

    Optional<ListItem> findByOrganizationIdAndListAndNameIgnoreCase(UUID organizationId, MailroomList list,
                                                                    String name);

    boolean existsByOrganizationIdAndListAndActiveTrueAndIdNot(UUID organizationId, MailroomList list, UUID id);
}
