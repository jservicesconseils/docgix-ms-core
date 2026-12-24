package ca.docgix.core.mail;

import ca.docgix.core.caller.Caller;
import ca.docgix.core.common.ApiException;
import ca.docgix.core.email.Mailer;
import ca.docgix.core.scan.ScanStorage;
import ca.docgix.core.scan.ScannedFile;
import ca.docgix.core.signature.SignatureInk;
import ca.docgix.core.signature.SignatureLanguage;
import ca.docgix.core.signature.SignaturePage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Signer un document sans l'imprimer (DFD-96), comme dans BorderBridge : lire,
 * confirmer son identité avec un code reçu par courriel, tracer ou écrire sa
 * signature. Qui peut signer, et sur quelle version, est décidé par {@link MailService#requireSignable}.
 */
@Service
public class SignatureService {

    private static final Logger LOG = LoggerFactory.getLogger(SignatureService.class);

    private record Email(String subject, String text) {
    }

    private final MailService mails;
    private final ScanRepository scans;
    private final SignatureRepository signatures;
    private final SignatureCodeRepository codes;
    private final SavedSignatureRepository saved;
    private final ScanStorage storage;
    private final Mailer mailer;
    private final TransactionTemplate transaction;

    public SignatureService(MailService mails, ScanRepository scans, SignatureRepository signatures,
                            SignatureCodeRepository codes, SavedSignatureRepository saved, ScanStorage storage, Mailer mailer,
                            TransactionTemplate transaction) {
        this.mails = mails;
        this.scans = scans;
        this.signatures = signatures;
        this.codes = codes;
        this.saved = saved;
        this.storage = storage;
        this.mailer = mailer;
        this.transaction = transaction;
    }

    /** Le courriel part hors transaction. S'il est refusé, le code est effacé : la personne peut recommencer tout de suite. */
    public MailResponse.CodeSent sendCode(Caller signer, UUID mailId, int version) {
        String code = SignatureCode.random();
        SignatureLanguage texts = SignatureLanguage.of(signer.language());
        Email email = transaction.execute(status -> {
            Mail mail = mails.requireSignable(signer, mailId, version);
            Instant now = Instant.now();
            SignatureCode stored = codes.findByMailIdAndAccountId(mailId, signer.accountId()).orElse(null);
            if (stored == null) {
                stored = new SignatureCode(mailId, signer.accountId());
            } else if (stored.isTooRecent(now)) {
                throw ApiException.codeTooSoon();
            }
            stored.renew(code, now);
            codes.save(stored);
            return new Email(texts.emailSubject(mail.getReference()), texts.emailText(signer.fullName(),
                    mail.getReference(), mail.getSubject(), code, signer.organizationName()));
        });
        try {
            mailer.send(signer.email(), email.subject(), email.text());
        } catch (RuntimeException e) {
            LOG.error("Code de signature non envoyé", e);
            transaction.executeWithoutResult(status -> codes.use(mailId, signer.accountId()));
            throw ApiException.emailUnavailable();
        }
        return new MailResponse.CodeSent(signer.email(), SignatureCode.RESEND_AFTER.toSeconds());
    }

    /** Le PDF est fabriqué et déposé hors transaction ; tout est revérifié avant de l'enregistrer. */
    public void sign(Caller signer, UUID mailId, MailRequest.Signing request, Signature.Origin origin) {
        SignatureInk ink = ink(signer, request);
        // Sans exception dans la transaction : un mauvais essai doit rester compté.
        Optional<ApiException> refusal = transaction.execute(status -> check(signer, mailId, request));
        refusal.ifPresent(e -> {
            throw e;
        });

        Mail mail = transaction.execute(status -> mails.requireSignable(signer, mailId, request.version()));
        Scan read = scans.findByMailIdAndVersion(mailId, request.version()).orElseThrow(ApiException::notFound);
        // La base ne garde pas les nanosecondes : la page et l'historique doivent dire la même heure.
        Instant now = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        ScannedFile signed = ScannedFile.from(List.of(SignaturePage.append(storage.read(read.getStorageKey()),
                new SignaturePage.Content(signer.organizationName(), mail.getReference(), mail.getSubject(),
                        signer.fullName(), signer.jobTitle(), signer.email(), now.atZone(signer.timeZone()), ink,
                        read.getVersion(), read.getSha256(), origin.ip(), origin.userAgent()),
                SignatureLanguage.of(signer.language()))));
        String key = "%s/%s/%s.pdf".formatted(signer.organizationId(), mailId, UUID.randomUUID());
        storage.save(key, signed.content());
        try {
            transaction.executeWithoutResult(status -> {
                Mail current = mails.requireSignable(signer, mailId, request.version());
                if (codes.use(mailId, signer.accountId()) == 0) {
                    throw ApiException.codeExpired();
                }
                int version = current.nextScanVersion();
                scans.save(new Scan(mailId, version, key, signed, signer, now));
                signatures.save(new Signature(mailId, read, version, mails.plannedPosition(current), signer,
                        ink.source(), origin, now));
                mails.signed(current, signer, now);
            });
        } catch (RuntimeException e) {
            storage.delete(key);
            throw e;
        }
    }

    private SignatureInk ink(Caller signer, MailRequest.Signing request) {
        if (request.usesSaved()) {
            return saved.findById(signer.accountId()).map(signature -> SignatureInk.saved(signature.getImage()))
                    .orElseThrow(ApiException::invalidSignature);
        }
        return request.image() == null ? SignatureInk.typed(request.typedName())
                : SignatureInk.drawn(request.image(), request.isImported() ? SignatureInk.Source.IMPORTED : SignatureInk.Source.DRAWN);
    }

    private Optional<ApiException> check(Caller signer, UUID mailId, MailRequest.Signing request) {
        mails.requireSignable(signer, mailId, request.version());
        SignatureCode code = codes.findByMailIdAndAccountId(mailId, signer.accountId()).orElse(null);
        if (code == null || !code.isUsable(Instant.now())) {
            return Optional.of(ApiException.codeExpired());
        }
        return code.accepts(request.code()) ? Optional.empty() : Optional.of(ApiException.wrongCode());
    }
}
