package ca.docgix.core.people;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.UUID;

/** Une personne rattachée à un service. */
@Entity
@Table(name = "department_members")
public class DepartmentMember {

    @Id
    private UUID id;

    @Column(nullable = false, updatable = false)
    private UUID organizationId;

    @Column(nullable = false, updatable = false)
    private UUID departmentId;

    @Column(nullable = false, updatable = false)
    private UUID accountId;

    protected DepartmentMember() {
    }

    DepartmentMember(UUID organizationId, UUID departmentId, UUID accountId) {
        this.id = UUID.randomUUID();
        this.organizationId = organizationId;
        this.departmentId = departmentId;
        this.accountId = accountId;
    }

    public UUID getDepartmentId() {
        return departmentId;
    }

    public UUID getAccountId() {
        return accountId;
    }
}
