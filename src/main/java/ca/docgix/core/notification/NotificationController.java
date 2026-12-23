package ca.docgix.core.notification;

import ca.docgix.core.caller.CurrentCaller;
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
    private final CurrentCaller current;

    public NotificationController(NotificationService notifications, CurrentCaller current) {
        this.notifications = notifications;
        this.current = current;
    }

    @GetMapping
    public NotificationService.Notifications list(@AuthenticationPrincipal Jwt jwt) {
        return notifications.list(current.member(jwt));
    }

    @PutMapping("/read")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void read(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) UUID mailId) {
        notifications.read(current.member(jwt), mailId);
    }
}
