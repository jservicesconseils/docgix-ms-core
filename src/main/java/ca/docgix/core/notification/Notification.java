package ca.docgix.core.notification;

import ca.docgix.core.mail.Mail;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** « Un courrier vous attend », montré dans l'application. Le courriel viendra avec DFD-77. */
@Entity
@Table(name = "notifications")
public class Notification {

    @Id
    private UUID id;

    @Column(nullable = false, updatable = false)
    private UUID accountId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "mail_id", updatable = false)
    private Mail mail;

    @Column(nullable = false, updatable = false)
    private boolean personal;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    private Instant readAt;

    protected Notification() {
    }

    Notification(UUID accountId, Mail mail, boolean personal, Instant now) {
        this.id = UUID.randomUUID();
        this.accountId = accountId;
        this.mail = mail;
        this.personal = personal;
        this.createdAt = now;
    }

    public UUID getId() {
        return id;
    }

    public Mail getMail() {
        return mail;
    }

    public boolean isPersonal() {
        return personal;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public boolean isRead() {
        return readAt != null;
    }
}
