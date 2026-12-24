package ca.docgix.core.setup;

import ca.docgix.core.caller.Caller;
import ca.docgix.core.common.ApiException;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/** Le choix des cartes de « Mes documents ». */
@Service
public class InboxCards {

    private static final List<InboxCard.Kind> FIXED = Arrays.stream(InboxCard.Kind.values())
            .filter(kind -> kind != InboxCard.Kind.STEP).toList();
    private static final int MAX_STEPS = 10;

    /**
     * Sans {@code name} ou {@code description} : les mots de DocGix, dans la langue de chacun.
     *
     * @param id nul pour une nouvelle étape, ou tant que l'organisation n'a rien réglé
     */
    public record Card(UUID id, @NotNull InboxCard.Kind kind, @Size(max = 40) String name,
                       @Size(max = 80) String description, @NotNull Boolean shown) {

        private boolean isStep() {
            return kind == InboxCard.Kind.STEP;
        }
    }

    private final InboxCardRepository cards;
    private final MailroomRepository mailrooms;

    public InboxCards(InboxCardRepository cards, MailroomRepository mailrooms) {
        this.cards = cards;
        this.mailrooms = mailrooms;
    }

    public List<Card> list(Caller caller) {
        List<InboxCard> chosen = cards.findByOrganizationIdOrderByPosition(caller.organizationId());
        if (chosen.isEmpty()) {
            return FIXED.stream().map(kind -> new Card(null, kind, null, null, true)).toList();
        }
        return chosen.stream().map(card -> new Card(card.getId(), card.getKind(), card.getName(),
                card.getDescription(), card.isShown())).toList();
    }

    /** L'étape de travail où placer un document. */
    public InboxCard step(Caller caller, UUID id) {
        return cards.findByIdAndOrganizationIdAndKindAndShownTrue(id, caller.organizationId(), InboxCard.Kind.STEP)
                .orElseThrow(ApiException::inactiveChoice);
    }

    /**
     * Toutes les cartes, dans l'ordre voulu. Au moins une reste affichée. Une étape
     * absente est supprimée : ses documents restent où ils sont, sans étape.
     */
    @Transactional
    public void replace(Caller caller, List<Card> wanted) {
        List<InboxCard.Kind> kinds = wanted.stream().map(Card::kind).filter(kind -> kind != InboxCard.Kind.STEP)
                .sorted().toList();
        if (!kinds.equals(FIXED) || wanted.size() > FIXED.size() + MAX_STEPS) {
            throw ApiException.inactiveChoice();
        }
        if (wanted.stream().noneMatch(Card::shown)) {
            throw ApiException.lastChoice();
        }
        requireNames(wanted.stream().filter(Card::isStep).map(card -> text(card.name())).toList());

        mailrooms.findForUpdate(caller.organizationId()).orElseThrow(ApiException::notFound);
        List<InboxCard> unused = new ArrayList<>(cards.findByOrganizationIdOrderByPosition(caller.organizationId()));
        for (int position = 0; position < wanted.size(); position++) {
            Card card = wanted.get(position);
            Optional<InboxCard> known = unused.stream().filter(old -> old.getKind() == card.kind()
                    && (!card.isStep() || old.getId().equals(card.id()))).findFirst();
            if (known.isEmpty() && card.isStep() && card.id() != null) {
                // Supprimée entre-temps par un autre administrateur.
                throw ApiException.inactiveChoice();
            }
            InboxCard saved = known.orElseGet(() -> new InboxCard(caller.organizationId(), card.kind()));
            unused.remove(saved);
            saved.update(position, text(card.name()), text(card.description()), card.shown());
            cards.save(saved);
        }
        cards.deleteAll(unused);
    }

    private static void requireNames(List<String> names) {
        if (names.stream().anyMatch(Objects::isNull)) {
            throw ApiException.inactiveChoice();
        }
        if (names.stream().map(name -> name.toLowerCase(Locale.ROOT)).distinct().count() < names.size()) {
            throw ApiException.nameAlreadyUsed();
        }
    }

    private static String text(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
