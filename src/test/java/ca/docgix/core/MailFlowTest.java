package ca.docgix.core;

import ca.docgix.core.caller.Colleague;
import ca.docgix.core.caller.IdentityAccount;
import ca.docgix.core.caller.IdentityClient;
import ca.docgix.core.common.ApiException;
import ca.docgix.core.common.WorkDays;
import ca.docgix.core.email.Mailer;
import ca.docgix.core.mail.Mail;
import ca.docgix.core.mail.MailRepository;
import ca.docgix.core.mail.MailStatus;
import ca.docgix.core.reading.LetterParserTest;
import ca.docgix.core.receipt.ReceiptCode;
import ca.docgix.core.scan.ScannedFile;
import ca.docgix.core.scan.ScannedFileTest;
import com.jayway.jsonpath.JsonPath;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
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

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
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
    @MockitoBean
    private Mailer mailer;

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

    // --- Statistiques

    @Test
    void statistics_followTheRightsOfTheCaller_andStayInTheOrganization() throws Exception {
        member("viewer", "statistics.read", organization);
        member("manager", "statistics.read,statistics.people", organization);
        member("neighbour", "statistics.read", UUID.randomUUID());
        String id = register(mail().replace("\"forward\":false", "\"forward\":true"));

        call("viewer", get("/api/v1/statistics").param("from", today)).andExpect(status().isOk())
                .andExpect(jsonPath("$.totals.received").value(1))
                .andExpect(jsonPath("$.totals.open").value(1))
                .andExpect(jsonPath("$.types[0].name").value(name("requestTypes", 0)))
                .andExpect(jsonPath("$.departments[?(@.open==1)].id")
                        .value(choice("departments", 0)))
                .andExpect(jsonPath("$.people").isEmpty());
        call("manager", get("/api/v1/statistics").param("from", today)).andExpect(jsonPath("$.people").isArray());
        call("neighbour", get("/api/v1/statistics").param("from", today))
                .andExpect(jsonPath("$.totals.received").value(0));

        call("agent", get("/api/v1/statistics").param("from", today)).andExpect(status().isForbidden());
        call("viewer", get("/api/v1/statistics").param("from", "2026-02-01").param("to", "2026-01-01"))
                .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.code").value("INVALID_PERIOD"));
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
        when(identity.account("admin")).thenReturn(new IdentityAccount(UUID.randomUUID(), rights("ORGANIZATION_ADMIN"), "a@novikope.tg",
                "A", null, false, true, new IdentityAccount.Organization(organization, "Mairie", "TG", "fr", "Africa/Lome")));
        call("admin", get("/api/v1/mails")).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MFA_REQUIRED"));
    }

    /** Chaque action demande son propre droit : en avoir un voisin ne suffit pas. */
    @Test
    void eachAction_needsItsOwnRight() throws Exception {
        String id = register(mail());
        member("reader", "registry.read", organization);
        member("scanner", "scan.add", organization);
        member("registrar", "front-desk.register", organization);
        member("settings", "settings.manage", organization);
        member("staff", "users.read,users.update", organization);
        String move = "{\"movementId\":\"%s\",\"place\":\"Bac 3\"}".formatted(item("agent", "movements", "STORED"));
        String required = "{\"required\":true}";
        String forwarding = """
                {"departmentId":"%s","assigneeId":null,"dueOn":"%s","instruction":null}"""
                .formatted(choice("departments", 0), today);

        for (String token : List.of("reader", "scanner", "registrar")) {
            call(token, get("/api/v1/mails/{id}", id)).andExpect(status().isOk());
            call(token, post("/api/v1/mails/{id}/movements", id), move).andExpect(status().isForbidden());
            call(token, post("/api/v1/mails/{id}/forwardings", id), forwarding).andExpect(status().isForbidden());
            call(token, post("/api/v1/mails/{id}/receipts?language=fr", id)).andExpect(status().isForbidden());
        }
        call("reader", put("/api/v1/mails/{id}/scan-requirement", id), required).andExpect(status().isForbidden());
        call("scanner", put("/api/v1/mails/{id}/scan-requirement", id), required).andExpect(status().isOk());

        call("settings", get("/api/v1/mails")).andExpect(status().isForbidden());
        call("settings", get("/api/v1/mails/{id}", id)).andExpect(status().isNotFound());
        call("settings", post("/api/v1/mailroom/departments"), "{\"name\":\"Archives\",\"active\":true}")
                .andExpect(status().isCreated());
        call("staff", get("/api/v1/mailroom")).andExpect(status().isOk());
        call("staff", post("/api/v1/mailroom/departments"), "{\"name\":\"Autre\",\"active\":true}")
                .andExpect(status().isForbidden());
        call("staff", put("/api/v1/mailroom/people/{id}/departments", accounts.get("reader")),
                "[\"%s\"]".formatted(choice("departments", 0))).andExpect(status().isNoContent());
    }

    /** Un auditeur à qui l'on confie un document le voit, mais n'y change rien. */
    @Test
    void addresseeWithoutTheRight_seesTheDocumentOnly() throws Exception {
        String id = register(mail());
        String department = choice("departments", 0);
        call("admin", put("/api/v1/mailroom/people/{id}/departments", accounts.get("auditor")),
                "[\"%s\"]".formatted(department)).andExpect(status().isNoContent());
        call("agent", post("/api/v1/mails/{id}/forwardings", id), """
                {"departmentId":"%s","assigneeId":"%s","dueOn":"%s","instruction":null}"""
                .formatted(department, accounts.get("auditor"), today)).andExpect(status().isOk());

        call("auditor", get("/api/v1/mails/inbox")).andExpect(jsonPath("$.mails", hasSize(1)));
        call("auditor", put("/api/v1/mails/{id}/completion", id), "{\"note\":null}").andExpect(status().isForbidden());
        call("auditor", put("/api/v1/mails/{id}/assignee", id),
                "{\"accountId\":\"%s\"}".formatted(accounts.get("auditor"))).andExpect(status().isForbidden());
        call("agent", put("/api/v1/mails/{id}/completion", id), "{\"note\":null}").andExpect(status().isOk());
    }

    // --- Un déposant venu d'une autre organisation

    @Test
    void depositorOfARegisteredOrganization_isReadFromItsDirectory() throws Exception {
        UUID transit = UUID.randomUUID();
        UUID mawuli = UUID.randomUUID();
        when(identity.searchOrganizations("agent", "tran")).thenReturn(List.of(
                new IdentityClient.OrganizationMatch(transit, "Transit Atlantique", "Lomé", "TG", true)));
        when(identity.organization("agent", transit)).thenReturn(
                new IdentityClient.OrganizationMatch(transit, "Transit Atlantique", "Lomé", "TG", true));
        when(identity.person("agent", transit, mawuli)).thenReturn(
                new IdentityClient.PersonMatch(mawuli, "Mawuli Senou", "Gérant"));
        String search = "/api/v1/depositors/organizations";
        call("agent", get(search).param("query", "tran")).andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(transit.toString()));
        call("requester", get(search).param("query", "tran")).andExpect(status().isForbidden());
        call("requester", get(search + "/{id}/people", transit).param("query", "maw")).andExpect(status().isForbidden());

        // Les noms envoyés par l'interface ne comptent pas.
        String id = register(from("\"depositorOrganizationId\":\"" + transit + "\",\"depositorOrganization\":\"Autre\","
                + "\"depositorAccountId\":\"" + mawuli + "\""));
        call("agent", get("/api/v1/mails/{id}", id))
                .andExpect(jsonPath("$.mail.depositorName").value("Mawuli Senou"))
                .andExpect(jsonPath("$.mail.depositorOrganization.name").value("Transit Atlantique"))
                .andExpect(jsonPath("$.depositorInvitation").isEmpty());
        call("agent", post("/api/v1/mails/{id}/depositor-invitation", id), "{\"email\":\"a@transit.test\"}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("NOT_INVITABLE"));

        // Quelqu'un sans compte, comme un coursier : son nom est saisi.
        String courier = register(from("\"depositorOrganizationId\":\"" + transit + "\""));
        call("agent", get("/api/v1/mails/{id}", courier)).andExpect(jsonPath("$.mail.depositorName").value("Afi Mensah"));
        call("agent", get("/api/v1/mails/{id}", register(mail())))
                .andExpect(jsonPath("$.mail.depositorOrganization").isEmpty());
    }

    @Test
    void unknownOrganization_isTyped_thenInvitedOnce() throws Exception {
        String id = register(from("\"depositorOrganization\":\" ONG  Eau & Vie \""));
        call("agent", get("/api/v1/mails/{id}", id))
                .andExpect(jsonPath("$.mail.depositorOrganization.name").value("ONG Eau & Vie"))
                .andExpect(jsonPath("$.mail.depositorOrganization.id").isEmpty());
        String invite = "/api/v1/mails/{id}/depositor-invitation";
        String email = "{\"email\":\"Contact@eauvie.test\"}";
        call("requester", post(invite, id), email).andExpect(status().isForbidden());
        call("stranger", post(invite, id), email).andExpect(status().isNotFound());
        call("agent", post(invite, id), "{\"email\":\"eauvie\"}").andExpect(status().isBadRequest());

        // Le courriel ne part pas : rien n'est noté, et on peut recommencer.
        doThrow(new IllegalStateException("SES")).when(mailer).send(any(), any(), any());
        call("agent", post(invite, id), email).andExpect(status().isServiceUnavailable());
        reset(mailer);
        call("agent", post(invite, id), email).andExpect(status().isOk())
                .andExpect(jsonPath("$.depositorInvitation.email").value("contact@eauvie.test"))
                .andExpect(jsonPath("$.events[0].kind").value("ORGANIZATION_INVITED"));
        call("agent", post(invite, id), email).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ALREADY_INVITED"));

        ArgumentCaptor<String> text = ArgumentCaptor.forClass(String.class);
        verify(mailer).send(eq("contact@eauvie.test"), eq("Mairie de Novikopé invite ONG Eau & Vie à rejoindre DocGix"),
                text.capture());
        assertThat(text.getValue())
                .contains("/signup/organization?organization=ONG%20Eau%20%26%20Vie&email=contact%40eauvie.test")
                .doesNotContain(reference(id), "Afi Mensah", "Place du marché");

        // Au dépôt suivant, elle est retrouvée, avec son invitation ; pas depuis un autre guichet.
        String search = "/api/v1/depositors/organizations";
        call("agent", get(search).param("query", "eau")).andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").isEmpty()).andExpect(jsonPath("$[0].invitedAt").isNotEmpty());
        call("stranger", get(search).param("query", "eau")).andExpect(jsonPath("$", hasSize(0)));

        // Une fois inscrite, elle n'est proposée qu'une fois.
        when(identity.searchOrganizations("agent", "eau")).thenReturn(List.of(new IdentityClient.OrganizationMatch(
                UUID.randomUUID(), "ONG Eau & Vie", "Lomé", "TG", false)));
        call("agent", get(search).param("query", "eau")).andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").isNotEmpty());
    }

    // --- Suivre un dossier déposé ailleurs

    @Test
    void depositor_followsOnlyTheStepsChosenByTheReceiver() throws Exception {
        UUID transit = UUID.randomUUID();
        member("kossi", "deposits.read", transit);
        member("ama", "inbox.complete", transit);
        when(identity.organization("agent", transit)).thenReturn(
                new IdentityClient.OrganizationMatch(transit, "Transit Atlantique", "Lomé", "TG", true));
        String first = choice("departments", 0);
        String second = choice("departments", 1);
        member("yao", "REQUESTER", organization);
        call("admin", put("/api/v1/mailroom/departments/{id}/members", first), json(accounts.get("yao")));
        String type = choice("requestTypes", 0);
        route(type, visible(step("Étudier", first, null, 2)), step("Avis confidentiel", second, null, 2),
                visible(step("Décider", first, null, 1)))
                .andExpect(jsonPath("$.steps[0].visibleToDepositor").value(true))
                .andExpect(jsonPath("$.steps[1].visibleToDepositor").value(false));
        String organizationField = "\"depositorOrganizationId\":\"" + transit + "\"";

        String waiting = register(from(organizationField));
        String id = register(from(organizationField).replace("\"forward\":false", "\"forward\":true"));
        register(mail());

        call("ama", get("/api/v1/deposits")).andExpect(status().isForbidden());
        call("agent", get("/api/v1/deposits")).andExpect(status().isForbidden());
        member("watcher", "deposits.read", organization);
        call("watcher", get("/api/v1/deposits")).andExpect(jsonPath("$", hasSize(0)));
        // Suivre n'ouvre pas la fiche interne.
        call("kossi", get("/api/v1/mails/{id}", id)).andExpect(status().isNotFound());

        call("kossi", get("/api/v1/deposits")).andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[1].id").value(waiting)).andExpect(jsonPath("$[1].status").value("RECEIVED"))
                .andExpect(jsonPath("$[1].steps", hasSize(0)))
                .andExpect(jsonPath("$[0].holder.id").value(organization.toString()))
                .andExpect(jsonPath("$[0].holder.name").value("Mairie de Novikopé"))
                .andExpect(jsonPath("$[0].reference").value(reference(id)))
                .andExpect(jsonPath("$[0].status").value("IN_PROGRESS"))
                .andExpect(jsonPath("$[0].expectedOn").value(inDays(5)))
                .andExpect(jsonPath("$[0].steps", hasSize(2)))
                .andExpect(jsonPath("$[0].steps[0].state").value("CURRENT"))
                .andExpect(jsonPath("$[0].steps[0].from").isNotEmpty())
                .andExpect(jsonPath("$[0].steps[1].state").value("UPCOMING"));

        // Pris par quelqu'un du service : toujours la même étape pour le demandeur.
        call("yao", put("/api/v1/mails/{id}/assignee", id), "{\"accountId\":\"%s\"}".formatted(accounts.get("yao")))
                .andExpect(status().isOk());
        call("yao", put("/api/v1/mails/{id}/completion", id), "{\"note\":\"Note interne\"}").andExpect(status().isOk());
        String seen = call("kossi", get("/api/v1/deposits")).andExpect(jsonPath("$[0].steps", hasSize(2)))
                .andExpect(jsonPath("$[0].status").value("IN_PROGRESS"))
                .andExpect(jsonPath("$[0].steps[0].state").value("DONE"))
                .andExpect(jsonPath("$[0].steps[0].to").isNotEmpty())
                .andExpect(jsonPath("$[0].steps[1].state").value("UPCOMING"))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(seen).doesNotContain("Avis confidentiel", "Note interne", "yao", name("departments", 1));
        call("agent", get("/api/v1/mails/{id}", id)).andExpect(jsonPath("$.journey.steps[1].visible").value(true))
                .andExpect(jsonPath("$.journey.steps[3].visible").value(false))
                .andExpect(jsonPath("$.journey.upcoming[0].visible").value(true));

        call("agent", put("/api/v1/mails/{id}/completion", id), "{}").andExpect(status().isOk());
        call("agent", put("/api/v1/mails/{id}/completion", id), "{}").andExpect(status().isOk());
        call("kossi", get("/api/v1/deposits")).andExpect(jsonPath("$[0].status").value("COMPLETED"))
                .andExpect(jsonPath("$[0].completedAt").isNotEmpty())
                .andExpect(jsonPath("$[0].expectedOn").isEmpty())
                .andExpect(jsonPath("$[0].steps[1].state").value("DONE"));

        call("agent", put("/api/v1/mails/{id}/duplicate", waiting),
                "{\"originalReference\":\"%s\",\"reason\":\"Déjà reçu\"}".formatted(reference(id)))
                .andExpect(status().isOk());
        call("kossi", get("/api/v1/deposits")).andExpect(jsonPath("$[1].status").value("DUPLICATE"));
    }

    /** Un détour ne se voit pas, et l'étape à refaire redevient à venir. */
    @Test
    void detour_isHiddenFromTheDepositor() throws Exception {
        UUID transit = UUID.randomUUID();
        member("kossi", "deposits.read", transit);
        when(identity.organization("agent", transit)).thenReturn(
                new IdentityClient.OrganizationMatch(transit, "Transit Atlantique", "Lomé", "TG", true));
        route(choice("requestTypes", 0), visible(step("Étudier", choice("departments", 0), null, 2)));
        String id = register(from("\"depositorOrganizationId\":\"" + transit + "\"")
                .replace("\"forward\":false", "\"forward\":true"));
        call("agent", post("/api/v1/mails/{id}/forwardings", id), """
                {"departmentId":"%s","dueOn":"%s","instruction":"Avis"}""".formatted(choice("departments", 1), today))
                .andExpect(status().isOk());
        call("kossi", get("/api/v1/deposits")).andExpect(jsonPath("$[0].status").value("IN_PROGRESS"))
                .andExpect(jsonPath("$[0].steps", hasSize(1)))
                .andExpect(jsonPath("$[0].steps[0].state").value("UPCOMING"));
        call("agent", put("/api/v1/mails/{id}/completion", id), "{}").andExpect(status().isOk());
        call("kossi", get("/api/v1/deposits")).andExpect(jsonPath("$[0].steps[0].state").value("CURRENT"));
    }

    @Test
    void invitedOrganization_findsItsOldDeposits_onlyWithTheInvitedAddress() throws Exception {
        String id = register(from("\"depositorOrganization\":\"ONG Eau & Vie\""));
        register(from("\"depositorOrganization\":\"Autre ONG\""));
        call("agent", post("/api/v1/mails/{id}/depositor-invitation", id), "{\"email\":\"Chef@novikope.tg\"}")
                .andExpect(status().isOk());

        member("usurper", "deposits.read", UUID.randomUUID());
        call("usurper", get("/api/v1/deposits")).andExpect(jsonPath("$", hasSize(0)));
        UUID ngo = UUID.randomUUID();
        member("chef", "deposits.read", ngo);
        member("collegue", "deposits.read", ngo);
        call("chef", get("/api/v1/deposits")).andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(id));
        call("collegue", get("/api/v1/deposits")).andExpect(jsonPath("$", hasSize(1)));
    }

    private static String visible(String step) {
        return step.replace("}", ",\"visibleToDepositor\":true}");
    }

    private String from(String organization) throws Exception {
        return mail().replace("\"noContact\"", organization + ",\"noContact\"");
    }

    // --- Circuit et parcours

    @Test
    void documentFollowsTheRouteOfItsType_andItsJourneyIsKept() throws Exception {
        String first = choice("departments", 0);
        String second = choice("departments", 1);
        String type = choice("requestTypes", 0);
        member("yao", "REQUESTER", organization);
        member("afi", "APPROVER", organization);
        call("admin", put("/api/v1/mailroom/departments/{id}/members", first), json(accounts.get("yao")));
        call("admin", put("/api/v1/mailroom/departments/{id}/members", second), json(accounts.get("afi")));
        route(type, step("Vérifier", first, null, 3), step("Signer", second, "yao", 2))
                .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.code").value("NOT_A_MEMBER"));
        route(type, step("Vérifier", first, null, 200), step("Signer", second, "afi", 200))
                .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.code").value("ROUTE_TOO_LONG"));
        route(type, step("Vérifier", first, null, 3), step("Signer", second, "afi", 2)).andExpect(status().isOk())
                .andExpect(jsonPath("$.processingDays").value(5)).andExpect(jsonPath("$.steps", hasSize(2)));

        call("admin", put("/api/v1/mailroom/departments/{id}", second), "{\"name\":\"X\",\"active\":false}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("IN_A_ROUTE"));

        // Le service choisi au guichet ne compte pas : le circuit décide.
        String id = register(mail().replace(first, second).replace("\"forward\":false", "\"forward\":true"));
        // Le circuit change après le départ : ce document garde le sien.
        route(type).andExpect(status().isOk()).andExpect(jsonPath("$.steps", hasSize(0)));

        call("yao", get("/api/v1/mails/{id}", id)).andExpect(jsonPath("$.mail.department.id").value(first))
                .andExpect(jsonPath("$.mail.dueOn").value(inDays(3)))
                .andExpect(jsonPath("$.journey.finalDueOn").value(inDays(5)))
                .andExpect(jsonPath("$.journey.expectedEnd").value(inDays(5)))
                .andExpect(jsonPath("$.journey.steps", hasSize(2)))
                .andExpect(jsonPath("$.journey.steps[0].department").isEmpty())
                .andExpect(jsonPath("$.journey.steps[0].to").isNotEmpty())
                .andExpect(jsonPath("$.journey.steps[1].action").value("Vérifier"))
                .andExpect(jsonPath("$.journey.steps[1].to").isEmpty())
                .andExpect(jsonPath("$.journey.upcoming[0].assignee").value("afi"));

        String elsewhere = "{\"departmentId\":\"%s\",\"dueOn\":\"%s\"}".formatted(choice("departments", 2), today);
        call("yao", post("/api/v1/mails/{id}/forwardings", id), elsewhere).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("FOLLOWS_A_ROUTE"));
        call("agent", post("/api/v1/mails/{id}/forwardings", id), elsewhere)
                .andExpect(jsonPath("$.code").value("REASON_REQUIRED"));
        call("afi", put("/api/v1/mails/{id}/completion", id), "{}").andExpect(status().isNotFound());

        // Un détour hors du circuit : l'étape quittée reste à faire.
        call("agent", post("/api/v1/mails/{id}/forwardings", id), elsewhere.replace("}", ",\"instruction\":\"Avis\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.journey.upcoming", hasSize(2)));
        call("agent", put("/api/v1/mails/{id}/completion", id), "{}")
                .andExpect(jsonPath("$.journey.steps[3].action").value("Vérifier"))
                .andExpect(jsonPath("$.journey.upcoming", hasSize(1)));

        call("yao", put("/api/v1/mails/{id}/completion", id), "{\"note\":\"Pièces complètes\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.mail.status").value("FORWARDED"))
                .andExpect(jsonPath("$.mail.assignee.name").value("afi"))
                .andExpect(jsonPath("$.journey.steps[3].note").value("Pièces complètes"))
                .andExpect(jsonPath("$.journey.steps[3].doneBy").value("yao"))
                .andExpect(jsonPath("$.journey.steps[4].planned").value(true))
                .andExpect(jsonPath("$.journey.upcoming", hasSize(0)));
        call("yao", put("/api/v1/mails/{id}/completion", id), "{}").andExpect(status().isNotFound());
        call("yao", get("/api/v1/mails/inbox")).andExpect(jsonPath("$.mails", hasSize(0)))
                .andExpect(jsonPath("$.handled[0].id").value(id));
        call("yao", get("/api/v1/mails/{id}", id)).andExpect(status().isOk());

        call("afi", put("/api/v1/mails/{id}/completion", id), "{}").andExpect(status().isOk())
                .andExpect(jsonPath("$.mail.status").value("COMPLETED")).andExpect(jsonPath("$.mail.late").value(false))
                .andExpect(jsonPath("$.events[0].kind").value("COMPLETED"));
        call("afi", get("/api/v1/notifications")).andExpect(jsonPath("$.unread").value(0));
        call("afi", put("/api/v1/mails/{id}/completion", id), "{}").andExpect(status().isNotFound());
        call("agent", put("/api/v1/mails/{id}/completion", id), "{}").andExpect(status().isConflict());

        // Un document fini peut repartir.
        call("agent", post("/api/v1/mails/{id}/forwardings", id), elsewhere.replace("}", ",\"instruction\":\"À revoir\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.mail.status").value("FORWARDED"))
                .andExpect(jsonPath("$.journey.steps[5].planned").value(false))
                .andExpect(jsonPath("$.journey.completedAt").isEmpty());
    }

    @Test
    void withoutARoute_thePersonPassesItOnFreely_andIsWarnedBeforeTheDueDate() throws Exception {
        String first = choice("departments", 0);
        String second = choice("departments", 1);
        member("yao", "REQUESTER", organization);
        member("afi", "APPROVER", organization);
        call("admin", put("/api/v1/mailroom/departments/{id}/members", first), json(accounts.get("yao")));
        call("admin", put("/api/v1/mailroom/departments/{id}/members", second), json(accounts.get("afi")));
        String id = register(mail().replace("\"forward\":false", "\"forward\":true"));

        call("yao", get("/api/v1/notifications")).andExpect(jsonPath("$.dueSoon", hasSize(0)));
        call("yao", post("/api/v1/mails/{id}/forwardings", id),
                "{\"departmentId\":\"%s\",\"assigneeId\":\"%s\",\"dueOn\":\"%s\",\"instruction\":\"Pour avis\"}"
                        .formatted(second, accounts.get("afi"), inDays(1))).andExpect(status().isOk())
                .andExpect(jsonPath("$.journey.route").value(false))
                .andExpect(jsonPath("$.journey.steps[1].doneBy").value("yao"))
                .andExpect(jsonPath("$.journey.steps[2].instruction").value("Pour avis"));
        call("afi", get("/api/v1/notifications")).andExpect(jsonPath("$.dueSoon[0].id").value(id));

        // Annoncé comme doublon puis corrigé : le séjour en cours reprend.
        String original = reference(register(mail()));
        call("agent", put("/api/v1/mails/{id}/duplicate", id),
                "{\"originalReference\":\"%s\",\"reason\":\"Même lettre\"}".formatted(original))
                .andExpect(jsonPath("$.journey.steps[2].to").isNotEmpty());
        call("agent", delete("/api/v1/mails/{id}/duplicate", id))
                .andExpect(jsonPath("$.journey.steps[2].to").isEmpty());
        call("afi", put("/api/v1/mails/{id}/completion", id), "{}")
                .andExpect(jsonPath("$.mail.status").value("COMPLETED"));
    }

    private String inDays(int days) {
        return WorkDays.after(LocalDate.parse(today), days).toString();
    }

    private String step(String action, String department, String person, int days) {
        return "{\"action\":\"%s\",\"departmentId\":\"%s\",\"assigneeId\":%s,\"days\":%d}".formatted(action,
                department, person == null ? "null" : "\"" + accounts.get(person) + "\"", days);
    }

    private ResultActions route(String type, String... steps) throws Exception {
        return call("admin", put("/api/v1/mailroom/request-types/{id}", type),
                "{\"name\":\"%s\",\"processingDays\":10,\"active\":true,\"steps\":[%s]}"
                        .formatted(name("requestTypes", 0), String.join(",", steps)));
    }

    @Test
    void adminChoosesTheInboxCards() throws Exception {
        call("requester", get("/api/v1/mails/inbox")).andExpect(jsonPath("$.cards", hasSize(5)))
                .andExpect(jsonPath("$.cards[0].kind").value("ALL")).andExpect(jsonPath("$.cards[0].name").isEmpty());

        String others = card("MINE", "", false) + "," + card("DEPARTMENT", "", true) + "," + card("HANDLED", "", true);
        String wanted = "[" + card("LATE", " Urgences ", true) + "," + others + "," + card("ALL", "", false) + "]";
        call("agent", put("/api/v1/mailroom/cards"), wanted).andExpect(status().isForbidden());
        // Deux fois, pour remplacer un premier choix.
        call("admin", put("/api/v1/mailroom/cards"), wanted).andExpect(status().isNoContent());
        call("admin", put("/api/v1/mailroom/cards"), wanted).andExpect(status().isNoContent());
        call("admin", put("/api/v1/mailroom/cards"), "[" + others + "]").andExpect(status().isUnprocessableContent());
        call("admin", put("/api/v1/mailroom/cards"), wanted.replace("true", "false")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("LAST_CHOICE"));
        call("admin", put("/api/v1/mailroom/cards"), wanted.replace("Urgences", "x".repeat(41)))
                .andExpect(status().isBadRequest());

        call("requester", get("/api/v1/mails/inbox")).andExpect(jsonPath("$.cards", hasSize(3)))
                .andExpect(jsonPath("$.cards[0].name").value("Urgences"))
                .andExpect(jsonPath("$.cards[2].kind").value("HANDLED"));
        call("agent", get("/api/v1/mailroom")).andExpect(jsonPath("$.cards", hasSize(5)));
        call("stranger", get("/api/v1/mails/inbox")).andExpect(jsonPath("$.cards", hasSize(5)));
    }

    @Test
    void organizationAddsItsOwnSteps_whereItsPeoplePlaceTheirDocuments() throws Exception {
        String fixed = card("ALL", "", true) + "," + card("MINE", "", true) + "," + card("DEPARTMENT", "", true) + ","
                + card("LATE", "", true) + "," + card("HANDLED", "", true);
        String cards = "/api/v1/mailroom/cards";
        call("admin", put(cards), "[" + fixed + "," + card("STEP", " ", true) + "]")
                .andExpect(status().isUnprocessableContent());
        call("admin", put(cards), "[" + fixed + "," + card("STEP", "À signer", true) + "," + card("STEP", "à signer", true) + "]")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("NAME_ALREADY_USED"));
        call("admin", put(cards), "[" + card("STEP", "En attente de signature", true) + "," + fixed + ","
                + card("STEP", "En pause", false) + "]").andExpect(status().isNoContent());
        String step = read(call("requester", get("/api/v1/mails/inbox")).andExpect(jsonPath("$.cards", hasSize(6))), "$.cards[0].id");
        String hidden = read(call("admin", get("/api/v1/mailroom")), "$.cards[6].id");

        String id = register(mail());
        String place = "{\"stepId\":\"" + step + "\"}";
        call("agent", put("/api/v1/mails/{id}/step", id), place).andExpect(status().isConflict());
        id = register(mail().replace("\"forward\":false", "\"forward\":true"));
        call("stranger", put("/api/v1/mails/{id}/step", id), place).andExpect(status().isNotFound());
        call("agent", put("/api/v1/mails/{id}/step", id), place.replace(step, hidden))
                .andExpect(status().isUnprocessableContent());
        for (int twice = 0; twice < 2; twice++) {
            call("agent", put("/api/v1/mails/{id}/step", id), place).andExpect(status().isOk())
                    .andExpect(jsonPath("$.mail.step.name").value("En attente de signature"))
                    .andExpect(jsonPath("$.events[?(@.kind == 'PLACED')]", hasSize(1)));
        }

        // Renommée, l'étape garde ses documents.
        String kept = "{\"id\":\"" + step + "\",\"kind\":\"STEP\",\"name\":\"À signer\",\"shown\":true}";
        call("admin", put(cards), "[" + fixed + "," + kept + "]").andExpect(status().isNoContent());
        call("agent", get("/api/v1/mails/{id}", id)).andExpect(jsonPath("$.mail.step.name").value("À signer"));

        // Supprimée, elle les laisse à traiter.
        call("admin", put(cards), "[" + fixed + "]").andExpect(status().isNoContent());
        call("agent", get("/api/v1/mails/{id}", id)).andExpect(jsonPath("$.mail.step").isEmpty())
                .andExpect(jsonPath("$.mail.status").value("FORWARDED"));
        call("admin", put(cards), "[" + fixed + "," + kept + "]").andExpect(status().isUnprocessableContent());

        // Traité, le document sort de son étape.
        call("admin", put(cards), "[" + fixed + "," + card("STEP", "En vérification", true) + "]")
                .andExpect(status().isNoContent());
        String other = read(call("admin", get("/api/v1/mailroom")), "$.cards[5].id");
        call("agent", put("/api/v1/mails/{id}/step", id), place.replace(step, other)).andExpect(status().isOk());
        call("agent", put("/api/v1/mails/{id}/completion", id), "{}").andExpect(status().isOk())
                .andExpect(jsonPath("$.mail.step").isEmpty());
    }

    private static String card(String kind, String name, boolean shown) {
        return "{\"kind\":\"%s\",\"name\":\"%s\",\"shown\":%s}".formatted(kind, name, shown);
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

    // --- Signature électronique (DFD-96)

    @Test
    void documentIsSignedInTurn_andTheOriginalIsKept() throws Exception {
        String id = toSign("yao", "afi");
        byte[] original = ScannedFileTest.pdf(1, null);
        call("yao", get("/api/v1/mails/inbox")).andExpect(jsonPath("$.mails[0].toSign").value(true));
        call("yao", post("/api/v1/mails/{id}/signature-code", id), "{\"version\":0}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("NOTHING_TO_SIGN"));
        scan(id, "agent", original).andExpect(status().isCreated());

        // Ni sans signer, ni par quelqu'un d'autre, même avec tous les droits.
        call("yao", put("/api/v1/mails/{id}/completion", id), "{}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SIGNATURE_REQUIRED"));
        call("agent", put("/api/v1/mails/{id}/completion", id), "{}").andExpect(status().isConflict());
        for (String other : List.of("afi", "admin", "stranger")) {
            call(other, post("/api/v1/mails/{id}/signature-code", id), "{\"version\":1}").andExpect(status().isNotFound());
            call(other, post("/api/v1/mails/{id}/signatures", id), signing(1, "123456")).andExpect(status().isNotFound());
        }
        call("yao", post("/api/v1/mails/{id}/signatures", id), signing(1, "123456"))
                .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.code").value("CODE_EXPIRED"));

        String code = code("yao", id, 1);
        call("yao", post("/api/v1/mails/{id}/signature-code", id), "{\"version\":1}")
                .andExpect(status().isTooManyRequests());
        call("yao", post("/api/v1/mails/{id}/signatures", id), signing(1, code).replace("true", "false"))
                .andExpect(status().isBadRequest());
        call("yao", post("/api/v1/mails/{id}/signatures", id), signing(1, code)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.mail.status").value("FORWARDED"))
                .andExpect(jsonPath("$.mail.assignee.name").value("afi"))
                .andExpect(jsonPath("$.mail.scanVersion").value(2))
                .andExpect(jsonPath("$.scans[0].pageCount").value(2))
                .andExpect(jsonPath("$.signatures[0].by").value("yao"))
                .andExpect(jsonPath("$.signatures[0].signedVersion").value(1))
                .andExpect(jsonPath("$.journey.steps[1].signature").value(true));
        call("yao", post("/api/v1/mails/{id}/signatures", id), signing(1, code)).andExpect(status().isNotFound());

        String second = code("afi", id, 2);
        call("afi", post("/api/v1/mails/{id}/signatures", id), signing(2, second)
                .replace("\"typedName\":\"Nom Écrit\"", "\"image\":\"" + drawing() + "\"")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.mail.status").value("COMPLETED"))
                .andExpect(jsonPath("$.events[0].kind").value("COMPLETED"))
                .andExpect(jsonPath("$.events[1].kind").value("SIGNED"));

        assertThat(copy(id, 1)).isEqualTo(original);
        try (PDDocument signed = Loader.loadPDF(copy(id, 3))) {
            assertThat(signed.getNumberOfPages()).isEqualTo(3);
            assertThat(new PDFTextStripper().getText(signed)).contains("Nom Écrit", "yao@novikope.tg", "afi@novikope.tg",
                    reference(id), ScannedFile.from(List.of(original)).sha256().substring(0, 20));
        }
        // Signé et traité : la copie ne se remplace plus.
        scan(id, "agent", original).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SIGNED_DOCUMENT"));
    }

    @Test
    void wrongCodes_areCounted_andAFailedEmailCanBeRetried() throws Exception {
        String id = toSign("yao", "afi");
        scan(id, "agent", ScannedFileTest.pdf(1, null));
        doThrow(new IllegalStateException("SES")).when(mailer).send(any(), any(), any());
        call("yao", post("/api/v1/mails/{id}/signature-code", id), "{\"version\":1}")
                .andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.code").value("EMAIL_UNAVAILABLE"));
        reset(mailer);

        String code = code("yao", id, 1);
        String wrong = code.equals("000000") ? "000001" : "000000";
        call("yao", post("/api/v1/mails/{id}/signatures", id),
                signing(1, code).replace("\"typedName\":\"Nom Écrit\"", "\"image\":\"data:image/png;base64,AAAA\""))
                .andExpect(jsonPath("$.code").value("INVALID_SIGNATURE"));
        for (int i = 0; i < 5; i++) {
            call("yao", post("/api/v1/mails/{id}/signatures", id), signing(1, wrong))
                    .andExpect(jsonPath("$.code").value("WRONG_CODE"));
        }
        // Même le bon code ne passe plus.
        call("yao", post("/api/v1/mails/{id}/signatures", id), signing(1, code))
                .andExpect(jsonPath("$.code").value("CODE_EXPIRED"));
        call("yao", get("/api/v1/mails/{id}", id)).andExpect(jsonPath("$.signatures", hasSize(0)))
                .andExpect(jsonPath("$.mail.scanVersion").value(1));
    }

    @Test
    void refusedDocument_returnsToTheDesk_thenToTheSameSigner() throws Exception {
        String id = toSign("yao", "afi");
        scan(id, "agent", ScannedFileTest.pdf(1, null));
        sign("yao", id, 1);
        call("yao", post("/api/v1/mails/{id}/signature-refusal", id), "{\"reason\":\"Non\"}").andExpect(status().isNotFound());
        call("afi", post("/api/v1/mails/{id}/signature-refusal", id), "{\"reason\":\" \"}").andExpect(status().isBadRequest());
        call("afi", post("/api/v1/mails/{id}/signature-refusal", id), "{\"reason\":\"Montant à revoir\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.mail.status").value("TO_FORWARD"))
                .andExpect(jsonPath("$.mail.toSign").value(false))
                .andExpect(jsonPath("$.journey.steps[2].note").value("Montant à revoir"))
                .andExpect(jsonPath("$.journey.steps[3].department").isEmpty())
                .andExpect(jsonPath("$.journey.upcoming[0].assigneeId").value(accounts.get("afi").toString()));
        call("agent", get("/api/v1/notifications")).andExpect(jsonPath("$.items[0].mailId").value(id))
                .andExpect(jsonPath("$.items[0].returned").value(true));

        // Transmis à nouveau sans rien changer : la première signature tient toujours.
        call("agent", post("/api/v1/mails/{id}/forwardings", id),
                "{\"departmentId\":\"%s\",\"assigneeId\":\"%s\",\"dueOn\":\"%s\"}".formatted(
                        choice("departments", 1), accounts.get("afi"), today)).andExpect(status().isOk())
                .andExpect(jsonPath("$.mail.toSign").value(true)).andExpect(jsonPath("$.journey.upcoming", hasSize(0)))
                .andExpect(jsonPath("$.signatures[0].voided").value(false));
        sign("afi", id, 2);
        assertThat(stored(id).getStatus()).isEqualTo(MailStatus.COMPLETED);
    }

    @Test
    void replacedCopy_voidsTheSignatures_andStartsAgainWithTheFirstSigner() throws Exception {
        String id = toSign("yao", "afi");
        scan(id, "agent", ScannedFileTest.pdf(1, null));
        sign("yao", id, 1);
        String code = code("afi", id, 2);
        scan(id, "agent", ScannedFileTest.pdf(2, null)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.signatures[0].voided").value(true))
                .andExpect(jsonPath("$.mail.assignee.name").value("yao"))
                .andExpect(jsonPath("$.mail.toSign").value(true))
                .andExpect(jsonPath("$.journey.upcoming", hasSize(1)));
        call("afi", post("/api/v1/mails/{id}/signatures", id), signing(2, code)).andExpect(status().isNotFound());
        call("yao", post("/api/v1/mails/{id}/signature-code", id), "{\"version\":2}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DOCUMENT_CHANGED"));
        sign("yao", id, 3);
        sign("afi", id, 4);
        assertThat(stored(id).getStatus()).isEqualTo(MailStatus.COMPLETED);
    }

    /** Sans circuit, la signature se demande en transmettant. */
    @Test
    void signatureCanBeAskedOutsideARoute_andNeedsTheRight() throws Exception {
        String first = choice("departments", 0);
        member("yao", "REQUESTER", organization);
        member("clerk", "inbox.complete", organization);
        call("admin", put("/api/v1/mailroom/departments/{id}/members", first),
                json(accounts.get("yao"), accounts.get("clerk")));
        String id = register(mail());
        scan(id, "agent", ScannedFileTest.pdf(1, null));
        call("agent", post("/api/v1/mails/{id}/forwardings", id),
                "{\"departmentId\":\"%s\",\"dueOn\":\"%s\",\"signature\":true}".formatted(first, today))
                .andExpect(jsonPath("$.mail.toSign").value(true));
        call("clerk", post("/api/v1/mails/{id}/signature-code", id), "{\"version\":1}").andExpect(status().isForbidden());
        // Pris par un collègue : la demande le suit.
        call("yao", put("/api/v1/mails/{id}/assignee", id), "{\"accountId\":\"%s\"}".formatted(accounts.get("yao")))
                .andExpect(jsonPath("$.journey.steps[2].signature").value(true));
        // Le passer à quelqu'un d'autre ne dispense pas de signer.
        call("yao", post("/api/v1/mails/{id}/forwardings", id),
                "{\"departmentId\":\"%s\",\"dueOn\":\"%s\"}".formatted(first, today))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SIGNATURE_REQUIRED"));
        sign("yao", id, 1);
        assertThat(stored(id).getStatus()).isEqualTo(MailStatus.COMPLETED);
    }

    /** Enregistrée une fois, la signature s'applique ensuite, mais jamais sans code ni par un autre. */
    @Test
    void savedSignature_belongsToItsOwner_andStillNeedsACode() throws Exception {
        String id = toSign("yao", "afi");
        scan(id, "agent", ScannedFileTest.pdf(1, null));
        member("clerk", "inbox.complete", organization);
        String image = "{\"image\":\"%s\"}".formatted(drawing());
        call("clerk", put("/api/v1/my-signature"), image).andExpect(status().isForbidden());
        call("yao", get("/api/v1/my-signature")).andExpect(jsonPath("$.image").isEmpty());
        call("yao", put("/api/v1/my-signature"), "{\"image\":\"data:image/png;base64,AAAA\"}")
                .andExpect(jsonPath("$.code").value("INVALID_SIGNATURE"));
        call("yao", put("/api/v1/my-signature"), image).andExpect(status().isOk());
        call("yao", put("/api/v1/my-signature"), image).andExpect(status().isOk());
        call("yao", get("/api/v1/my-signature")).andExpect(jsonPath("$.image").value(drawing()));
        call("afi", get("/api/v1/my-signature")).andExpect(jsonPath("$.image").isEmpty());

        String request = "{\"version\":%d,\"code\":\"%s\",\"saved\":true,\"consent\":true}";
        call("yao", post("/api/v1/mails/{id}/signatures", id), request.formatted(1, "123456"))
                .andExpect(jsonPath("$.code").value("CODE_EXPIRED"));
        call("yao", post("/api/v1/mails/{id}/signatures", id), request.formatted(1, code("yao", id, 1)))
                .andExpect(status().isCreated());
        call("afi", post("/api/v1/mails/{id}/signatures", id), request.formatted(2, code("afi", id, 2)))
                .andExpect(jsonPath("$.code").value("INVALID_SIGNATURE"));
        call("yao", delete("/api/v1/my-signature")).andExpect(status().isNoContent());
        call("yao", get("/api/v1/my-signature")).andExpect(jsonPath("$.image").isEmpty());
    }

    /** Un document dont le circuit demande une signature à chacune de ces deux personnes. */
    private String toSign(String firstSigner, String secondSigner) throws Exception {
        String first = choice("departments", 0);
        String second = choice("departments", 1);
        member(firstSigner, "REQUESTER", organization);
        member(secondSigner, "REQUESTER", organization);
        call("admin", put("/api/v1/mailroom/departments/{id}/members", first), json(accounts.get(firstSigner)));
        call("admin", put("/api/v1/mailroom/departments/{id}/members", second), json(accounts.get(secondSigner)));
        route(choice("requestTypes", 0), step("Signer", first, firstSigner, 2).replace("}", ",\"signature\":true}"),
                step("Contresigner", second, secondSigner, 2).replace("}", ",\"signature\":true}"))
                .andExpect(jsonPath("$.steps[0].signature").value(true));
        return register(mail().replace("\"forward\":false", "\"forward\":true"));
    }

    private void sign(String token, String id, int version) throws Exception {
        call(token, post("/api/v1/mails/{id}/signatures", id), signing(version, code(token, id, version)))
                .andExpect(status().isCreated());
    }

    private String code(String token, String id, int version) throws Exception {
        call(token, post("/api/v1/mails/{id}/signature-code", id), "{\"version\":%d}".formatted(version))
                .andExpect(status().isOk()).andExpect(jsonPath("$.email").value(token + "@novikope.tg"));
        ArgumentCaptor<String> text = ArgumentCaptor.forClass(String.class);
        verify(mailer, atLeastOnce()).send(eq(token + "@novikope.tg"), any(), text.capture());
        Matcher code = Pattern.compile(": (\\d{6})\\b").matcher(text.getValue());
        assertThat(code.find()).isTrue();
        return code.group(1);
    }

    private static String signing(int version, String code) {
        return "{\"version\":%d,\"code\":\"%s\",\"typedName\":\"Nom Écrit\",\"consent\":true}".formatted(version, code);
    }

    private static String drawing() throws Exception {
        BufferedImage image = new BufferedImage(300, 100, BufferedImage.TYPE_INT_ARGB);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return "data:image/png;base64," + Base64.getEncoder().encodeToString(out.toByteArray());
    }

    private byte[] copy(String id, int version) throws Exception {
        return call("agent", get("/api/v1/mails/{id}/scans/{version}", id, version)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray();
    }

    // ---

    private void member(String token, String role, UUID organizationId) {
        UUID id = accounts.computeIfAbsent(token, name -> UUID.randomUUID());
        when(identity.account(token)).thenReturn(new IdentityAccount(id, rights(role), token + "@novikope.tg",
                token, "Agent", false, false,
                new IdentityAccount.Organization(organizationId, "Mairie de Novikopé", "TG", "fr", "Africa/Lome")));
        colleagues.computeIfAbsent(organizationId, any -> new ArrayList<>())
                .add(new Colleague(id, token, "Agent", "ACTIVE"));
        when(identity.directory(token)).thenReturn(colleagues.get(organizationId));
    }

    /** Les droits des groupes de départ (DefaultGroups.java, docgix-ms-identity) ; un autre nom est un droit seul. */
    private static Set<String> rights(String group) {
        Set<String> inbox = Set.of("inbox.complete", "inbox.assign", "inbox.forward", "inbox.sign");
        Set<String> desk = Set.of("front-desk.register", "front-desk.receipt", "registry.read", "registry.classify",
                "registry.forward", "registry.move", "scan.add");
        return switch (group) {
            case "ORGANIZATION_ADMIN" -> union(union(inbox, desk), Set.of("settings.manage", "users.read",
                    "users.invite", "users.update", "groups.read"));
            case "FRONT_DESK" -> union(inbox, desk);
            case "AUDITOR" -> Set.of("registry.read");
            case "REQUESTER", "APPROVER" -> inbox;
            default -> Set.of(group.split(","));
        };
    }

    private static Set<String> union(Set<String> first, Set<String> second) {
        return Stream.concat(first.stream(), second.stream()).collect(Collectors.toSet());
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
