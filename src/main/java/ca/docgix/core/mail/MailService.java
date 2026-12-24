package ca.docgix.core.mail;

import ca.docgix.core.caller.Caller;
import ca.docgix.core.common.ApiException;
import ca.docgix.core.common.WorkDays;
import ca.docgix.core.depositor.Depositor;
import ca.docgix.core.depositor.OrganizationInvitation;
import ca.docgix.core.depositor.OrganizationInvitationRepository;
import ca.docgix.core.notification.NotificationService;
import ca.docgix.core.people.PeopleService;
import ca.docgix.core.receipt.ReceiptCode;
import ca.docgix.core.receipt.ReceiptDocument;
import ca.docgix.core.receipt.ReceiptLanguage;
import ca.docgix.core.setup.Department;
import ca.docgix.core.setup.DepartmentRepository;
import ca.docgix.core.setup.InboxCard;
import ca.docgix.core.setup.InboxCards;
import ca.docgix.core.setup.ListItem;
import ca.docgix.core.setup.Mailroom;
import ca.docgix.core.setup.MailroomList;
import ca.docgix.core.setup.MailroomRepository;
import ca.docgix.core.setup.MailroomSetup;
import ca.docgix.core.setup.RequestType;
import ca.docgix.core.setup.RequestTypeRepository;
import ca.docgix.core.setup.SetupService;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Le parcours d'un courrier : guichet (DFD-56), reçu (DFD-58), classement et transmission (DFD-59). */
@Service
public class MailService {

    private static final int HANDLED_SHOWN = 100;

    private final MailRepository mails;
    private final MailEventRepository events;
    private final MovementRepository movements;
    private final ScanRepository scans;
    private final StayRepository stays;
    private final PlannedStepRepository plans;
    private final SignatureRepository signatures;
    private final SignatureCodeRepository codes;
    private final MailroomRepository mailrooms;
    private final RequestTypeRepository requestTypes;
    private final DepartmentRepository departments;
    private final ScanDraftRepository drafts;
    private final SetupService setup;
    private final PeopleService people;
    private final InboxCards cards;
    private final NotificationService notifications;
    private final ReceiptDocument receipts;
    private final OrganizationInvitationRepository invitations;

    public MailService(MailRepository mails, MailEventRepository events, MovementRepository movements,
                       ScanRepository scans, StayRepository stays, PlannedStepRepository plans,
                       SignatureRepository signatures, SignatureCodeRepository codes, MailroomRepository mailrooms, RequestTypeRepository requestTypes,
                       DepartmentRepository departments, ScanDraftRepository drafts, SetupService setup,
                       PeopleService people, InboxCards cards, NotificationService notifications, ReceiptDocument receipts,
                       OrganizationInvitationRepository invitations) {
        this.mails = mails;
        this.events = events;
        this.movements = movements;
        this.scans = scans;
        this.stays = stays;
        this.plans = plans;
        this.signatures = signatures;
        this.codes = codes;
        this.mailrooms = mailrooms;
        this.requestTypes = requestTypes;
        this.departments = departments;
        this.drafts = drafts;
        this.setup = setup;
        this.people = people;
        this.cards = cards;
        this.notifications = notifications;
        this.receipts = receipts;
        this.invitations = invitations;
    }

    @Transactional(readOnly = true)
    public List<MailResponse> list(Caller caller) {
        LocalDate today = caller.today();
        return mails.findByOrganizationIdOrderByRegisteredAtDesc(caller.organizationId()).stream()
                .map(mail -> MailResponse.from(mail, today)).toList();
    }

    @Transactional(readOnly = true)
    public MailResponse.Details details(Caller caller, UUID id) {
        return details(mails.findByIdAndOrganizationId(id, caller.organizationId())
                .filter(mail -> isVisible(mail, caller)).orElseThrow(ApiException::notFound), caller);
    }

    @Transactional(readOnly = true)
    public void requireVisible(Caller caller, UUID id) {
        mails.findByIdAndOrganizationId(id, caller.organizationId()).filter(mail -> isVisible(mail, caller))
                .orElseThrow(ApiException::notFound);
    }

    private boolean isVisible(Mail mail, Caller caller) {
        // Qui a eu le document peut encore suivre la suite.
        return caller.readsAllMail() || isAddressedTo(mail, caller)
                || stays.isKnownTo(mail.getId(), caller.accountId());
    }

    private boolean isAddressedTo(Mail mail, Caller caller) {
        return mail.getStatus() == MailStatus.FORWARDED && (mail.getAssigneeId() == null
                ? people.departmentsOf(caller).contains(mail.getDepartment().getId())
                : mail.getAssigneeId().equals(caller.accountId()));
    }

    @Transactional(readOnly = true)
    public MailResponse.Inbox inbox(Caller caller) {
        Set<UUID> departmentIds = people.departmentsOf(caller);
        LocalDate today = caller.today();
        return new MailResponse.Inbox(
                departments.findAllById(departmentIds).stream().map(MailResponse.Choice::from).toList(),
                mails.inbox(caller.organizationId(), caller.accountId(), departmentIds).stream()
                        .map(mail -> MailResponse.from(mail, today)).toList(),
                mails.handledBy(caller.organizationId(), caller.accountId(), Limit.of(HANDLED_SHOWN)).stream()
                        .map(mail -> MailResponse.from(mail, today)).toList(),
                setup.departments(caller).stream().filter(Department::isActive).map(MailResponse.Choice::from)
                        .toList(),
                people.people(caller), cards.list(caller).stream().filter(InboxCards.Card::shown).toList());
    }

    /** À finir d'ici le prochain jour ouvrable, ou déjà en retard : l'appelant est prévenu avant l'échéance, pas après. */
    @Transactional(readOnly = true)
    public List<MailResponse> dueSoon(Caller caller) {
        LocalDate nextDay = WorkDays.after(caller.today(), 1);
        return mails.inbox(caller.organizationId(), caller.accountId(), people.departmentsOf(caller)).stream()
                .filter(mail -> !mail.getDueOn().isAfter(nextDay))
                .map(mail -> MailResponse.from(mail, caller.today())).toList();
    }

    /** Se servir dans les courriers du service, ou passer le sien à un collègue. Un agent du courrier peut tout confier. */
    @Transactional
    public MailResponse.Details assign(Caller caller, UUID id, UUID accountId) {
        Mail mail = findHeld(caller, id);
        Instant now = Instant.now();
        mail.assign(people.requireMember(caller, mail.getDepartment().getId(), accountId));
        record(mail, MailEventKind.ASSIGNED, caller, null, now);
        Stay before = currentStay(mail);
        startStay(mail, before.getAction(), before.isPlanned(), before.getInstruction(), caller, now);
        announce(mail, caller, now);
        return details(mail, caller);
    }

    /** Où en est le travail, chez la personne qui a le document : « En attente de signature »... */
    @Transactional
    public MailResponse.Details place(Caller caller, UUID id, UUID stepId) {
        Mail mail = findHeld(caller, id);
        InboxCard step = stepId == null ? null : cards.step(caller, stepId);
        UUID previous = mail.getStep() == null ? null : mail.getStep().getId();
        if (!Objects.equals(stepId, previous)) {
            mail.place(step);
            record(mail, MailEventKind.PLACED, caller, step == null ? null : step.getName(), Instant.now());
        }
        return details(mail, caller);
    }

    /** Traité : le document passe à l'étape suivante de son circuit. Après la dernière, ou sans circuit, il est fini. */
    @Transactional
    public MailResponse.Details complete(Caller caller, UUID id, String note) {
        Mail mail = findHeld(caller, id);
        if (mail.isToSign()) {
            throw ApiException.signatureRequired();
        }
        Instant now = Instant.now();
        String done = hasText(note) ? note.trim() : null;
        Optional<PlannedStep> next = nextStep(mail);
        record(mail, next.isPresent() ? MailEventKind.STEP_DONE : MailEventKind.COMPLETED, caller, done, now);
        advance(mail, next, done, caller, now);
        return details(mail, caller);
    }

    private void advance(Mail mail, Optional<PlannedStep> next, String done, Caller caller, Instant now) {
        currentStay(mail).end(caller, done, now);
        if (next.isPresent()) {
            follow(mail, next.get(), null, caller, now);
        } else {
            mail.complete(now);
            notifications.withdraw(mail);
        }
    }

    /**
     * Le document que l'appelant doit signer. Gérer tout le registre ne suffit pas :
     * seule la personne prévue signe, ou quelqu'un du service si personne n'est nommé.
     *
     * @param version celle que la personne a lue
     */
    @Transactional
    Mail requireSignable(Caller caller, UUID id, int version) {
        Mail mail = requireAsked(caller, id);
        if (mail.getScanVersion() == 0) {
            throw ApiException.nothingToSign();
        }
        if (mail.getScanVersion() != version) {
            throw ApiException.documentChanged();
        }
        return mail;
    }

    private Mail requireAsked(Caller caller, UUID id) {
        Mail mail = find(caller, id);
        if (!isAddressedTo(mail, caller)) {
            throw ApiException.notFound();
        }
        if (!mail.isToSign()) {
            throw ApiException.notToSign();
        }
        return mail;
    }

    /** L'étape du circuit en cours ; nulle si le document est chez cette personne hors du circuit. */
    Integer plannedPosition(Mail mail) {
        return currentStay(mail).isPlanned() ? mail.getRoutePosition() : null;
    }

    /** Signé : l'étape est finie, et le document suit son chemin. */
    void signed(Mail mail, Caller signer, Instant now) {
        mail.sign();
        record(mail, MailEventKind.SIGNED, signer, null, now);
        Optional<PlannedStep> next = nextStep(mail);
        if (next.isEmpty()) {
            // Une milliseconde plus tard, pour que le tri par date garde cet ordre.
            record(mail, MailEventKind.COMPLETED, signer, null, now.plusMillis(1));
        }
        advance(mail, next, null, signer, now.plusMillis(1));
    }

    /** Le guichet corrige et transmet à nouveau : le circuit reprend à l'étape refusée. */
    @Transactional
    public MailResponse.Details refuseSignature(Caller caller, UUID id, String reason) {
        Mail mail = requireAsked(caller, id);
        Instant now = Instant.now();
        String why = reason.trim();
        record(mail, MailEventKind.SIGNATURE_REFUSED, caller, why, now);
        Stay refused = currentStay(mail);
        refused.end(caller, why, now);
        if (refused.isPlanned()) {
            mail.reach(mail.getRoutePosition() - 1);
        }
        mail.returnToDesk(WorkDays.after(caller.today(), 1));
        startStay(mail, null, false, why, caller, now);
        notifications.announce(mail, List.of(mail.getRegisteredBy()), true, now);
        return details(mail, caller);
    }

    /**
     * La copie vient d'être remplacée : ce qui a été signé portait sur une autre
     * version. Le circuit repart de la première signature à refaire.
     */
    void voidSignatures(Mail mail, Caller agent, Instant now) {
        codes.cancel(mail.getId());
        List<Signature> valid = signatures.findByMailIdAndVoidedAtIsNull(mail.getId());
        if (valid.isEmpty()) {
            return;
        }
        if (mail.getStatus() == MailStatus.COMPLETED) {
            throw ApiException.signedDocument();
        }
        valid.forEach(signature -> signature.cancel(now));
        record(mail, MailEventKind.SIGNATURES_VOIDED, agent, null, now);
        valid.stream().map(Signature::getRoutePosition).filter(Objects::nonNull).min(Integer::compare)
                .ifPresent(first -> {
                    mail.reach(first - 1);
                    if (mail.getStatus() == MailStatus.FORWARDED) {
                        nextStep(mail).ifPresent(step -> follow(mail, step, null, agent, now));
                    }
                });
    }

    /** Un document transmis, que l'appelant a entre les mains ou qu'il gère depuis le guichet. */
    private Mail findHeld(Caller caller, UUID id) {
        Mail mail = find(caller, id);
        if (!caller.managesAllMail() && !isAddressedTo(mail, caller)) {
            // Un collègue l'a peut-être pris à l'instant.
            throw ApiException.notFound();
        }
        if (mail.getStatus() != MailStatus.FORWARDED) {
            throw ApiException.notForwarded();
        }
        return mail;
    }

    private Optional<PlannedStep> nextStep(Mail mail) {
        return plans.findByMailIdOrderByPosition(mail.getId()).stream()
                .filter(step -> step.getPosition() > mail.getRoutePosition()).findFirst();
    }

    /**
     * L'étape prévue. {@code chosen} compte seulement si le circuit ne nomme personne.
     * Une personne partie du service depuis laisse sa place à tout le service.
     */
    private void follow(Mail mail, PlannedStep step, UUID chosen, Caller by, Instant now) {
        Department department = step.getDepartment();
        UUID wanted = step.getAssigneeId() == null ? chosen : step.getAssigneeId();
        mail.assign(wanted == null ? null : people.findMember(by, department.getId(), wanted).orElse(null));
        mail.reach(step.getPosition());
        send(mail, department, WorkDays.after(by.today(), step.getDays()), step.getAction(), true,
                step.isSignature(), null, by, now);
    }

    /** Le circuit du type est copié à la première transmission. */
    private void plan(Mail mail) {
        if (!mail.isForwarded() && plans.findByMailIdOrderByPosition(mail.getId()).isEmpty()) {
            setup.route(mail.getRequestType()).forEach(step -> plans.save(new PlannedStep(mail.getId(), step)));
        }
    }

    private Stay currentStay(Mail mail) {
        return stays.findFirstByMailIdOrderByPositionDesc(mail.getId()).orElseThrow();
    }

    /** Ferme le séjour précédent, s'il ne l'est pas déjà, et ouvre le suivant. */
    private void startStay(Mail mail, String action, boolean planned, String instruction, Caller by, Instant now) {
        Optional<Stay> last = stays.findFirstByMailIdOrderByPositionDesc(mail.getId());
        last.filter(stay -> stay.getEndedAt() == null).ifPresent(stay -> stay.end(by, null, now));
        stays.save(new Stay(mail, last.map(stay -> stay.getPosition() + 1).orElse(0), action, planned, instruction,
                by, now));
    }

    /** À la personne choisie, sinon à tout le service. Personne n'est averti de ce qu'il vient de prendre lui-même. */
    private void announce(Mail mail, Caller by, Instant now) {
        boolean personal = mail.getAssigneeId() != null;
        List<UUID> recipients = personal ? List.of(mail.getAssigneeId())
                : people.membersOf(by, mail.getDepartment().getId());
        notifications.announce(mail, recipients.stream()
                .filter(recipient -> !(personal && recipient.equals(by.accountId()))).toList(), personal, now);
    }

    /** {@link MailroomSetup#ensureReady} doit avoir été appelé avant. */
    @Transactional
    public MailResponse.Details register(Caller agent, MailRequest.Registration request, Depositor depositor) {
        Mailroom mailroom = mailrooms.findForUpdate(agent.organizationId()).orElseThrow(ApiException::notFound);
        // Même formulaire envoyé deux fois (réseau coupé, double clic) : le premier enregistrement suffit.
        Optional<Mail> existing = mails.findById(request.id());
        if (existing.isPresent()) {
            if (!existing.get().getOrganizationId().equals(agent.organizationId())) {
                throw ApiException.idAlreadyUsed();
            }
            return details(existing.get(), agent);
        }
        if (request.receivedOn().isAfter(agent.today())) {
            throw ApiException.futureReception();
        }

        mailroom.rename(agent.organizationName());
        Instant now = Instant.now();
        RequestType type = request.requestTypeId() == null ? null : activeType(agent, request.requestTypeId());
        Department department = request.departmentId() == null ? null
                : activeDepartment(agent, request.departmentId());
        Mail mail = mails.save(new Mail(mailroom.nextReference(agent.today().getYear()), type, department,
                setup.activeItem(agent, MailroomList.CHANNELS, request.channelId()),
                setup.activeItem(agent, MailroomList.ORIGINALS, request.originalsId()), request, depositor, agent, now));
        record(mail, MailEventKind.RECEIVED, agent, null, now);
        startStay(mail, null, false, null, agent, now);
        recordFirstMovements(mail, request.storagePlace(), agent, now);
        if (request.draftId() != null) {
            attach(mail, request.draftId(), agent, now);
        }
        if (request.assigneeId() != null) {
            if (department == null) {
                throw ApiException.notAMember();
            }
            mail.assign(people.requireMember(agent, department.getId(), request.assigneeId()));
        }
        if (request.forward()) {
            if (type == null) {
                throw ApiException.notClassified();
            }
            plan(mail);
            Optional<PlannedStep> first = nextStep(mail);
            if (first.isPresent()) {
                follow(mail, first.get(), request.assigneeId(), agent, now);
            } else if (department == null) {
                throw ApiException.notClassified();
            } else {
                send(mail, department, WorkDays.after(agent.today(), type.getProcessingDays()), null, false, false,
                        null, agent, now);
            }
        }
        return details(mail, agent);
    }

    private void attach(Mail mail, UUID draftId, Caller agent, Instant now) {
        ScanDraft draft = drafts.findByIdAndOrganizationId(draftId, agent.organizationId())
                .orElseThrow(ApiException::draftExpired);
        scans.save(new Scan(mail.getId(), mail.nextScanVersion(), draft, agent, now));
        if (drafts.take(draftId) == 0) {
            throw ApiException.draftExpired();
        }
    }

    /** L'original est passé par le guichet, puis il a été rangé ou rendu. */
    private void recordFirstMovements(Mail mail, String storagePlace, Caller agent, Instant now) {
        if (mail.getOriginals() == Originals.NONE) {
            return;
        }
        boolean english = "en".equals(agent.language());
        movements.save(new Movement(mail.getId(), MovementKind.RECEIVED, null, english ? "Front desk" : "Guichet", agent,
                now));
        // Une milliseconde plus tard, pour que le tri par date garde cet ordre.
        Instant next = now.plusMillis(1);
        if (mail.getOriginals() == Originals.RETURNED) {
            movements.save(new Movement(mail.getId(), MovementKind.RETURNED, null, mail.getDepositorName(), agent,
                    next));
        } else if (hasText(storagePlace)) {
            movements.save(new Movement(mail.getId(), MovementKind.STORED, null, storagePlace.trim(), agent, next));
        }
    }

    @Transactional
    public MailResponse.Details classify(Caller agent, UUID id, MailRequest.Classification request) {
        Mail mail = findOpen(agent, id);
        RequestType type = isCurrent(mail.getRequestType() == null ? null : mail.getRequestType().getId(),
                request.requestTypeId()) ? mail.getRequestType() : activeType(agent, request.requestTypeId());
        Department department = isCurrent(mail.getDepartment() == null ? null : mail.getDepartment().getId(),
                request.departmentId()) ? mail.getDepartment() : activeDepartment(agent, request.departmentId());

        // Une fois le courrier parti, seule une nouvelle transmission peut le changer de service.
        if (mail.isForwarded() && department != mail.getDepartment()) {
            throw ApiException.alreadyForwarded();
        }
        if (mail.isClassified() && !hasText(request.reason())) {
            throw ApiException.reasonRequired();
        }
        mail.classify(type, department);
        record(mail, MailEventKind.CLASSIFIED, agent, request.reason(), Instant.now());
        return details(mail, agent);
    }

    @Transactional
    public MailResponse.Details forward(Caller agent, UUID id, MailRequest.Forwarding request) {
        Mail mail = agent.managesAllMail() ? findOpen(agent, id) : findHeld(agent, id);
        if (mail.getRequestType() == null) {
            throw ApiException.notClassified();
        }
        if (request.dueOn().isBefore(agent.today())) {
            throw ApiException.pastDueDate();
        }
        if (mail.isToSign() && !agent.managesAllMail()) {
            throw ApiException.signatureRequired();
        }
        Department department = activeDepartment(agent, request.departmentId());
        mail.assign(request.assigneeId() == null ? null
                : people.requireMember(agent, department.getId(), request.assigneeId()));
        plan(mail);
        Optional<PlannedStep> next = nextStep(mail).filter(step -> step.getDepartment().getId().equals(department.getId())
                && (step.getAssigneeId() == null || step.getAssigneeId().equals(request.assigneeId())));
        if (next.isPresent()) {
            mail.reach(next.get().getPosition());
        } else if (!plans.findByMailIdOrderByPosition(id).isEmpty()) {
            // Sortir du circuit : possible, mais jamais sans dire pourquoi.
            if (!agent.managesAllMail()) {
                throw ApiException.followsARoute();
            }
            if (!hasText(request.instruction())) {
                throw ApiException.reasonRequired();
            }
            Stay left = currentStay(mail);
            if (left.isPlanned() && left.getEndedAt() == null) {
                // L'étape quittée n'est pas faite : le document y reviendra après ce détour.
                mail.reach(mail.getRoutePosition() - 1);
            }
        }
        send(mail, department, request.dueOn(), next.map(PlannedStep::getAction).orElse(null), next.isPresent(),
                request.asksForSignature() || next.filter(PlannedStep::isSignature).isPresent(), request.instruction(), agent, Instant.now());
        return details(mail, agent);
    }

    private void send(Mail mail, Department department, LocalDate dueOn, String action, boolean planned,
                      boolean toSign, String instruction, Caller agent, Instant now) {
        mail.forward(department, dueOn, toSign, mail.getRegisteredAt().atZone(agent.timeZone()).toLocalDate(), now);
        // Une milliseconde plus tard qu'une réception enregistrée au même moment, pour l'ordre de l'historique.
        record(mail, MailEventKind.FORWARDED, agent, instruction, now.plusMillis(1));
        startStay(mail, action, planned, hasText(instruction) ? instruction.trim() : null, agent, now);
        announce(mail, agent, now);
    }

    /** Le doublon sort des files de travail, mais garde sa référence, son reçu et ses pièces. */
    @Transactional
    public MailResponse.Details linkDuplicate(Caller agent, UUID id, MailRequest.Duplicate request) {
        Mail mail = findOpen(agent, id);
        Mail original = mails.findByReferenceAndOrganizationId(
                        request.originalReference().trim().toUpperCase(Locale.ROOT), agent.organizationId())
                .filter(found -> !found.getId().equals(id) && found.getDuplicateOf() == null)
                .orElseThrow(ApiException::invalidDuplicate);
        // Pas de chaîne : un courrier qui a déjà des doublons reste l'original.
        if (mails.existsByDuplicateOfId(id)) {
            throw ApiException.invalidDuplicate();
        }
        mail.linkTo(original);
        notifications.withdraw(mail);
        Stay stay = currentStay(mail);
        if (stay.getEndedAt() == null) {
            stay.end(agent, null, Instant.now());
        }
        record(mail, MailEventKind.DUPLICATE_LINKED, agent,
                original.getReference() + ". " + request.reason().trim(), Instant.now());
        return details(mail, agent);
    }

    @Transactional
    public MailResponse.Details unlinkDuplicate(Caller agent, UUID id) {
        Mail mail = find(agent, id);
        if (mail.getDuplicateOf() != null) {
            String original = mail.getDuplicateOf().getReference();
            mail.linkTo(null);
            if (mail.getStatus() != MailStatus.COMPLETED) {
                currentStay(mail).resume();
            }
            record(mail, MailEventKind.DUPLICATE_UNLINKED, agent, original, Instant.now());
        }
        return details(mail, agent);
    }

    @Transactional
    public MailResponse.Details requireScan(Caller agent, UUID id, boolean required) {
        Mail mail = find(agent, id);
        if (mail.isScanRequired() != required) {
            mail.requireScan(required);
            record(mail, required ? MailEventKind.SCAN_REQUESTED : MailEventKind.SCAN_WAIVED, agent, null,
                    Instant.now());
        }
        return details(mail, agent);
    }

    @Transactional
    public MailResponse.Details move(Caller agent, UUID id, MailRequest.Move request) {
        Mail mail = find(agent, id);
        ListItem movement = setup.activeItem(agent, MailroomList.MOVEMENTS, request.movementId());
        movements.save(new Movement(mail.getId(), MovementKind.valueOf(movement.getKind()), movement.getName(),
                request.place().trim(), agent, Instant.now()));
        return details(mail, agent);
    }

    /**
     * Chaque impression crée un nouveau code secret, et le précédent ne vaut plus
     * rien : seule son empreinte est gardée, on ne peut donc pas le réimprimer.
     */
    @Transactional
    public byte[] issueReceipt(Caller agent, UUID id, ReceiptLanguage language) {
        Mail mail = find(agent, id);
        ReceiptCode code = ReceiptCode.random();
        mail.issueReceipt(code.hash());
        record(mail, MailEventKind.RECEIPT_ISSUED, agent, null, Instant.now());
        return receipts.render(new ReceiptDocument.Content(agent.organizationName(), mail.getReference(), code.text(),
                mail.getDepositorName(), mail.getDepositorOrganization(), mail.getReceivedOn(),
                mail.getRequestType() == null ? null : mail.getRequestType().getName(), mail.getItemCount()),
                language);
    }

    private MailResponse.Details details(Mail mail, Caller caller) {
        // Les listes sont lues en base : ce qui vient d'être ajouté doit y être.
        mails.flush();
        UUID id = mail.getId();
        return new MailResponse.Details(MailResponse.from(mail, caller.today()), mail.getRegisteredByName(),
                mail.getChannelName(), mail.getDepositorPhone(), mail.getDepositorEmail(),
                invitation(mail),
                mail.getItemCount(), mail.getOriginals(),
                mail.getOriginalsName(),
                mail.getDuplicateOf() == null ? null : mail.getDuplicateOf().getReference(), mail.getReceiptCount(),
                events.findByMailIdOrderByAtDesc(id).stream().map(MailResponse.Event::from).toList(),
                movements.findByMailIdOrderByAtDesc(id).stream().map(MailResponse.Move::from).toList(),
                scans.findByMailIdOrderByVersionDesc(id).stream().map(MailResponse.Copy::from).toList(),
                signatures.findByMailIdOrderByVersion(id).stream().map(MailResponse.Signed::from).toList(),
                Journey.of(mail, stays.findByMailIdOrderByPosition(id), plans.findByMailIdOrderByPosition(id),
                        caller.timeZone(), caller.today()));
    }

    private MailResponse.Invitation invitation(Mail mail) {
        return mail.organizationToInvite().flatMap(name -> invitations
                .findFirstByOrganizationIdAndNameIgnoreCaseOrderBySentAtDesc(mail.getOrganizationId(), name)).map(MailResponse.Invitation::from).orElse(null);
    }

    /** Le nom de l'organisation déposante à inviter à s'inscrire. */
    @Transactional(readOnly = true)
    public String organizationToInvite(Caller agent, UUID id) {
        return mails.findByIdAndOrganizationId(id, agent.organizationId()).orElseThrow(ApiException::notFound)
                .organizationToInvite().orElseThrow(ApiException::notInvitable);
    }

    @Transactional
    public MailResponse.Details invited(Caller agent, UUID id, OrganizationInvitation invitation) {
        Mail mail = find(agent, id);
        record(mail, MailEventKind.ORGANIZATION_INVITED, agent, invitation.getEmail(), invitation.getSentAt());
        return details(mail, agent);
    }

    private void record(Mail mail, MailEventKind kind, Caller by, String note, Instant at) {
        events.save(new MailEvent(mail, kind, by, hasText(note) ? note.trim() : null, at));
    }

    private Mail find(Caller agent, UUID id) {
        return mails.findForUpdate(id, agent.organizationId()).orElseThrow(ApiException::notFound);
    }

    private Mail findOpen(Caller agent, UUID id) {
        Mail mail = find(agent, id);
        if (mail.getStatus() == MailStatus.DUPLICATE) {
            throw ApiException.isDuplicate();
        }
        return mail;
    }

    private RequestType activeType(Caller agent, UUID id) {
        return requestTypes.findByIdAndOrganizationId(id, agent.organizationId()).filter(RequestType::isActive)
                .orElseThrow(ApiException::inactiveChoice);
    }

    private Department activeDepartment(Caller agent, UUID id) {
        return departments.findByIdAndOrganizationId(id, agent.organizationId()).filter(Department::isActive)
                .orElseThrow(ApiException::inactiveChoice);
    }

    /** Garder un choix retiré de la liste reste permis ; le choisir à nouveau, non. */
    private static boolean isCurrent(UUID current, UUID requested) {
        return Objects.equals(current, requested);
    }

    private static boolean hasText(String text) {
        return text != null && !text.isBlank();
    }
}
