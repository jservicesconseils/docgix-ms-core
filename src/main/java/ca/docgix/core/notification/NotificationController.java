package ca.docgix.core.notification;

import ca.docgix.core.caller.Caller;
import ca.docgix.core.caller.CurrentCaller;
import ca.docgix.core.mail.MailService;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/notifications")
public class NotificationController {

    private final NotificationService notifications;
    private final MailService mails;
    private final CurrentCaller current;

    public NotificationController(NotificationService notifications, MailService mails, CurrentCaller current) {
        this.notifications = notifications;
        this.mails = mails;
        this.current = current;
    }

    @GetMapping
    public NotificationService.Notifications list(@AuthenticationPrincipal Jwt jwt) {
        Caller caller = current.member(jwt);
        return notifications.list(caller, mails.dueSoon(caller));
    }

    @PutMapping("/read")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void read(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) UUID mailId) {
        notifications.read(current.member(jwt), mailId);
    }
}
