package ca.docgix.core.mail;

import ca.docgix.core.caller.Caller;
import ca.docgix.core.common.ApiException;
import ca.docgix.core.reading.LetterParser;
import ca.docgix.core.reading.Suggestion;
import ca.docgix.core.reading.TextReader;
import ca.docgix.core.scan.ScanStorage;
import ca.docgix.core.scan.ScannedFile;
import ca.docgix.core.setup.Department;
import ca.docgix.core.setup.RequestType;
import ca.docgix.core.setup.SetupService;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Les copies numérisées d'un courrier (DFD-57). */
@Service
public class ScanService {

    private static final Duration DRAFT_LIFE = Duration.ofDays(1);

    private final MailRepository mails;
    private final MailService journeys;
    private final ScanRepository scans;
    private final ScanDraftRepository drafts;
    private final SetupService setup;
    private final TextReader reader;
    private final ScanStorage storage;
    private final TransactionTemplate transaction;

    public ScanService(MailRepository mails, MailService journeys, ScanRepository scans, ScanDraftRepository drafts, SetupService setup,
                       TextReader reader, ScanStorage storage, TransactionTemplate transaction) {
        this.mails = mails;
        this.journeys = journeys;
        this.scans = scans;
        this.drafts = drafts;
        this.setup = setup;
        this.reader = reader;
        this.storage = storage;
        this.transaction = transaction;
    }

    /** Le fichier est contrôlé et déposé hors transaction, pour ne pas bloquer la base pendant l'envoi. */
    public void add(Caller agent, UUID mailId, List<byte[]> parts) {
        if (mails.findByIdAndOrganizationId(mailId, agent.organizationId()).isEmpty()) {
            throw ApiException.notFound();
        }
        ScannedFile file = ScannedFile.from(parts);
        String key = "%s/%s/%s.pdf".formatted(agent.organizationId(), mailId, UUID.randomUUID());
        storage.save(key, file.content());
        try {
            transaction.executeWithoutResult(status -> {
                Mail mail = mails.findForUpdate(mailId, agent.organizationId()).orElseThrow(ApiException::notFound);
                Instant now = Instant.now();
                scans.save(new Scan(mailId, mail.nextScanVersion(), key, file, agent, now));
                journeys.voidSignatures(mail, agent, now);
            });
        } catch (RuntimeException e) {
            storage.delete(key);
            throw e;
        }
    }

    /** {@link ca.docgix.core.setup.MailroomSetup#ensureReady} doit avoir été appelé avant. */
    public MailResponse.Draft addDraft(Caller agent, List<byte[]> parts) {
        ScannedFile file = ScannedFile.from(parts);
        String key = "%s/drafts/%s.pdf".formatted(agent.organizationId(), UUID.randomUUID());
        storage.save(key, file.content());
        ScanDraft draft;
        try {
            draft = drafts.save(new ScanDraft(agent.organizationId(), key, file, Instant.now()));
        } catch (RuntimeException e) {
            storage.delete(key);
            throw e;
        }
        deleteAbandoned(agent);
        return new MailResponse.Draft(draft.getId(), file.pageCount(), suggest(agent, file));
    }

    private Suggestion suggest(Caller agent, ScannedFile file) {
        Suggestion suggestion = LetterParser.parse(reader.read(file.content()), new LetterParser.Context(
                agent.organizationName(), agent.countryCode(),
                setup.requestTypes(agent).stream().filter(RequestType::isActive)
                        .map(type -> new LetterParser.Option(type.getId(), type.getName())).toList(),
                setup.departments(agent).stream().filter(Department::isActive)
                        .map(department -> new LetterParser.Option(department.getId(), department.getName()))
                        .toList()));
        if (suggestion.departmentId() != null || suggestion.requestTypeId() == null) {
            return suggestion;
        }
        return mails.usualDepartments(agent.organizationId(), suggestion.requestTypeId(), Limit.of(1)).stream()
                .findFirst().map(suggestion::withDepartment).orElse(suggestion);
    }

    /** Formulaires fermés sans enregistrer. Le fichier part après la ligne, et seulement si personne ne l'a prise. */
    private void deleteAbandoned(Caller agent) {
        for (ScanDraft old : drafts.findByOrganizationIdAndCreatedAtBefore(agent.organizationId(),
                Instant.now().minus(DRAFT_LIFE))) {
            Integer taken = transaction.execute(status -> drafts.take(old.getId()));
            if (taken != null && taken == 1) {
                storage.delete(old.getStorageKey());
            }
        }
    }

    public byte[] content(Caller caller, UUID mailId, int version) {
        Scan scan = mails.findByIdAndOrganizationId(mailId, caller.organizationId())
                .flatMap(mail -> scans.findByMailIdAndVersion(mail.getId(), version))
                .orElseThrow(ApiException::notFound);
        return storage.read(scan.getStorageKey());
    }
}
