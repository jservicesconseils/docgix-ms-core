package ca.docgix.core;

import ca.docgix.core.caller.Colleague;
import ca.docgix.core.caller.IdentityAccount;
import ca.docgix.core.caller.IdentityClient;
import ca.docgix.core.common.ApiException;
import ca.docgix.core.mail.Mail;
import ca.docgix.core.mail.MailRepository;
import ca.docgix.core.reading.LetterParserTest;
import ca.docgix.core.receipt.ReceiptCode;
import ca.docgix.core.scan.ScannedFileTest;
import com.jayway.jsonpath.JsonPath;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Le parcours d'un courrier, du guichet au service destinataire, et qui a le droit d'y toucher. */
@SpringBootTest
@ActiveProfiles("test")
@AutoConfigureMockMvc
class MailFlowTest {

    private static final ZoneId LOME = ZoneId.of("Africa/Lome");

    @Autowired
    private MockMvc mvc;
    @Autowired
    private MailRepository mails;
    @MockitoBean
    private IdentityClient identity;

    private final Map<String, UUID> accounts = new HashMap<>();
    private final Map<UUID, List<Colleague>> colleagues = new HashMap<>();
    private UUID organization;
    private String today;

    /** Chaque test a sa propre organisation : rien à nettoyer, et l'isolation est mise à l'épreuve au passage. */
    @BeforeEach
    void setUp() {
        organization = UUID.randomUUID();
        today = LocalDate.now(LOME).toString();
        member("agent", "FRONT_DESK", organization);
        member("admin", "ORGANIZATION_ADMIN", organization);
        member("auditor", "AUDITOR", organization);
        member("requester", "REQUESTER", organization);
        member("stranger", "ORGANIZATION_ADMIN", UUID.randomUUID());
    }

    // --- Enregistrement (DFD-56)

    @Test
    void registeredMail_hasAStableReference_andAReceivedMilestone() throws Exception {
        String first = register(mail());
        String second = register(mail());

        assertThat(reference(first)).matches("NVK\\d*-\\d{4}-000001");
        assertThat(reference(second)).endsWith("-000002");
        call("agent", get("/api/v1/mails/{id}", first)).andExpect(status().isOk())
                .andExpect(jsonPath("$.mail.status").value("TO_FORWARD"))
                .andExpect(jsonPath("$.events", hasSize(1)))
                .andExpect(jsonPath("$.events[0].kind").value("RECEIVED"))
                .andExpect(jsonPath("$.movements[0].place").value("Armoire B, bac 12"))
                .andExpect(jsonPath("$.movements[1].place").value("Guichet"));
    }

    @Test
    void receptionDate_canBeEarlier_butNotInTheFuture() throws Exception {
        String id = register(mail().replace(today, "2026-01-05"));
        call("agent", get("/api/v1/mails/{id}", id))
                .andExpect(jsonPath("$.mail.receivedOn").value("2026-01-05"))
                .andExpect(jsonPath("$.mail.registeredAt").isNotEmpty());

        call("agent", post("/api/v1/mails"), mail().replace(today, LocalDate.now(LOME).plusDays(1).toString()))
                .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.code").value("FUTURE_RECEPTION"));
    }

    @Test
    void depositorWithoutContact_isAccepted_whenSaidOnPurpose() throws Exception {
        String noContact = mail().replace("\"depositorPhone\":\"+22890000000\",", "");
        call("agent", post("/api/v1/mails"), noContact).andExpect(status().isBadRequest());
        register(noContact.replace("\"noContact\":false", "\"noContact\":true"));
    }

    @Test
    void sameFormSentTwice_isRegisteredOnce() throws Exception {
        String form = mail();
        assertThat(register(form)).isEqualTo(register(form));
        call("agent", get("/api/v1/mails")).andExpect(jsonPath("$", hasSize(1)));
        String theirs = form.replace(item("agent", "channels", "COUNTER"), item("stranger", "channels", "COUNTER"))
                .replace(item("agent", "originals", "KEPT"), item("stranger", "originals", "KEPT"));
        call("stranger", post("/api/v1/mails"), theirs.replaceAll("\"(requestTypeId|departmentId)\":\"[^\"]*\",", ""))
                .andExpect(status().isConflict());
    }

    @Test
    void agentsRegisteringTogether_neverShareAReference() throws Exception {
        List<Callable<String>> tasks = new ArrayList<>();
        UUID fresh = UUID.randomUUID();
        member("rush", "FRONT_DESK", fresh);
        String bare = mail().replaceAll("\"(requestTypeId|departmentId)\":\"[^\"]*\",", "")
                .replace(item("agent", "channels", "COUNTER"), item("rush", "channels", "COUNTER"))
                .replace(item("agent", "originals", "KEPT"), item("rush", "originals", "KEPT"));
        for (int i = 0; i < 12; i++) {
            String form = bare.replaceFirst("\"id\":\"[^\"]*\"", "\"id\":\"" + UUID.randomUUID() + "\"");
            tasks.add(() -> read(call("rush", post("/api/v1/mails"), form).andExpect(status().isCreated()),
                    "$.mail.reference"));
        }
        try (ExecutorService pool = Executors.newFixedThreadPool(6)) {
            List<String> references = new ArrayList<>();
            for (Future<String> result : pool.invokeAll(tasks)) {
                references.add(result.get());
            }
            assertThat(references).doesNotHaveDuplicates().hasSize(12).anyMatch(r -> r.endsWith("-000012"));
        }
    }

    // --- Droits

    @Test
    void onlyMailAgentsWrite_andAuditorsOnlyRead() throws Exception {
        String id = register(mail());

        call("auditor", get("/api/v1/mails/{id}", id)).andExpect(status().isOk());
        call("auditor", post("/api/v1/mails"), mail()).andExpect(status().isForbidden());
        call("auditor", post("/api/v1/mails/{id}/receipts?language=fr", id)).andExpect(status().isForbidden());
        call("requester", get("/api/v1/mails")).andExpect(status().isForbidden());
        call("agent", post("/api/v1/mailroom/departments"), "{\"name\":\"Urbanisme\",\"active\":true}")
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/mails")).andExpect(status().isUnauthorized());
    }

    @Test
    void anotherOrganization_seesNothing() throws Exception {
        String id = register(mail());
        scan(id, "agent", ScannedFileTest.pdf(1, null)).andExpect(status().isCreated());

        call("stranger", get("/api/v1/mails")).andExpect(jsonPath("$", hasSize(0)));
        call("stranger", get("/api/v1/mails/{id}", id)).andExpect(status().isNotFound());
        call("stranger", get("/api/v1/mails/{id}/scans/1", id)).andExpect(status().isNotFound());
        call("stranger", post("/api/v1/mails/{id}/receipts?language=fr", id)).andExpect(status().isNotFound());
        scan(id, "stranger", ScannedFileTest.pdf(1, null)).andExpect(status().isNotFound());
        // Ni utiliser les services d'une autre organisation.
        call("stranger", get("/api/v1/mailroom")).andExpect(status().isOk());
        call("stranger", post("/api/v1/mails"), mail()).andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("INACTIVE_CHOICE"));
    }

    @Test
    void refusalFromTheAccountService_isPassedOn() throws Exception {
        when(identity.account("agent")).thenThrow(ApiException.identityUnavailable());
        call("agent", get("/api/v1/mails")).andExpect(status().isServiceUnavailable());
        when(identity.account("admin")).thenReturn(new IdentityAccount(UUID.randomUUID(), "ORGANIZATION_ADMIN", "A",
                false, true, new IdentityAccount.Organization(organization, "Mairie", "TG", "fr", "Africa/Lome")));
        call("admin", get("/api/v1/mails")).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MFA_REQUIRED"));
    }

    // --- Services et types de demande

    @Test
    void adminManagesTheLists_andARetiredChoiceStaysOnOldMail() throws Exception {
        String department = read(call("admin", post("/api/v1/mailroom/departments"),
                "{\"name\":\" Urbanisme \",\"active\":true}").andExpect(status().isCreated()), "$.id");
        call("admin", post("/api/v1/mailroom/departments"), "{\"name\":\"URBANISME\",\"active\":true}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("NAME_ALREADY_USED"));
        String form = mail().replaceFirst("\"departmentId\":\"[^\"]*\"", "\"departmentId\":\"" + department + "\"");
        String id = register(form);

        call("admin", put("/api/v1/mailroom/departments/{id}", department), "{\"name\":\"Urbanisme\",\"active\":false}")
                .andExpect(status().isOk());

        call("agent", get("/api/v1/mails/{id}", id)).andExpect(jsonPath("$.mail.department.name").value("Urbanisme"));
        call("agent", post("/api/v1/mails"), form.replaceFirst("\"id\":\"[^\"]*\"", "\"id\":\"" + UUID.randomUUID() + "\""))
                .andExpect(status().isUnprocessableContent());
        call("stranger", put("/api/v1/mailroom/departments/{id}", department), "{\"name\":\"X\",\"active\":true}")
                .andExpect(status().isNotFound());
    }

    @Test
    void everyList_hasItsOwnWords_andKeepsAtLeastOneChoice() throws Exception {
        String courier = read(call("admin", post("/api/v1/mailroom/lists/CHANNELS"),
                "{\"name\":\"Coursier\",\"kind\":\"POST\",\"active\":true}").andExpect(status().isCreated()), "$.id");
        String id = register(mail().replace(item("agent", "channels", "COUNTER"), courier));
        call("admin", delete("/api/v1/mailroom/lists/CHANNELS/{id}", courier)).andExpect(status().isNoContent());
        // Le courrier garde le mot choisi, même si le choix n'existe plus.
        call("agent", get("/api/v1/mails/{id}", id)).andExpect(jsonPath("$.channelName").value("Coursier"))
                .andExpect(jsonPath("$.mail.channel").value("POST"));

        call("admin", post("/api/v1/mailroom/lists/PLACES"), "{\"name\":\"Armoire B\",\"active\":true}")
                .andExpect(status().isCreated());
        call("admin", post("/api/v1/mailroom/lists/ORIGINALS"), "{\"name\":\"X\",\"kind\":\"POST\",\"active\":true}")
                .andExpect(status().isUnprocessableContent());
        call("agent", post("/api/v1/mailroom/lists/PLACES"), "{\"name\":\"Y\",\"active\":true}")
                .andExpect(status().isForbidden());

        for (String kind : List.of("KEPT", "RETURNED")) {
            call("admin", delete("/api/v1/mailroom/lists/ORIGINALS/{id}", item("agent", "originals", kind)))
                    .andExpect(status().isNoContent());
        }
        String last = item("agent", "originals", "NONE");
        call("admin", delete("/api/v1/mailroom/lists/ORIGINALS/{id}", last)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("LAST_CHOICE"));
        call("admin", put("/api/v1/mailroom/lists/ORIGINALS/{id}", last), "{\"name\":\"Non\",\"kind\":\"NONE\",\"active\":false}")
                .andExpect(status().isConflict());
    }

    @Test
    void usedDepartment_isKept_andAnUnusedOneIsDeleted() throws Exception {
        String used = choice("departments", 0);
        String unused = choice("departments", 1);
        register(mail());
        call("admin", delete("/api/v1/mailroom/departments/{id}", used)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("IN_USE"));
        call("admin", put("/api/v1/mailroom/departments/{id}/members", unused), json(accounts.get("agent")))
                .andExpect(status().isNoContent());
        call("stranger", delete("/api/v1/mailroom/departments/{id}", unused)).andExpect(status().isNotFound());
        call("admin", delete("/api/v1/mailroom/departments/{id}", unused)).andExpect(status().isNoContent());
        call("admin", delete("/api/v1/mailroom/request-types/{id}", choice("requestTypes", 1)))
                .andExpect(status().isNoContent());
    }

    // --- Personnes et notifications (DFD-24)

    @Test
    void mailForAService_isAnnouncedToAllItsPeople_untilOneTakesIt() throws Exception {
        String department = choice("departments", 0);
        member("yao", "REQUESTER", organization);
        member("afi", "APPROVER", organization);
        call("admin", put("/api/v1/mailroom/departments/{id}/members", department),
                json(accounts.get("yao"), accounts.get("afi"))).andExpect(status().isNoContent());

        String waiting = register(mail());
        call("yao", get("/api/v1/mails/{id}", waiting)).andExpect(status().isNotFound());
        String id = register(mail().replace("\"forward\":false", "\"forward\":true"));

        for (String person : List.of("yao", "afi")) {
            call(person, get("/api/v1/notifications")).andExpect(jsonPath("$.unread").value(1))
                    .andExpect(jsonPath("$.items[0].mailId").value(id))
                    .andExpect(jsonPath("$.items[0].personal").value(false));
            call(person, get("/api/v1/mails/inbox")).andExpect(jsonPath("$.mails", hasSize(1)));
        }
        call("requester", get("/api/v1/notifications")).andExpect(jsonPath("$.unread").value(0));
        call("requester", get("/api/v1/mails/{id}", id)).andExpect(status().isNotFound());
        call("requester", put("/api/v1/mails/{id}/assignee", id), "{\"accountId\":\"%s\"}".formatted(accounts.get("requester")))
                .andExpect(status().isNotFound());

        call("yao", put("/api/v1/mails/{id}/assignee", id), "{\"accountId\":\"%s\"}".formatted(accounts.get("yao")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.mail.assignee.name").value("yao"))
                .andExpect(jsonPath("$.events[0].kind").value("ASSIGNED"));
        call("afi", get("/api/v1/notifications")).andExpect(jsonPath("$.unread").value(0));
        call("afi", get("/api/v1/mails/inbox")).andExpect(jsonPath("$.mails", hasSize(0)));
        call("afi", get("/api/v1/mails/{id}", id)).andExpect(status().isNotFound());
        call("afi", get("/api/v1/mails")).andExpect(status().isForbidden());

        call("yao", put("/api/v1/mails/{id}/assignee", id), "{\"accountId\":\"%s\"}".formatted(accounts.get("afi")))
                .andExpect(status().isOk());
        call("afi", get("/api/v1/notifications")).andExpect(jsonPath("$.items[0].personal").value(true));
        call("afi", put("/api/v1/notifications/read?mailId={id}", id)).andExpect(status().isNoContent());
        call("afi", get("/api/v1/notifications")).andExpect(jsonPath("$.unread").value(0))
                .andExpect(jsonPath("$.items", hasSize(1)));
    }

    @Test
    void personChosenAtTheDesk_mustBelongToTheService() throws Exception {
        member("yao", "REQUESTER", organization);
        String form = mail().replace("\"forward\":false", "\"forward\":true").replaceFirst("\\{", "{\"assigneeId\":\"%s\",".formatted(accounts.get("yao")));
        call("agent", post("/api/v1/mails"), form).andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("NOT_A_MEMBER"));

        call("admin", put("/api/v1/mailroom/people/{id}/departments", accounts.get("yao")),
                "[\"%s\"]".formatted(choice("departments", 0))).andExpect(status().isNoContent());
        call("admin", put("/api/v1/mailroom/people/{id}/departments", accounts.get("stranger")), "[]")
                .andExpect(status().isNotFound());
        String id = register(form);
        call("yao", get("/api/v1/notifications")).andExpect(jsonPath("$.items[0].mailId").value(id))
                .andExpect(jsonPath("$.items[0].personal").value(true));
    }

    // --- Numériser d'abord

    @Test
    void scannedLetter_fillsTheForm_andBecomesTheFirstCopy() throws Exception {
        byte[] letter = LetterParserTest.letter(LetterParserTest.LETTER);
        ResultActions draft = perform("agent", multipart("/api/v1/mails/drafts")
                .file(new MockMultipartFile("files", "lettre.pdf", null, letter))).andExpect(status().isCreated())
                .andExpect(jsonPath("$.suggestion.readable").value(true))
                .andExpect(jsonPath("$.suggestion.depositorName").value("Afi Mensah"))
                .andExpect(jsonPath("$.suggestion.depositorPhone").value("+22890123456"));
        String form = mail().replaceFirst("\\{", "{\"draftId\":\"%s\",".formatted(read(draft, "$.id")));

        String id = register(form);
        call("agent", get("/api/v1/mails/{id}", id)).andExpect(jsonPath("$.mail.scanVersion").value(1));
        assertThat(call("agent", get("/api/v1/mails/{id}/scans/1", id)).andReturn().getResponse()
                .getContentAsByteArray()).isEqualTo(letter);
        // Un document ne sert qu'à un courrier.
        call("agent", post("/api/v1/mails"), form.replaceFirst("\"id\":\"[^\"]*\"", "\"id\":\"" + UUID.randomUUID() + "\""))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("DRAFT_EXPIRED"));
    }

    // --- Classement et transmission (DFD-59)

    @Test
    void unclassifiedMail_isClassified_thenCorrectedWithAReason_thenForwarded() throws Exception {
        String form = mail();
        String id = register(form.replaceAll("\"(requestTypeId|departmentId)\":\"[^\"]*\",", ""));
        String reference = reference(id);
        String classification = "{\"requestTypeId\":\"%s\",\"departmentId\":\"%s\"".formatted(
                choice("requestTypes", 0), choice("departments", 0));
        String forwarding = "{\"departmentId\":\"%s\",\"dueOn\":\"%s\",\"instruction\":\"Vérifier les dates\"}"
                .formatted(choice("departments", 1), LocalDate.now(LOME).plusDays(10));

        call("agent", post("/api/v1/mails/{id}/forwardings", id), forwarding).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("NOT_CLASSIFIED"));
        call("agent", put("/api/v1/mails/{id}/classification", id), classification + "}").andExpect(status().isOk())
                .andExpect(jsonPath("$.mail.status").value("TO_FORWARD"));
        call("agent", put("/api/v1/mails/{id}/classification", id), classification + "}")
                .andExpect(jsonPath("$.code").value("REASON_REQUIRED"));
        call("agent", put("/api/v1/mails/{id}/classification", id), classification + ",\"reason\":\"Erreur\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.events[0].note").value("Erreur"));

        call("agent", post("/api/v1/mails/{id}/forwardings", id), forwarding).andExpect(status().isOk())
                .andExpect(jsonPath("$.mail.status").value("FORWARDED"))
                .andExpect(jsonPath("$.mail.reference").value(reference))
                .andExpect(jsonPath("$.events[0].kind").value("FORWARDED"))
                .andExpect(jsonPath("$.events[0].by").value("agent"))
                .andExpect(jsonPath("$.events[0].department").value(name("departments", 1)))
                .andExpect(jsonPath("$.events[0].note").value("Vérifier les dates"));
        call("agent", put("/api/v1/mails/{id}/classification", id), classification + ",\"reason\":\"Erreur\"}")
                .andExpect(jsonPath("$.code").value("ALREADY_FORWARDED"));
        call("agent", post("/api/v1/mails/{id}/forwardings", id), forwarding.replaceAll("\\d{4}-\\d\\d-\\d\\d", "2020-01-01"))
                .andExpect(jsonPath("$.code").value("PAST_DUE_DATE"));
    }

    @Test
    void duplicate_leavesTheQueue_butKeepsItsProofs() throws Exception {
        String original = register(mail());
        String copy = register(mail());
        String link = "{\"originalReference\":\"%s\",\"reason\":\"Déposé deux fois\"}";

        call("agent", put("/api/v1/mails/{id}/duplicate", copy), link.formatted(reference(copy)))
                .andExpect(jsonPath("$.code").value("INVALID_DUPLICATE"));
        call("agent", put("/api/v1/mails/{id}/duplicate", copy), link.formatted(reference(original).toLowerCase()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mail.status").value("DUPLICATE"))
                .andExpect(jsonPath("$.duplicateOf").value(reference(original)))
                .andExpect(jsonPath("$.movements", hasSize(2)));
        // Pas de chaîne de doublons.
        String third = register(mail());
        call("agent", put("/api/v1/mails/{id}/duplicate", original), link.formatted(reference(third)))
                .andExpect(jsonPath("$.code").value("INVALID_DUPLICATE"));
        call("agent", put("/api/v1/mails/{id}/duplicate", third), link.formatted(reference(copy)))
                .andExpect(jsonPath("$.code").value("INVALID_DUPLICATE"));
        call("agent", delete("/api/v1/mails/{id}/duplicate", copy))
                .andExpect(jsonPath("$.mail.status").value("TO_FORWARD"));
    }

    // --- Reçu (DFD-58)

    @Test
    void eachReceipt_hasANewCode_storedOnlyAsAHash() throws Exception {
        String id = register(mail());
        ReceiptCode first = printReceipt(id);
        assertThat(first.matches(stored(id).getReceiptCodeHash())).isTrue();
        ReceiptCode second = printReceipt(id);

        assertThat(second).isNotEqualTo(first);
        assertThat(first.matches(stored(id).getReceiptCodeHash())).isFalse();
        assertThat(second.matches(stored(id).getReceiptCodeHash())).isTrue();
        call("agent", get("/api/v1/mails/{id}", id)).andExpect(jsonPath("$.receiptCount").value(2))
                .andExpect(jsonPath("$.events", hasSize(3)))
                .andExpect(jsonPath("$..receiptCodeHash").doesNotExist());
    }

    // --- Numérisation (DFD-57)

    @Test
    void replacedScan_keepsTheOldVersion() throws Exception {
        String id = register(mail());
        byte[] blurred = ScannedFileTest.pdf(1, null);
        scan(id, "agent", blurred).andExpect(status().isCreated()).andExpect(jsonPath("$.mail.scanVersion").value(1));
        scan(id, "agent", ScannedFileTest.jpeg(300, 500), ScannedFileTest.jpeg(300, 500))
                .andExpect(jsonPath("$.mail.scanVersion").value(2))
                .andExpect(jsonPath("$.scans[0].pageCount").value(2))
                .andExpect(jsonPath("$.scans[1].version").value(1));

        assertThat(call("auditor", get("/api/v1/mails/{id}/scans/1", id)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray()).isEqualTo(blurred);
        scan(id, "agent", "MZ".getBytes(StandardCharsets.UTF_8)).andExpect(status().isUnprocessableContent());
        call("agent", get("/api/v1/mails/{id}/scans/3", id)).andExpect(status().isNotFound());
    }

    @Test
    void mailThatMustNotBeScanned_isWaived_andTheOriginalIsTracked() throws Exception {
        String id = register(mail());
        call("agent", put("/api/v1/mails/{id}/scan-requirement", id), "{\"required\":false}")
                .andExpect(jsonPath("$.mail.scanRequired").value(false))
                .andExpect(jsonPath("$.events[0].kind").value("SCAN_WAIVED"));
        call("agent", post("/api/v1/mails/{id}/movements", id), "{\"movementId\":\"%s\",\"place\":\"Yao Mensah\"}".formatted(item("agent", "movements", "HANDED_OVER")))
                .andExpect(jsonPath("$.movements[0].kindName").value("Transmis"))
                .andExpect(jsonPath("$.movements[0].place").value("Yao Mensah"))
                .andExpect(jsonPath("$.movements[0].by").value("agent"));
        call("agent", post("/api/v1/mails/{id}/movements", id), "{\"movementId\":\"%s\",\"place\":\"X\"}".formatted(item("agent", "channels", "POST")))
                .andExpect(status().isUnprocessableContent());
    }

    // ---

    private void member(String token, String role, UUID organizationId) {
        UUID id = accounts.computeIfAbsent(token, name -> UUID.randomUUID());
        when(identity.account(token)).thenReturn(new IdentityAccount(id, role, token, false, false,
                new IdentityAccount.Organization(organizationId, "Mairie de Novikopé", "TG", "fr", "Africa/Lome")));
        colleagues.computeIfAbsent(organizationId, any -> new ArrayList<>())
                .add(new Colleague(id, token, "Agent", "ACTIVE"));
        when(identity.directory(token)).thenReturn(colleagues.get(organizationId));
    }

    private String mail() throws Exception {
        return """
                {"id":"%s","channelId":"%s","requestTypeId":"%s","departmentId":"%s","subject":"Place du marché",
                 "receivedOn":"%s","depositorName":"Afi Mensah","depositorPhone":"+22890000000","noContact":false,"forward":false,
                 "itemCount":3,"originalsId":"%s","storagePlace":"Armoire B, bac 12"}""".formatted(UUID.randomUUID(),
                item("agent", "channels", "COUNTER"), choice("requestTypes", 0), choice("departments", 0), today,
                item("agent", "originals", "KEPT"));
    }

    private String choice(String list, int index) throws Exception {
        return read(call("agent", get("/api/v1/mailroom")), "$.%s[%d].id".formatted(list, index));
    }

    private String item(String token, String list, String kind) throws Exception {
        List<String> found = JsonPath.read(call(token, get("/api/v1/mailroom")).andReturn().getResponse()
                .getContentAsString(StandardCharsets.UTF_8), "$.%s[?(@.kind=='%s')].id".formatted(list, kind));
        return found.getFirst();
    }

    private String name(String list, int index) throws Exception {
        return read(call("agent", get("/api/v1/mailroom")), "$.%s[%d].name".formatted(list, index));
    }

    private static String json(UUID... ids) {
        return Stream.of(ids).map(id -> "\"" + id + "\"").collect(Collectors.joining(",", "[", "]"));
    }

    private String register(String form) throws Exception {
        return read(call("agent", post("/api/v1/mails"), form).andExpect(status().isCreated()), "$.mail.id");
    }

    private Mail stored(String id) {
        return mails.findById(UUID.fromString(id)).orElseThrow();
    }

    private String reference(String id) {
        return stored(id).getReference();
    }

    private ReceiptCode printReceipt(String id) throws Exception {
        byte[] pdf = call("agent", post("/api/v1/mails/{id}/receipts?language=fr", id)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray();
        try (PDDocument document = Loader.loadPDF(pdf)) {
            Matcher code = Pattern.compile("\\b[2-9A-Z]{4}-[2-9A-Z]{4}\\b")
                    .matcher(new PDFTextStripper().getText(document));
            assertThat(code.find()).isTrue();
            return new ReceiptCode(code.group());
        }
    }

    private ResultActions scan(String id, String token, byte[]... parts) throws Exception {
        var request = multipart("/api/v1/mails/{id}/scans", id);
        for (byte[] part : parts) {
            request.file(new MockMultipartFile("files", "page", null, part));
        }
        return perform(token, request);
    }

    private ResultActions call(String token, MockHttpServletRequestBuilder request, String json) throws Exception {
        return perform(token, request.contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private ResultActions call(String token, MockHttpServletRequestBuilder request) throws Exception {
        return perform(token, request);
    }

    private ResultActions perform(String token, AbstractMockHttpServletRequestBuilder<?> request) throws Exception {
        return mvc.perform(request.with(jwt().jwt(jwt -> jwt.tokenValue(token).subject(token))));
    }

    private static String read(ResultActions result, String path) throws Exception {
        return JsonPath.read(result.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8), path);
    }
}
