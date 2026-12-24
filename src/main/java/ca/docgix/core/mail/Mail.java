package ca.docgix.core.mail;

import ca.docgix.core.caller.Caller;
import ca.docgix.core.caller.Colleague;
import ca.docgix.core.common.WorkDays;
import ca.docgix.core.depositor.Depositor;
import ca.docgix.core.setup.Department;
import ca.docgix.core.setup.InboxCard;
import ca.docgix.core.setup.ListItem;
import ca.docgix.core.setup.RequestType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

/** Un courrier enregistré. Sa référence ne change jamais, même s'il change de service. */
@Entity
@Table(name = "mails")
public class Mail {

    @Id
    private UUID id;

    @Column(nullable = false, updatable = false)
    private UUID organizationId;

    @Column(nullable = false, updatable = false)
    private String reference;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private MailChannel channel;

    /** Le mot de l'organisation, au moment de l'enregistrement. */
    @Column(updatable = false)
    private String channelName;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "request_type_id")
    private RequestType requestType;

    /** Le service destinataire ; après une transmission, celui qui a le courrier. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "department_id")
    private Department department;

    @Column(nullable = false)
    private String subject;

    @Column(nullable = false)
    private LocalDate receivedOn;

    @Column(nullable = false, updatable = false)
    private Instant registeredAt;

    @Column(nullable = false, updatable = false)
    private UUID registeredBy;

    @Column(nullable = false, updatable = false)
    private String registeredByName;

    @Column(nullable = false)
    private String depositorName;

    /** L'organisation pour laquelle il dépose, avec son nom de ce jour-là ; nulle pour un particulier. */
    @Column(updatable = false)
    private String depositorOrganization;

    /** Nul si elle n'est pas inscrite sur DocGix. */
    @Column(updatable = false)
    private UUID depositorOrganizationId;

    @Column(updatable = false)
    private UUID depositorAccountId;

    private String depositorPhone;

    private String depositorEmail;

    @Column(nullable = false)
    private int itemCount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Originals originals;

    @Column(updatable = false)
    private String originalsName;

    /** Avant la transmission : le jour où il faut l'avoir transmis. Ensuite : le jour où le service doit l'avoir traité. */
    @Column(nullable = false)
    private LocalDate dueOn;

    private Instant forwardedAt;

    private Instant completedAt;

    /** L'étape de travail où l'a placé la personne qui l'a ; nulle au départ. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "step_id")
    private InboxCard step;

    /** Dernière étape du circuit atteinte ; -1 avant la première, ou sans circuit. */
    @Column(nullable = false)
    private int routePosition = -1;

    /** Jour où tout devrait être fini, d'après le délai du type. Fixé à la première transmission. */
    private LocalDate finalDueOn;

    /** La personne qui l'a doit le signer avant qu'il puisse avancer. */
    @Column(nullable = false)
    private boolean toSign;

    /** Nul : tout le service le voit, et quelqu'un le prend. */
    private UUID assigneeId;

    private String assigneeName;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "duplicate_of")
    private Mail duplicateOf;

    @Column(nullable = false)
    private boolean scanRequired;

    /** Numéro de la dernière copie numérisée ; 0 s'il n'y en a pas. */
    @Column(nullable = false)
    private int scanVersion;

    @Column(nullable = false)
    private int receiptCount;

    private String receiptCodeHash;

    protected Mail() {
    }

    Mail(String reference, RequestType requestType, Department department, ListItem channel, ListItem originals,
         MailRequest.Registration details, Depositor depositor, Caller agent, Instant now) {
        this.id = details.id();
        this.organizationId = agent.organizationId();
        this.reference = reference;
        this.channel = MailChannel.valueOf(channel.getKind());
        this.channelName = channel.getName();
        this.requestType = requestType;
        this.department = department;
        this.subject = details.subject().trim();
        this.receivedOn = details.receivedOn();
        this.registeredAt = now;
        this.registeredBy = agent.accountId();
        this.registeredByName = agent.fullName();
        this.depositorName = depositor.name();
        this.depositorOrganization = depositor.organization();
        this.depositorOrganizationId = depositor.organizationId();
        this.depositorAccountId = depositor.accountId();
        this.depositorPhone = details.depositorPhone();
        this.depositorEmail = details.depositorEmail();
        this.itemCount = details.itemCount();
        this.originals = Originals.valueOf(originals.getKind());
        this.originalsName = originals.getName();
        this.dueOn = WorkDays.after(agent.today(), 1);
        this.scanRequired = true;
    }

    void classify(RequestType requestType, Department department) {
        if (department != this.department) {
            assign(null);
        }
        this.requestType = requestType;
        this.department = department;
    }

    /** {@code registeredOn} : le délai du type court depuis l'enregistrement. */
    void forward(Department department, LocalDate dueOn, boolean toSign, LocalDate registeredOn, Instant now) {
        if (finalDueOn == null) {
            this.finalDueOn = WorkDays.after(registeredOn, requestType.getProcessingDays());
        }
        this.completedAt = null;
        this.step = null;
        this.department = department;
        this.dueOn = dueOn;
        this.toSign = toSign;
        this.forwardedAt = now;
    }

    /** De nouveau à transmettre, par le guichet. */
    void returnToDesk(LocalDate dueOn) {
        this.forwardedAt = null;
        this.step = null;
        this.toSign = false;
        this.dueOn = dueOn;
        assign(null);
    }

    void sign() {
        this.toSign = false;
    }

    void assign(Colleague person) {
        this.assigneeId = person == null ? null : person.id();
        this.assigneeName = person == null ? null : person.fullName();
    }

    void reach(int routePosition) {
        this.routePosition = routePosition;
    }

    void place(InboxCard step) {
        this.step = step;
    }

    void complete(Instant now) {
        this.completedAt = now;
        this.step = null;
    }

    void linkTo(Mail original) {
        this.duplicateOf = original;
    }

    void requireScan(boolean required) {
        this.scanRequired = required;
    }

    int nextScanVersion() {
        return ++scanVersion;
    }

    void issueReceipt(String codeHash) {
        this.receiptCodeHash = codeHash;
        this.receiptCount++;
    }

    public MailStatus getStatus() {
        if (duplicateOf != null) {
            return MailStatus.DUPLICATE;
        }
        if (completedAt != null) {
            return MailStatus.COMPLETED;
        }
        if (forwardedAt != null) {
            return MailStatus.FORWARDED;
        }
        return isClassified() ? MailStatus.TO_FORWARD : MailStatus.TO_CLASSIFY;
    }

    /** Vrai aussi une fois traité ; faux si une signature refusée l'a renvoyé au guichet. */
    public boolean isForwarded() {
        return forwardedAt != null;
    }

    public boolean isClassified() {
        return requestType != null && department != null;
    }

    public boolean isLate(LocalDate today) {
        return duplicateOf == null && completedAt == null && WorkDays.between(dueOn, today) > 0;
    }

    public UUID getId() {
        return id;
    }

    public UUID getOrganizationId() {
        return organizationId;
    }

    public String getReference() {
        return reference;
    }

    public MailChannel getChannel() {
        return channel;
    }

    public RequestType getRequestType() {
        return requestType;
    }

    public Department getDepartment() {
        return department;
    }

    public String getSubject() {
        return subject;
    }

    public LocalDate getReceivedOn() {
        return receivedOn;
    }

    public Instant getRegisteredAt() {
        return registeredAt;
    }

    public UUID getRegisteredBy() {
        return registeredBy;
    }

    public String getRegisteredByName() {
        return registeredByName;
    }

    public String getDepositorName() {
        return depositorName;
    }

    public String getDepositorOrganization() {
        return depositorOrganization;
    }

    /** Celle du déposant, si elle n'est pas encore sur DocGix. */
    Optional<String> organizationToInvite() {
        return Optional.ofNullable(depositorOrganizationId == null ? depositorOrganization : null);
    }

    public UUID getDepositorOrganizationId() {
        return depositorOrganizationId;
    }

    public String getDepositorPhone() {
        return depositorPhone;
    }

    public String getDepositorEmail() {
        return depositorEmail;
    }

    public int getItemCount() {
        return itemCount;
    }

    public Originals getOriginals() {
        return originals;
    }

    public String getOriginalsName() {
        return originalsName;
    }

    public String getChannelName() {
        return channelName;
    }

    public LocalDate getDueOn() {
        return dueOn;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }

    public InboxCard getStep() {
        return step;
    }

    public int getRoutePosition() {
        return routePosition;
    }

    public LocalDate getFinalDueOn() {
        return finalDueOn;
    }

    public boolean isToSign() {
        return toSign;
    }

    public UUID getAssigneeId() {
        return assigneeId;
    }

    public String getAssigneeName() {
        return assigneeName;
    }

    public Mail getDuplicateOf() {
        return duplicateOf;
    }

    public boolean isScanRequired() {
        return scanRequired;
    }

    public int getScanVersion() {
        return scanVersion;
    }

    public int getReceiptCount() {
        return receiptCount;
    }

    public String getReceiptCodeHash() {
        return receiptCodeHash;
    }
}
