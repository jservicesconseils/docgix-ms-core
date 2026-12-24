package ca.docgix.core.setup;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import org.springframework.data.domain.Persistable;

import java.time.Instant;
import java.util.UUID;

/**
 * Le bureau du courrier d'une organisation, qui numérote ses courriers.
 *
 * <p>{@link Persistable} force une insertion : sans lui, deux premiers usages
 * simultanés pourraient remettre le compteur de l'autre à zéro.
 */
@Entity
@Table(name = "mailrooms")
public class Mailroom implements Persistable<UUID> {

    @Id
    private UUID organizationId;

    /** Le nom que voient les autres organisations dans leurs dépôts. */
    @Column(nullable = false)
    private String organizationName;

    @Column(nullable = false, updatable = false)
    private String referencePrefix;

    @Column(nullable = false)
    private int lastYear;

    @Column(nullable = false)
    private int lastNumber;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @Transient
    private boolean fresh;

    protected Mailroom() {
    }

    Mailroom(UUID organizationId, String organizationName, String referencePrefix, Instant createdAt) {
        this.organizationId = organizationId;
        this.organizationName = organizationName;
        this.referencePrefix = referencePrefix;
        this.createdAt = createdAt;
        this.fresh = true;
    }

    /** Recommence à 1 chaque année. À appeler avec la ligne verrouillée. */
    public String nextReference(int year) {
        // Un changement de fuseau peut faire reculer l'année d'un cran le 1er janvier : on ne revient jamais en arrière.
        if (year > lastYear) {
            lastYear = year;
            lastNumber = 0;
        }
        lastNumber++;
        return "%s-%d-%06d".formatted(referencePrefix, lastYear, lastNumber);
    }

    @Override
    public UUID getId() {
        return organizationId;
    }

    @Override
    public boolean isNew() {
        return fresh;
    }

    /** Les comptes sont dans docgix-ms-identity : la copie du nom se met à jour à chaque enregistrement. */
    public void rename(String organizationName) {
        this.organizationName = organizationName;
    }

    public String getOrganizationName() {
        return organizationName;
    }

    public String getReferencePrefix() {
        return referencePrefix;
    }
}
