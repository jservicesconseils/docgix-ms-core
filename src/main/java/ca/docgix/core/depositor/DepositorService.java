package ca.docgix.core.depositor;

import ca.docgix.core.caller.Caller;
import ca.docgix.core.caller.IdentityClient;
import ca.docgix.core.common.ApiException;
import ca.docgix.core.email.Mailer;
import ca.docgix.core.mail.MailRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.util.UriComponentsBuilder;

import java.text.Normalizer;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Un déposant peut venir d'une autre organisation. Inscrite sur DocGix, on la
 * choisit, avec la personne ; sinon on saisit son nom et on l'invite à s'inscrire.
 */
@Service
public class DepositorService {

    private static final Logger LOG = LoggerFactory.getLogger(DepositorService.class);

    /** Pas de rappel plus tôt à la même adresse, et pas d'envoi en masse depuis un guichet. */
    private static final Duration RESEND_AFTER = Duration.ofDays(7);
    private static final int MAX_PER_DAY = 30;
    private static final int MIN_LETTERS = 2;
    private static final int MAX_TYPED = 5;

    /**
     * @param id        nul si elle n'est pas inscrite : elle a seulement déjà été saisie ici
     * @param invitedAt la dernière invitation, pour une organisation pas encore inscrite
     */
    public record FoundOrganization(UUID id, String name, String city, String countryCode, boolean verified,
                                    Instant invitedAt) {
    }

    private final IdentityClient identity;
    private final MailRepository mails;
    private final OrganizationInvitationRepository invitations;
    private final Mailer mailer;
    private final String appUrl;

    public DepositorService(IdentityClient identity, MailRepository mails,
                            OrganizationInvitationRepository invitations, Mailer mailer,
                            @Value("${docgix.app-url}") String appUrl) {
        this.identity = identity;
        this.mails = mails;
        this.invitations = invitations;
        this.mailer = mailer;
        this.appUrl = appUrl;
    }

    /** Les organisations inscrites, puis celles déjà saisies à ce guichet. */
    public List<FoundOrganization> search(Caller agent, String query) {
        String wanted = simplify(query);
        if (wanted.length() < MIN_LETTERS) {
            return List.of();
        }
        List<FoundOrganization> found = new ArrayList<>(identity.searchOrganizations(agent.token(), query).stream()
                .map(match -> new FoundOrganization(match.id(), match.name(), match.city(), match.countryCode(),
                        match.verified(), null)).toList());
        List<String> registered = found.stream().map(match -> simplify(match.name())).toList();
        List<OrganizationInvitation> sent = invitations.findByOrganizationIdOrderBySentAt(agent.organizationId());
        mails.typedDepositorOrganizations(agent.organizationId()).stream()
                .filter(name -> (" " + simplify(name)).contains(" " + wanted) && !registered.contains(simplify(name)))
                .limit(MAX_TYPED)
                .map(name -> new FoundOrganization(null, name, null, null, false, lastInvitation(sent, name)))
                .forEach(found::add);
        return found;
    }

    private static Instant lastInvitation(List<OrganizationInvitation> sent, String name) {
        return sent.stream().filter(invitation -> invitation.getName().equalsIgnoreCase(name))
                .map(OrganizationInvitation::getSentAt).max(Instant::compareTo).orElse(null);
    }

    public List<IdentityClient.PersonMatch> searchPeople(Caller agent, UUID organizationId, String query) {
        return identity.searchPeople(agent.token(), organizationId, query);
    }

    /** Ce qui vient de l'annuaire y est relu : l'interface ne choisit que des identifiants. */
    public Depositor resolve(Caller agent, String name, String organization, UUID organizationId, UUID accountId) {
        if (organizationId == null) {
            return new Depositor(name.trim(), clean(organization), null, null);
        }
        String registered = identity.organization(agent.token(), organizationId).name();
        return new Depositor(accountId == null ? name.trim()
                : identity.person(agent.token(), organizationId, accountId).fullName(),
                registered, organizationId, accountId);
    }

    /** Le courriel part avant l'enregistrement : une invitation notée est une invitation envoyée. */
    public OrganizationInvitation invite(Caller agent, String organization, String email) {
        Instant now = Instant.now();
        String address = email.trim().toLowerCase(Locale.ROOT);
        if (invitations.existsByOrganizationIdAndEmailAndSentAtAfter(agent.organizationId(), address,
                now.minus(RESEND_AFTER))) {
            throw ApiException.alreadyInvited();
        }
        if (invitations.countByOrganizationIdAndSentAtAfter(agent.organizationId(), now.minus(Duration.ofDays(1)))
                >= MAX_PER_DAY) {
            throw ApiException.tooManyInvitations();
        }
        InvitationEmail content = InvitationEmail.from(agent, organization, signupLink(organization, address));
        try {
            mailer.send(address, content.subject(), content.text());
        } catch (RuntimeException e) {
            LOG.error("Invitation d'une organisation non envoyée", e);
            throw ApiException.emailUnavailable();
        }
        return invitations.save(new OrganizationInvitation(agent, organization, address, now));
    }

    /** Ouvre l'inscription avec le nom et le courriel déjà remplis. */
    private String signupLink(String organization, String email) {
        return UriComponentsBuilder.fromUriString(appUrl).path("/signup/organization")
                .queryParam("organization", "{organization}").queryParam("email", "{email}")
                .encode().buildAndExpand(organization, email).toUriString();
    }

    private static String clean(String text) {
        return text == null || text.isBlank() ? null : text.trim().replaceAll("\\s+", " ");
    }

    private static String simplify(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT)
                .replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
    }
}
