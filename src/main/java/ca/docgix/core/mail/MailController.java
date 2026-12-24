package ca.docgix.core.mail;

import ca.docgix.core.caller.Caller;
import ca.docgix.core.caller.CurrentCaller;
import ca.docgix.core.caller.Permission;
import ca.docgix.core.depositor.DepositorService;
import ca.docgix.core.receipt.ReceiptLanguage;
import ca.docgix.core.setup.MailroomSetup;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Le registre du courrier d'une organisation. Réservé à ses membres ; le portail public aura sa propre API (DFD-62). */
@RestController
@RequestMapping("/api/v1/mails")
public class MailController {

    private final MailService mails;
    private final ScanService scans;
    private final SignatureService signatures;
    private final MailroomSetup mailroom;
    private final DepositorService depositors;
    private final CurrentCaller current;

    public MailController(MailService mails, ScanService scans, SignatureService signatures,
                          MailroomSetup mailroom, DepositorService depositors, CurrentCaller current) {
        this.mails = mails;
        this.scans = scans;
        this.signatures = signatures;
        this.mailroom = mailroom;
        this.depositors = depositors;
        this.current = current;
    }

    @GetMapping
    public List<MailResponse> list(@AuthenticationPrincipal Jwt jwt) {
        return mails.list(current.reader(jwt));
    }

    @GetMapping("/{id}")
    public MailResponse.Details get(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return mails.details(current.member(jwt), id);
    }

    /** Ouvert à tous les membres : les courriers adressés à l'appelant ou à ses services. */
    @GetMapping("/inbox")
    public MailResponse.Inbox inbox(@AuthenticationPrincipal Jwt jwt) {
        return mails.inbox(current.member(jwt));
    }

    /** Prendre un courrier du service, ou le confier à un collègue du même service. */
    @PutMapping("/{id}/assignee")
    public MailResponse.Details assign(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
                                       @Valid @RequestBody MailRequest.Assignment request) {
        return mails.assign(current.withAny(jwt, Permission.INBOX_ASSIGN, Permission.REGISTRY_FORWARD),
                id, request.accountId());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public MailResponse.Details register(@AuthenticationPrincipal Jwt jwt,
                                         @Valid @RequestBody MailRequest.Registration request) {
        Caller agent = current.withAny(jwt, Permission.FRONT_DESK_REGISTER);
        mailroom.ensureReady(agent);
        return mails.register(agent, request, depositors.resolve(agent, request.depositorName(),
                request.depositorOrganization(), request.depositorOrganizationId(), request.depositorAccountId()));
    }

    /** Inviter l'organisation du déposant à s'inscrire sur DocGix, quand elle n'y est pas. */
    @PostMapping("/{id}/depositor-invitation")
    public MailResponse.Details invite(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
                                       @Valid @RequestBody MailRequest.Invitation request) {
        Caller agent = current.withAny(jwt, Permission.FRONT_DESK_REGISTER);
        String organization = mails.organizationToInvite(agent, id);
        return mails.invited(agent, id, depositors.invite(agent, organization, request.email()));
    }

    @PutMapping("/{id}/classification")
    public MailResponse.Details classify(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
                                         @Valid @RequestBody MailRequest.Classification request) {
        return mails.classify(current.withAny(jwt, Permission.REGISTRY_CLASSIFY), id, request);
    }

    /** Placer un document dans une étape de travail de l'organisation, ou l'en sortir. */
    @PutMapping("/{id}/step")
    public MailResponse.Details place(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
                                      @RequestBody MailRequest.Placement request) {
        return mails.place(current.withAny(jwt, Permission.INBOX_COMPLETE, Permission.REGISTRY_FORWARD),
                id, request.stepId());
    }

    /** Fini : le document passe à l'étape suivante de son circuit, ou il est traité. */
    @PutMapping("/{id}/completion")
    public MailResponse.Details complete(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
                                         @Valid @RequestBody MailRequest.Completion request) {
        return mails.complete(current.withAny(jwt, Permission.INBOX_COMPLETE, Permission.REGISTRY_FORWARD),
                id, request.note());
    }

    /** Un agent du guichet, ou la personne qui a le document quand il ne suit pas de circuit. */
    @PostMapping("/{id}/forwardings")
    public MailResponse.Details forward(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
                                        @Valid @RequestBody MailRequest.Forwarding request) {
        return mails.forward(current.withAny(jwt, Permission.INBOX_FORWARD, Permission.REGISTRY_FORWARD),
                id, request);
    }

    /** Envoie au signataire, par courriel, le code qui confirme son identité. */
    @PostMapping("/{id}/signature-code")
    public MailResponse.CodeSent sendSignatureCode(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
                                                   @Valid @RequestBody MailRequest.SignatureCodeRequest request) {
        return signatures.sendCode(current.withAny(jwt, Permission.INBOX_SIGN), id, request.version());
    }

    /** Signe la version lue. Le document signé devient une nouvelle version et passe à l'étape suivante. */
    @PostMapping("/{id}/signatures")
    @ResponseStatus(HttpStatus.CREATED)
    public MailResponse.Details sign(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
                                     @Valid @RequestBody MailRequest.Signing request, HttpServletRequest http) {
        Caller signer = current.withAny(jwt, Permission.INBOX_SIGN);
        signatures.sign(signer, id, request,
                new Signature.Origin(http.getRemoteAddr(), http.getHeader(HttpHeaders.USER_AGENT)));
        return mails.details(signer, id);
    }

    /** Le document revient au guichet, avec le motif. */
    @PostMapping("/{id}/signature-refusal")
    public MailResponse.Details refuseSignature(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
                                                @Valid @RequestBody MailRequest.Refusal request) {
        return mails.refuseSignature(current.withAny(jwt, Permission.INBOX_SIGN), id, request.reason());
    }

    @PutMapping("/{id}/duplicate")
    public MailResponse.Details linkDuplicate(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
                                              @Valid @RequestBody MailRequest.Duplicate request) {
        return mails.linkDuplicate(current.withAny(jwt, Permission.REGISTRY_CLASSIFY), id, request);
    }

    @DeleteMapping("/{id}/duplicate")
    public MailResponse.Details unlinkDuplicate(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return mails.unlinkDuplicate(current.withAny(jwt, Permission.REGISTRY_CLASSIFY), id);
    }

    @PostMapping("/{id}/movements")
    public MailResponse.Details move(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
                                     @Valid @RequestBody MailRequest.Move request) {
        return mails.move(current.withAny(jwt, Permission.REGISTRY_MOVE), id, request);
    }

    /** Un PDF à imprimer. Le code secret n'existe que dans cette réponse. */
    @PostMapping("/{id}/receipts")
    public ResponseEntity<byte[]> issueReceipt(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
                                               @RequestParam ReceiptLanguage language) {
        return pdf(mails.issueReceipt(current.withAny(jwt, Permission.FRONT_DESK_RECEIPT), id, language));
    }

    @PutMapping("/{id}/scan-requirement")
    public MailResponse.Details requireScan(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
                                            @Valid @RequestBody MailRequest.ScanRequirement request) {
        return mails.requireScan(current.withAny(jwt, Permission.SCAN_ADD), id, request.required());
    }

    /** Numériser d'abord : garde le document et propose ce qui y est lu. {@code draftId} l'attache ensuite au courrier. */
    @PostMapping(path = "/drafts", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public MailResponse.Draft addDraft(@AuthenticationPrincipal Jwt jwt, @RequestParam List<MultipartFile> files)
            throws IOException {
        Caller agent = current.withAny(jwt, Permission.FRONT_DESK_REGISTER);
        mailroom.ensureReady(agent);
        return scans.addDraft(agent, contents(files));
    }

    /** Un PDF, ou plusieurs photos JPEG dans l'ordre des pages. */
    @PostMapping(path = "/{id}/scans", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public MailResponse.Details addScan(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
                                        @RequestParam List<MultipartFile> files) throws IOException {
        Caller agent = current.withAny(jwt, Permission.SCAN_ADD);
        scans.add(agent, id, contents(files));
        return mails.details(agent, id);
    }

    @GetMapping("/{id}/scans/{version}")
    public ResponseEntity<byte[]> scan(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
                                       @PathVariable int version) {
        Caller caller = current.member(jwt);
        // Refuse un courrier qui n'est pas adressé à l'appelant.
        mails.requireVisible(caller, id);
        return pdf(scans.content(caller, id, version));
    }

    private static List<byte[]> contents(List<MultipartFile> files) throws IOException {
        List<byte[]> parts = new ArrayList<>();
        for (MultipartFile file : files) {
            parts.add(file.getBytes());
        }
        return parts;
    }

    private static ResponseEntity<byte[]> pdf(byte[] content) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF).cacheControl(CacheControl.noStore())
                .body(content);
    }
}
