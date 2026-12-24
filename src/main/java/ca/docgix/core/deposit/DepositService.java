package ca.docgix.core.deposit;

import ca.docgix.core.caller.Caller;
import ca.docgix.core.mail.Mail;
import ca.docgix.core.mail.MailRepository;
import ca.docgix.core.mail.PlannedStep;
import ca.docgix.core.mail.PlannedStepRepository;
import ca.docgix.core.mail.Stay;
import ca.docgix.core.mail.StayRepository;
import ca.docgix.core.setup.Mailroom;
import ca.docgix.core.setup.MailroomRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/** Ce qu'une organisation a déposé dans d'autres, et où cela en est. */
@Service
public class DepositService {

    private final MailRepository mails;
    private final PlannedStepRepository plans;
    private final StayRepository stays;
    private final MailroomRepository mailrooms;

    public DepositService(MailRepository mails, PlannedStepRepository plans, StayRepository stays,
                          MailroomRepository mailrooms) {
        this.mails = mails;
        this.plans = plans;
        this.stays = stays;
        this.mailrooms = mailrooms;
    }

    /** Le plus récent d'abord. Les jours se comptent dans le fuseau de l'appelant. */
    @Transactional
    public List<Deposit> list(Caller caller) {
        mails.claimDeposits(caller.organizationId(), caller.email().toLowerCase(Locale.ROOT));
        List<Mail> deposited = mails.findByDepositorOrganizationIdOrderByRegisteredAtDesc(caller.organizationId());
        List<UUID> ids = deposited.stream().map(Mail::getId).toList();
        Map<UUID, List<PlannedStep>> visible = plans.findByMailIdInAndVisibleToDepositorTrueOrderByPosition(ids)
                .stream().collect(Collectors.groupingBy(PlannedStep::getMailId));
        Map<UUID, List<Stay>> journeys = stays.findByMailIdInOrderByPosition(ids).stream()
                .collect(Collectors.groupingBy(Stay::getMailId));
        Map<UUID, Deposit.Holder> holders = mailrooms
                .findAllById(deposited.stream().map(Mail::getOrganizationId).distinct().toList()).stream()
                .collect(Collectors.toMap(Mailroom::getId,
                        mailroom -> new Deposit.Holder(mailroom.getId(), mailroom.getOrganizationName())));
        return deposited.stream().map(mail -> Deposit.of(mail, holders.get(mail.getOrganizationId()),
                visible.getOrDefault(mail.getId(), List.of()), journeys.getOrDefault(mail.getId(), List.of()),
                caller.timeZone(), caller.today())).toList();
    }
}
