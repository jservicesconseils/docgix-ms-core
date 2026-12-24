package ca.docgix.core.setup;

import ca.docgix.core.caller.Caller;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Prépare le guichet au premier usage, avec des services et des types de document
 * courants : une organisation qui vient de s'inscrire peut enregistrer un
 * document sans rien régler.
 */
@Component
public class MailroomSetup {

    private static final int ATTEMPTS = 5;

    private record DefaultType(String french, String english, int processingDays) {
    }

    private static final List<DefaultType> TYPES = List.of(
            new DefaultType("Courrier", "Letter", 15),
            new DefaultType("Contrat à signer", "Contract to sign", 7),
            new DefaultType("Demande d’autorisation", "Permit request", 15),
            new DefaultType("Réclamation", "Complaint", 15),
            new DefaultType("Facture", "Invoice", 30),
            new DefaultType("Candidature", "Job application", 30),
            new DefaultType("Autre document", "Other document", 15));

    private record DefaultItem(MailroomList list, String kind, String french, String english) {
    }

    private static final List<DefaultItem> ITEMS = List.of(
            new DefaultItem(MailroomList.CHANNELS, "COUNTER", "Remis au guichet", "Handed in at the desk"),
            new DefaultItem(MailroomList.CHANNELS, "COUNTER", "Remis par un collègue", "Handed in by a colleague"),
            new DefaultItem(MailroomList.CHANNELS, "POST", "Reçu par la poste", "Received by post"),
            new DefaultItem(MailroomList.CHANNELS, "ONLINE", "Reçu en ligne", "Received online"),
            new DefaultItem(MailroomList.ORIGINALS, "KEPT", "Oui, conservés ici", "Yes, kept here"),
            new DefaultItem(MailroomList.ORIGINALS, "RETURNED", "Oui, rendus au déposant", "Yes, given back"),
            new DefaultItem(MailroomList.ORIGINALS, "NONE", "Non, copies seulement", "No, copies only"),
            new DefaultItem(MailroomList.MOVEMENTS, "STORED", "Rangé", "Stored"),
            new DefaultItem(MailroomList.MOVEMENTS, "HANDED_OVER", "Transmis", "Handed over"),
            new DefaultItem(MailroomList.MOVEMENTS, "RETURNED", "Rendu", "Given back"),
            new DefaultItem(MailroomList.PLACES, null, "Guichet", "Front desk"),
            new DefaultItem(MailroomList.PLACES, null, "Archives", "Archives"));

    private final MailroomRepository mailrooms;
    private final DepartmentRepository departments;
    private final RequestTypeRepository requestTypes;
    private final ListItemRepository listItems;
    private final TransactionTemplate newTransaction;

    public MailroomSetup(MailroomRepository mailrooms, DepartmentRepository departments,
                         RequestTypeRepository requestTypes, ListItemRepository listItems,
                         PlatformTransactionManager transactions) {
        this.mailrooms = mailrooms;
        this.departments = departments;
        this.requestTypes = requestTypes;
        this.listItems = listItems;
        this.newTransaction = new TransactionTemplate(transactions);
        this.newTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /** À appeler hors transaction : un premier usage simultané par deux agents se règle en recommençant. */
    public void ensureReady(Caller caller) {
        for (int attempt = 1; !listItems.existsByOrganizationId(caller.organizationId()); attempt++) {
            try {
                newTransaction.executeWithoutResult(status -> create(caller));
            } catch (DataIntegrityViolationException e) {
                if (attempt == ATTEMPTS) {
                    throw e;
                }
            }
        }
    }

    private void create(Caller caller) {
        UUID organization = caller.organizationId();
        boolean english = "en".equals(caller.language());
        // Une organisation d'avant la version 2 a déjà ses services, mais pas les autres listes.
        if (!mailrooms.existsById(organization)) {
            createMailroom(caller, english);
        }
        for (DefaultItem item : ITEMS) {
            listItems.save(new ListItem(organization, item.list(), english ? item.english() : item.french(),
                    item.kind()));
        }
    }

    private void createMailroom(Caller caller, boolean english) {
        UUID organization = caller.organizationId();
        mailrooms.saveAndFlush(new Mailroom(organization, caller.organizationName(),
                freePrefix(caller.organizationName()), Instant.now()));
        for (String name : english ? List.of("Management", "Administration", "Finance")
                : List.of("Direction", "Administration", "Finances")) {
            departments.save(new Department(organization, name));
        }
        for (DefaultType type : TYPES) {
            requestTypes.save(new RequestType(organization, english ? type.english() : type.french(),
                    type.processingDays()));
        }
    }

    private String freePrefix(String organizationName) {
        String base = ReferencePrefix.from(organizationName);
        String prefix = base;
        for (int number = 2; mailrooms.existsByReferencePrefix(prefix); number++) {
            prefix = base + number;
        }
        return prefix;
    }
}
