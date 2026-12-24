package ca.docgix.core.setup;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface RouteStepRepository extends JpaRepository<RouteStep, UUID> {

    @EntityGraph(attributePaths = "department")
    List<RouteStep> findByRequestTypeIdInOrderByPosition(Collection<UUID> requestTypeIds);

    boolean existsByDepartmentId(UUID departmentId);

    @Modifying
    @Query("delete from RouteStep s where s.requestTypeId = :requestTypeId")
    void deleteFor(UUID requestTypeId);
}
