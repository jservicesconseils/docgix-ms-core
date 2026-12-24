package ca.docgix.core.depositor;

import ca.docgix.core.caller.Caller;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** Une organisation déposante, pas encore inscrite, invitée par courriel à le faire. */
@Entity
@Table(name = "organization_invitations")
public class OrganizationInvitation {

    @Id
    private UUID id;

    @Column(nullable = false, updatable = false)
    private UUID organizationId;

    @Column(nullable = false, updatable = false)
    private String name;

    @Column(nullable = false, updatable = false)
    private String email;

    @Column(nullable = false, updatable = false)
    private Instant sentAt;

    @Column(nullable = false, updatable = false)
    private UUID sentBy;

    @Column(nullable = false, updatable = false)
    private String sentByName;

    protected OrganizationInvitation() {
    }

    OrganizationInvitation(Caller agent, String name, String email, Instant now) {
        this.id = UUID.randomUUID();
        this.organizationId = agent.organizationId();
        this.name = name;
        this.email = email;
        this.sentAt = now;
        this.sentBy = agent.accountId();
        this.sentByName = agent.fullName();
    }

    public String getName() {
        return name;
    }

    public String getEmail() {
        return email;
    }

    public Instant getSentAt() {
        return sentAt;
    }
}
