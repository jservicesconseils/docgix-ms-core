package ca.docgix.core.notification;

import ca.docgix.core.caller.Caller;
import ca.docgix.core.mail.Mail;
import ca.docgix.core.mail.MailResponse;
import ca.docgix.core.mail.MailStatus;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
public class NotificationService {

    private static final int SHOWN = 20;

    /** @param returned une signature a été refusée : le document est revenu à la personne qui l'a enregistré */
    public record Item(UUID id, UUID mailId, String reference, String subject, String depositorName, String department,
                       boolean personal, boolean toSign, boolean returned, Instant at, boolean read) {

        static Item from(Notification notification) {
            Mail mail = notification.getMail();
            return new Item(notification.getId(), mail.getId(), mail.getReference(), mail.getSubject(),
                    mail.getDepositorName(), mail.getDepartment() == null ? null : mail.getDepartment().getName(),
                    notification.isPersonal(), mail.isToSign(),
                    mail.getStatus() == MailStatus.TO_FORWARD, notification.getCreatedAt(), notification.isRead());
        }
    }

    /** @param dueSoon ce que l'appelant doit finir d'ici le prochain jour ouvrable, et ce qui est déjà en retard */
    public record Notifications(long unread, List<Item> items, List<MailResponse> dueSoon) {
    }

    private final NotificationRepository notifications;

    public NotificationService(NotificationRepository notifications) {
        this.notifications = notifications;
    }

    @Transactional(readOnly = true)
    public Notifications list(Caller caller, List<MailResponse> dueSoon) {
        return new Notifications(notifications.countByAccountIdAndReadAtIsNull(caller.accountId()),
                notifications.findByAccountIdOrderByCreatedAtDesc(caller.accountId(), Limit.of(SHOWN)).stream()
                        .map(Item::from).toList(), dueSoon);
    }

    /** Sans {@code mailId} : toutes. */
    @Transactional
    public void read(Caller caller, UUID mailId) {
        if (mailId == null) {
            notifications.readAll(caller.accountId(), Instant.now());
        } else {
            notifications.readFor(caller.accountId(), mailId, Instant.now());
        }
    }

    /** Le courrier a changé de mains : les anciennes annonces enverraient des gens vers un courrier qui n'est plus pour eux. */
    @Transactional
    public void announce(Mail mail, List<UUID> accountIds, boolean personal, Instant now) {
        withdraw(mail);
        accountIds.forEach(id -> notifications.save(new Notification(id, mail, personal, now)));
    }

    @Transactional
    public void withdraw(Mail mail) {
        notifications.flush();
        notifications.deleteFor(mail.getId());
    }
}
