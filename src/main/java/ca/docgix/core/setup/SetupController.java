package ca.docgix.core.setup;

import ca.docgix.core.caller.Caller;
import ca.docgix.core.caller.CurrentCaller;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/** Les réglages du bureau du courrier : lus par les agents, changés par un administrateur. */
@RestController
@RequestMapping("/api/v1/mailroom")
public class SetupController {

    public record DepartmentResponse(UUID id, String name, boolean active) {

        static DepartmentResponse from(Department department) {
            return new DepartmentResponse(department.getId(), department.getName(), department.isActive());
        }
    }

    public record RequestTypeResponse(UUID id, String name, int processingDays, boolean active) {

        static RequestTypeResponse from(RequestType type) {
            return new RequestTypeResponse(type.getId(), type.getName(), type.getProcessingDays(), type.isActive());
        }
    }

    public record MailroomResponse(List<DepartmentResponse> departments, List<RequestTypeResponse> requestTypes) {
    }

    private final SetupService setup;
    private final MailroomSetup mailroom;
    private final CurrentCaller current;

    public SetupController(SetupService setup, MailroomSetup mailroom, CurrentCaller current) {
        this.setup = setup;
        this.mailroom = mailroom;
        this.current = current;
    }

    @GetMapping
    public MailroomResponse get(@AuthenticationPrincipal Jwt jwt) {
        Caller caller = ready(current.reader(jwt));
        return new MailroomResponse(
                setup.departments(caller).stream().map(DepartmentResponse::from).toList(),
                setup.requestTypes(caller).stream().map(RequestTypeResponse::from).toList());
    }

    @PostMapping("/departments")
    @ResponseStatus(HttpStatus.CREATED)
    public DepartmentResponse addDepartment(@AuthenticationPrincipal Jwt jwt,
                                            @Valid @RequestBody SetupRequest.DepartmentDetails details) {
        return DepartmentResponse.from(setup.saveDepartment(ready(current.admin(jwt)), null, details));
    }

    @PutMapping("/departments/{id}")
    public DepartmentResponse updateDepartment(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
                                               @Valid @RequestBody SetupRequest.DepartmentDetails details) {
        return DepartmentResponse.from(setup.saveDepartment(ready(current.admin(jwt)), id, details));
    }

    @PostMapping("/request-types")
    @ResponseStatus(HttpStatus.CREATED)
    public RequestTypeResponse addRequestType(@AuthenticationPrincipal Jwt jwt,
                                              @Valid @RequestBody SetupRequest.RequestTypeDetails details) {
        return RequestTypeResponse.from(setup.saveRequestType(ready(current.admin(jwt)), null, details));
    }

    @PutMapping("/request-types/{id}")
    public RequestTypeResponse updateRequestType(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
                                                 @Valid @RequestBody SetupRequest.RequestTypeDetails details) {
        return RequestTypeResponse.from(setup.saveRequestType(ready(current.admin(jwt)), id, details));
    }

    private Caller ready(Caller caller) {
        mailroom.ensureReady(caller);
        return caller;
    }
}
