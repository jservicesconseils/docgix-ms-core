package ca.docgix.core.setup;

import ca.docgix.core.caller.Colleague;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.util.UUID;

/** Une étape du circuit que suivent les documents d'un type. */
@Entity
@Table(name = "route_steps")
public class RouteStep {

    @Id
    private UUID id;

    @Column(nullable = false, updatable = false)
    private UUID requestTypeId;

    @Column(nullable = false, updatable = false)
    private int position;

    @Column(nullable = false, updatable = false)
    private String action;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "department_id", updatable = false)
    private Department department;

    /** Nul : tout le service est averti, et quelqu'un prend le document. */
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

    protected RouteStep() {
    }

    RouteStep(RequestType type, int position, String action, Department department, Colleague assignee, int days,
              boolean signature, boolean visibleToDepositor) {
        this.id = UUID.randomUUID();
        this.requestTypeId = type.getId();
        this.position = position;
        this.action = action;
        this.department = department;
        this.assigneeId = assignee == null ? null : assignee.id();
        this.assigneeName = assignee == null ? null : assignee.fullName();
        this.days = days;
        this.signature = signature;
        this.visibleToDepositor = visibleToDepositor;
    }

    public UUID getRequestTypeId() {
        return requestTypeId;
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
