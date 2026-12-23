package ca.docgix.core.mail;

import ca.docgix.core.caller.Caller;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** Un déplacement de l'original papier. Le plus récent dit où il se trouve. */
@Entity
@Table(name = "mail_movements")
public class Movement {

    @Id
    private UUID id;

    @Column(nullable = false, updatable = false)
    private UUID mailId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private MovementKind kind;

    /** Un endroit, un service ou une personne. */
    @Column(nullable = false, updatable = false)
    private String place;

    @Column(nullable = false, updatable = false)
    private Instant at;

    @Column(nullable = false, updatable = false)
    private UUID byId;

    @Column(nullable = false, updatable = false)
    private String byName;

    protected Movement() {
    }

    Movement(UUID mailId, MovementKind kind, String place, Caller by, Instant at) {
        this.id = UUID.randomUUID();
        this.mailId = mailId;
        this.kind = kind;
        this.place = place;
        this.at = at;
        this.byId = by.accountId();
        this.byName = by.fullName();
    }

    public MovementKind getKind() {
        return kind;
    }

    public String getPlace() {
        return place;
    }

    public Instant getAt() {
        return at;
    }

    public String getByName() {
        return byName;
    }
}
