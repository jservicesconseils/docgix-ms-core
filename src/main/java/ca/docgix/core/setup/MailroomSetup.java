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
 * Prépare le bureau du courrier au premier usage, avec des services et des types
 * de demande courants : une organisation qui vient de s'inscrire peut
 * enregistrer un courrier sans rien régler.
 */
@Component
public class MailroomSetup {

    private static final int ATTEMPTS = 5;

    private record DefaultType(String french, String english, int processingDays) {
    }

    private static final List<DefaultType> TYPES = List.of(
            new DefaultType("Demande d’autorisation", "Permit request", 15),
            new DefaultType("Demande de document", "Document request", 7),
            new DefaultType("Réclamation", "Complaint", 15),
            new DefaultType("Facture", "Invoice", 30),
            new DefaultType("Candidature", "Job application", 30),
            new DefaultType("Autre courrier", "Other mail", 15));

    private final MailroomRepository mailrooms;
    private final DepartmentRepository departments;
    private final RequestTypeRepository requestTypes;
    private final TransactionTemplate newTransaction;

    public MailroomSetup(MailroomRepository mailrooms, DepartmentRepository departments,
                         RequestTypeRepository requestTypes, PlatformTransactionManager transactions) {
        this.mailrooms = mailrooms;
        this.departments = departments;
        this.requestTypes = requestTypes;
        this.newTransaction = new TransactionTemplate(transactions);
        this.newTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /** À appeler hors transaction : un premier usage simultané par deux agents se règle en recommençant. */
    public void ensureReady(Caller caller) {
        for (int attempt = 1; !mailrooms.existsById(caller.organizationId()); attempt++) {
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
        mailrooms.saveAndFlush(new Mailroom(organization, freePrefix(caller.organizationName()), Instant.now()));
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
