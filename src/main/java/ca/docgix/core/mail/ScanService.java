package ca.docgix.core.mail;

import ca.docgix.core.caller.Caller;
import ca.docgix.core.common.ApiException;
import ca.docgix.core.scan.ScanStorage;
import ca.docgix.core.scan.ScannedFile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Les copies numérisées d'un courrier (DFD-57). */
@Service
public class ScanService {

    private final MailRepository mails;
    private final ScanRepository scans;
    private final ScanStorage storage;
    private final TransactionTemplate transaction;

    public ScanService(MailRepository mails, ScanRepository scans, ScanStorage storage,
                       TransactionTemplate transaction) {
        this.mails = mails;
        this.scans = scans;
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
                scans.save(new Scan(mailId, mail.nextScanVersion(), key, file, agent, Instant.now()));
            });
        } catch (RuntimeException e) {
            storage.delete(key);
            throw e;
        }
    }

    public byte[] content(Caller caller, UUID mailId, int version) {
        Scan scan = mails.findByIdAndOrganizationId(mailId, caller.organizationId())
                .flatMap(mail -> scans.findByMailIdAndVersion(mail.getId(), version))
                .orElseThrow(ApiException::notFound);
        return storage.read(scan.getStorageKey());
    }
}
