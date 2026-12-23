package ca.docgix.core.people;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface DepartmentMemberRepository extends JpaRepository<DepartmentMember, UUID> {

    List<DepartmentMember> findByOrganizationId(UUID organizationId);

    List<DepartmentMember> findByOrganizationIdAndDepartmentId(UUID organizationId, UUID departmentId);

    List<DepartmentMember> findByOrganizationIdAndAccountId(UUID organizationId, UUID accountId);

    boolean existsByDepartmentIdAndAccountId(UUID departmentId, UUID accountId);
}
