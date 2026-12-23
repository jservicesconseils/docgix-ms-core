package ca.docgix.core.setup;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.UUID;

/** Un type de demande, avec son délai de traitement habituel. */
@Entity
@Table(name = "request_types")
public class RequestType {

    @Id
    private UUID id;

    @Column(nullable = false, updatable = false)
    private UUID organizationId;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false)
    private int processingDays;

    @Column(nullable = false)
    private boolean active;

    protected RequestType() {
    }

    RequestType(UUID organizationId, String name, int processingDays) {
        this.id = UUID.randomUUID();
        this.organizationId = organizationId;
        this.name = name;
        this.processingDays = processingDays;
        this.active = true;
    }

    void update(String name, int processingDays, boolean active) {
        this.name = name;
        this.processingDays = processingDays;
        this.active = active;
    }

    public UUID getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public int getProcessingDays() {
        return processingDays;
    }

    public boolean isActive() {
        return active;
    }
}
