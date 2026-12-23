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

/** Une ligne de l'historique : qui, quoi, quand et pourquoi. Les noms sont ceux du moment. */
@Entity
@Table(name = "mail_events")
public class MailEvent {

    @Id
    private UUID id;

    @Column(nullable = false, updatable = false)
    private UUID mailId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private MailEventKind kind;

    @Column(nullable = false, updatable = false)
    private boolean isPublic;

    @Column(nullable = false, updatable = false)
    private Instant at;

    @Column(nullable = false, updatable = false)
    private UUID byId;

    @Column(nullable = false, updatable = false)
    private String byName;

    @Column(updatable = false)
    private String requestType;

    @Column(updatable = false)
    private String department;

    /** La personne qui traite le courrier, s'il y en a une. */
    @Column(updatable = false)
    private String assignee;

    @Column(updatable = false)
    private String note;

    protected MailEvent() {
    }

    MailEvent(Mail mail, MailEventKind kind, Caller by, String note, Instant at) {
        this.id = UUID.randomUUID();
        this.mailId = mail.getId();
        this.kind = kind;
        this.isPublic = kind.isPublic();
        this.at = at;
        this.byId = by.accountId();
        this.byName = by.fullName();
        this.requestType = mail.getRequestType() == null ? null : mail.getRequestType().getName();
        this.department = mail.getDepartment() == null ? null : mail.getDepartment().getName();
        this.assignee = mail.getAssigneeName();
        this.note = note;
    }

    public MailEventKind getKind() {
        return kind;
    }

    public Instant getAt() {
        return at;
    }

    public String getByName() {
        return byName;
    }

    public String getRequestType() {
        return requestType;
    }

    public String getDepartment() {
        return department;
    }

    public String getAssignee() {
        return assignee;
    }

    public String getNote() {
        return note;
    }
}
