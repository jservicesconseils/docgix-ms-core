package ca.docgix.core.setup;

import ca.docgix.core.caller.Caller;
import ca.docgix.core.caller.CurrentCaller;
import ca.docgix.core.caller.Permission;
import ca.docgix.core.people.PeopleService;
import ca.docgix.core.people.Person;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/** Les réglages du bureau du courrier : lus par ceux qui ont un menu où ils servent, changés avec le droit SETTINGS_MANAGE. */
@RestController
@RequestMapping("/api/v1/mailroom")
public class SetupController {

    public record DepartmentResponse(UUID id, String name, boolean active) {

        static DepartmentResponse from(Department department) {
            return new DepartmentResponse(department.getId(), department.getName(), department.isActive());
        }
    }

    public record RequestTypeResponse(UUID id, String name, int processingDays, boolean active,
                                      List<RouteStepResponse> steps) {

        static RequestTypeResponse from(RequestType type, List<RouteStep> steps) {
            return new RequestTypeResponse(type.getId(), type.getName(), type.getProcessingDays(), type.isActive(),
                    steps.stream().map(RouteStepResponse::from).toList());
        }
    }

    public record RouteStepResponse(String action, UUID departmentId, String department, UUID assigneeId,
                                    String assignee, int days, boolean signature,
                                    boolean visibleToDepositor) {

        static RouteStepResponse from(RouteStep step) {
            return new RouteStepResponse(step.getAction(), step.getDepartment().getId(),
                    step.getDepartment().getName(), step.getAssigneeId(), step.getAssigneeName(), step.getDays(),
                    step.isSignature(), step.isVisibleToDepositor());
        }
    }

    public record ListItemResponse(UUID id, String name, String kind, boolean active) {

        static ListItemResponse from(ListItem item) {
            return new ListItemResponse(item.getId(), item.getName(), item.getKind(), item.isActive());
        }
    }

    public record MailroomResponse(List<DepartmentResponse> departments, List<RequestTypeResponse> requestTypes,
                                   List<ListItemResponse> channels, List<ListItemResponse> originals,
                                   List<ListItemResponse> movements, List<ListItemResponse> places,
                                   List<InboxCards.Card> cards, List<Person> people) {
    }

    private final SetupService setup;
    private final MailroomSetup mailroom;
    private final PeopleService people;
    private final InboxCards cards;
    private final CurrentCaller current;

    public SetupController(SetupService setup, MailroomSetup mailroom, PeopleService people, InboxCards cards,
                           CurrentCaller current) {
        this.setup = setup;
        this.mailroom = mailroom;
        this.people = people;
        this.cards = cards;
        this.current = current;
    }

    @GetMapping
    public MailroomResponse get(@AuthenticationPrincipal Jwt jwt) {
        Caller caller = ready(current.withAny(jwt, Permission.REGISTRY_READ,
                Permission.FRONT_DESK_REGISTER, Permission.SCAN_ADD, Permission.SETTINGS_MANAGE, Permission.USERS_READ));
        Map<MailroomList, List<ListItemResponse>> lists = setup.listItems(caller).stream().collect(
                Collectors.groupingBy(ListItem::getList, Collectors.mapping(ListItemResponse::from,
                        Collectors.toList())));
        List<RequestType> types = setup.requestTypes(caller);
        Map<UUID, List<RouteStep>> routes = setup.routes(types);
        return new MailroomResponse(
                setup.departments(caller).stream().map(DepartmentResponse::from).toList(),
                types.stream().map(type -> RequestTypeResponse.from(type, routes.getOrDefault(type.getId(), List.of())))
                        .toList(),
                lists.getOrDefault(MailroomList.CHANNELS, List.of()),
                lists.getOrDefault(MailroomList.ORIGINALS, List.of()),
                lists.getOrDefault(MailroomList.MOVEMENTS, List.of()),
                lists.getOrDefault(MailroomList.PLACES, List.of()), cards.list(caller), people.people(caller));
    }

    @PostMapping("/departments")
    @ResponseStatus(HttpStatus.CREATED)
    public DepartmentResponse addDepartment(@AuthenticationPrincipal Jwt jwt,
                                            @Valid @RequestBody SetupRequest.DepartmentDetails details) {
        return DepartmentResponse.from(setup.saveDepartment(ready(settingsManager(jwt)), null, details));
    }

    @PutMapping("/departments/{id}")
    public DepartmentResponse updateDepartment(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
                                               @Valid @RequestBody SetupRequest.DepartmentDetails details) {
        return DepartmentResponse.from(setup.saveDepartment(ready(settingsManager(jwt)), id, details));
    }

    @PostMapping("/request-types")
    @ResponseStatus(HttpStatus.CREATED)
    public RequestTypeResponse addRequestType(@AuthenticationPrincipal Jwt jwt,
                                              @Valid @RequestBody SetupRequest.RequestTypeDetails details) {
        RequestType type = setup.saveRequestType(ready(settingsManager(jwt)), null, details);
        return RequestTypeResponse.from(type, setup.route(type));
    }

    @PutMapping("/request-types/{id}")
    public RequestTypeResponse updateRequestType(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
                                                 @Valid @RequestBody SetupRequest.RequestTypeDetails details) {
        RequestType type = setup.saveRequestType(ready(settingsManager(jwt)), id, details);
        return RequestTypeResponse.from(type, setup.route(type));
    }

    @DeleteMapping("/departments/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteDepartment(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        setup.deleteDepartment(settingsManager(jwt), id);
    }

    @DeleteMapping("/request-types/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteRequestType(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        setup.deleteRequestType(settingsManager(jwt), id);
    }

    @PutMapping("/departments/{id}/members")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void setMembers(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody Set<UUID> accountIds) {
        people.setMembers(ready(settingsManager(jwt)), id, accountIds);
    }

    @PutMapping("/people/{id}/departments")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void setDepartments(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
                               @RequestBody Set<UUID> departmentIds) {
        Caller caller = current.withAny(jwt, Permission.SETTINGS_MANAGE, Permission.USERS_INVITE,
                Permission.USERS_UPDATE);
        people.setDepartments(ready(caller), id, departmentIds);
    }

    @PostMapping("/lists/{list}")
    @ResponseStatus(HttpStatus.CREATED)
    public ListItemResponse addListItem(@AuthenticationPrincipal Jwt jwt, @PathVariable MailroomList list,
                                        @Valid @RequestBody SetupRequest.ListItemDetails details) {
        return ListItemResponse.from(setup.saveListItem(ready(settingsManager(jwt)), list, null, details));
    }

    @PutMapping("/lists/{list}/{id}")
    public ListItemResponse updateListItem(@AuthenticationPrincipal Jwt jwt, @PathVariable MailroomList list,
                                           @PathVariable UUID id,
                                           @Valid @RequestBody SetupRequest.ListItemDetails details) {
        return ListItemResponse.from(setup.saveListItem(ready(settingsManager(jwt)), list, id, details));
    }

    @DeleteMapping("/lists/{list}/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteListItem(@AuthenticationPrincipal Jwt jwt, @PathVariable MailroomList list,
                               @PathVariable UUID id) {
        setup.deleteListItem(settingsManager(jwt), list, id);
    }

    /** Les cartes de « Mes documents » : toutes, dans l'ordre voulu. */
    @PutMapping("/cards")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void setCards(@AuthenticationPrincipal Jwt jwt, @RequestBody List<InboxCards.@Valid @NotNull Card> wanted) {
        cards.replace(ready(settingsManager(jwt)), wanted);
    }

    private Caller settingsManager(Jwt jwt) {
        return current.withAny(jwt, Permission.SETTINGS_MANAGE);
    }

    private Caller ready(Caller caller) {
        mailroom.ensureReady(caller);
        return caller;
    }
}
