package ca.docgix.core.mail;

import ca.docgix.core.caller.Caller;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** Le temps passé par un document chez quelqu'un : au guichet, dans un service, ou chez une personne. */
@Entity
@Table(name = "stays")
public class Stay {

    @Id
    private UUID id;

    @Column(nullable = false, updatable = false)
    private UUID mailId;

    @Column(nullable = false, updatable = false)
    private int position;

    /** Nul : au guichet, avant la transmission. */
    @Column(updatable = false)
    private String department;

    /** Le même service, pour les statistiques : son nom peut changer ensuite. */
    @Column(updatable = false)
    private UUID departmentId;

    @Column(updatable = false)
    private UUID assigneeId;

    @Column(updatable = false)
    private String assignee;

    @Column(updatable = false)
    private String action;

    @Column(nullable = false, updatable = false)
    private boolean planned;

    /** L'étape du circuit ; nulle hors du circuit. */
    @Column(updatable = false)
    private Integer routePosition;

    /** Une signature est demandée à cette étape. */
    @Column(nullable = false, updatable = false)
    private boolean signature;

    @Column(updatable = false)
    private String instruction;

    @Column(nullable = false, updatable = false)
    private LocalDate dueOn;

    @Column(nullable = false, updatable = false)
    private Instant startedAt;

    @Column(nullable = false, updatable = false)
    private String startedByName;

    private Instant endedAt;

    private UUID endedBy;

    private String endedByName;

    /** Ce qui a été fait, dit par la personne qui a fini. */
    private String note;

    protected Stay() {
    }

    /** Chez qui est le document maintenant, d'après sa fiche. */
    Stay(Mail mail, int position, String action, boolean planned, String instruction, Caller by, Instant now) {
        boolean atTheDesk = mail.getStatus() != MailStatus.FORWARDED;
        this.id = UUID.randomUUID();
        this.mailId = mail.getId();
        this.position = position;
        this.department = atTheDesk ? null : mail.getDepartment().getName();
        this.departmentId = atTheDesk ? null : mail.getDepartment().getId();
        this.assigneeId = atTheDesk ? null : mail.getAssigneeId();
        this.assignee = atTheDesk ? null : mail.getAssigneeName();
        this.action = action;
        this.planned = planned;
        this.routePosition = planned ? mail.getRoutePosition() : null;
        this.signature = mail.isToSign();
        this.instruction = instruction;
        this.dueOn = mail.getDueOn();
        this.startedAt = now;
        this.startedByName = by.fullName();
    }

    void end(Caller by, String note, Instant now) {
        this.endedAt = now;
        this.endedBy = by.accountId();
        this.endedByName = by.fullName();
        this.note = note;
    }

    /** Un doublon annoncé par erreur : le document n'avait pas bougé. */
    void resume() {
        this.endedAt = null;
        this.endedBy = null;
        this.endedByName = null;
        this.note = null;
    }

    public UUID getMailId() {
        return mailId;
    }

    public Integer getRoutePosition() {
        return routePosition;
    }

    public int getPosition() {
        return position;
    }

    public String getDepartment() {
        return department;
    }

    public String getAssignee() {
        return assignee;
    }

    public String getAction() {
        return action;
    }

    public boolean isPlanned() {
        return planned;
    }

    public boolean isSignature() {
        return signature;
    }

    public String getInstruction() {
        return instruction;
    }

    public LocalDate getDueOn() {
        return dueOn;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public String getStartedByName() {
        return startedByName;
    }

    public Instant getEndedAt() {
        return endedAt;
    }

    public String getEndedByName() {
        return endedByName;
    }

    public String getNote() {
        return note;
    }
}
