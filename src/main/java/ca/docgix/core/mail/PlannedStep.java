package ca.docgix.core.mail;

import ca.docgix.core.setup.Department;
import ca.docgix.core.setup.RouteStep;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.util.UUID;

/** Une étape prévue pour ce document, copiée du circuit de son type quand il y est entré. */
@Entity
@Table(name = "planned_steps")
public class PlannedStep {

    @Id
    private UUID id;

    @Column(nullable = false, updatable = false)
    private UUID mailId;

    @Column(nullable = false, updatable = false)
    private int position;

    @Column(nullable = false, updatable = false)
    private String action;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "department_id", updatable = false)
    private Department department;

    @Column(updatable = false)
    private UUID assigneeId;

    @Column(updatable = false)
    private String assigneeName;

    @Column(nullable = false, updatable = false)
    private int days;

    /** L'étape ne se termine qu'en signant le document. */
    @Column(nullable = false, updatable = false)
    private boolean signature;

    /** Le demandeur voit que son document est arrivé à cette étape. */
    @Column(nullable = false, updatable = false)
    private boolean visibleToDepositor;

    protected PlannedStep() {
    }

    PlannedStep(UUID mailId, RouteStep step) {
        this.id = UUID.randomUUID();
        this.mailId = mailId;
        this.position = step.getPosition();
        this.action = step.getAction();
        this.department = step.getDepartment();
        this.assigneeId = step.getAssigneeId();
        this.assigneeName = step.getAssigneeName();
        this.days = step.getDays();
        this.signature = step.isSignature();
        this.visibleToDepositor = step.isVisibleToDepositor();
    }

    public UUID getMailId() {
        return mailId;
    }

    public int getPosition() {
        return position;
    }

    public String getAction() {
        return action;
    }

    public Department getDepartment() {
        return department;
    }

    public UUID getAssigneeId() {
        return assigneeId;
    }

    public String getAssigneeName() {
        return assigneeName;
    }

    public int getDays() {
        return days;
    }

    public boolean isSignature() {
        return signature;
    }

    public boolean isVisibleToDepositor() {
        return visibleToDepositor;
    }
}
