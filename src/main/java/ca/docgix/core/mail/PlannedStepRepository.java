package ca.docgix.core.mail;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface PlannedStepRepository extends JpaRepository<PlannedStep, UUID> {

    @EntityGraph(attributePaths = "department")
    List<PlannedStep> findByMailIdOrderByPosition(UUID mailId);

    @EntityGraph(attributePaths = "department")
    List<PlannedStep> findByMailIdInAndVisibleToDepositorTrueOrderByPosition(Collection<UUID> mailIds);
}
