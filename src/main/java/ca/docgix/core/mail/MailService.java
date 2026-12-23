package ca.docgix.core.mail;

import ca.docgix.core.caller.Caller;
import ca.docgix.core.common.ApiException;
import ca.docgix.core.receipt.ReceiptCode;
import ca.docgix.core.receipt.ReceiptDocument;
import ca.docgix.core.receipt.ReceiptLanguage;
import ca.docgix.core.setup.Department;
import ca.docgix.core.setup.DepartmentRepository;
import ca.docgix.core.setup.Mailroom;
import ca.docgix.core.setup.MailroomRepository;
import ca.docgix.core.setup.MailroomSetup;
import ca.docgix.core.setup.RequestType;
import ca.docgix.core.setup.RequestTypeRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/** Le parcours d'un courrier : guichet (DFD-56), reçu (DFD-58), classement et transmission (DFD-59). */
@Service
public class MailService {

    private final MailRepository mails;
    private final MailEventRepository events;
    private final MovementRepository movements;
    private final ScanRepository scans;
    private final MailroomRepository mailrooms;
    private final RequestTypeRepository requestTypes;
    private final DepartmentRepository departments;
    private final ReceiptDocument receipts;

    public MailService(MailRepository mails, MailEventRepository events, MovementRepository movements,
                       ScanRepository scans, MailroomRepository mailrooms, RequestTypeRepository requestTypes,
                       DepartmentRepository departments, ReceiptDocument receipts) {
        this.mails = mails;
        this.events = events;
        this.movements = movements;
        this.scans = scans;
        this.mailrooms = mailrooms;
        this.requestTypes = requestTypes;
        this.departments = departments;
        this.receipts = receipts;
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
                .orElseThrow(ApiException::notFound), caller);
    }

    /** {@link MailroomSetup#ensureReady} doit avoir été appelé avant. */
    @Transactional
    public MailResponse.Details register(Caller agent, MailRequest.Registration request) {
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

        Instant now = Instant.now();
        RequestType type = request.requestTypeId() == null ? null : activeType(agent, request.requestTypeId());
        Department department = request.departmentId() == null ? null
                : activeDepartment(agent, request.departmentId());
        Mail mail = mails.save(new Mail(mailroom.nextReference(agent.today().getYear()), type, department, request,
                agent, now));
        record(mail, MailEventKind.RECEIVED, agent, null, now);
        recordFirstMovements(mail, request.storagePlace(), agent, now);
        return details(mail, agent);
    }

    /** L'original est passé par le guichet, puis il a été rangé ou rendu. */
    private void recordFirstMovements(Mail mail, String storagePlace, Caller agent, Instant now) {
        if (mail.getOriginals() == Originals.NONE) {
            return;
        }
        boolean english = "en".equals(agent.language());
        movements.save(new Movement(mail.getId(), MovementKind.RECEIVED, english ? "Front desk" : "Guichet", agent,
                now));
        // Une milliseconde plus tard, pour que le tri par date garde cet ordre.
        Instant next = now.plusMillis(1);
        if (mail.getOriginals() == Originals.RETURNED) {
            movements.save(new Movement(mail.getId(), MovementKind.RETURNED, mail.getDepositorName(), agent, next));
        } else if (hasText(storagePlace)) {
            movements.save(new Movement(mail.getId(), MovementKind.STORED, storagePlace.trim(), agent, next));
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
        if (mail.getStatus() == MailStatus.FORWARDED && department != mail.getDepartment()) {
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
        Mail mail = findOpen(agent, id);
        if (mail.getRequestType() == null) {
            throw ApiException.notClassified();
        }
        if (request.dueOn().isBefore(agent.today())) {
            throw ApiException.pastDueDate();
        }
        Instant now = Instant.now();
        mail.forward(activeDepartment(agent, request.departmentId()), request.dueOn(), now);
        record(mail, MailEventKind.FORWARDED, agent, request.instruction(), now);
        return details(mail, agent);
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
        movements.save(new Movement(mail.getId(), request.kind(), request.place().trim(), agent, Instant.now()));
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
                mail.getDepositorName(), mail.getReceivedOn(),
                mail.getRequestType() == null ? null : mail.getRequestType().getName(), mail.getItemCount()),
                language);
    }

    private MailResponse.Details details(Mail mail, Caller caller) {
        // Les listes sont lues en base : ce qui vient d'être ajouté doit y être.
        mails.flush();
        UUID id = mail.getId();
        return new MailResponse.Details(MailResponse.from(mail, caller.today()), mail.getRegisteredByName(),
                mail.getDepositorPhone(), mail.getDepositorEmail(), mail.getItemCount(), mail.getOriginals(),
                mail.getDuplicateOf() == null ? null : mail.getDuplicateOf().getReference(), mail.getReceiptCount(),
                events.findByMailIdOrderByAtDesc(id).stream().map(MailResponse.Event::from).toList(),
                movements.findByMailIdOrderByAtDesc(id).stream().map(MailResponse.Move::from).toList(),
                scans.findByMailIdOrderByVersionDesc(id).stream().map(MailResponse.Copy::from).toList());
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
