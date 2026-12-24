package ca.docgix.core.setup;

import ca.docgix.core.caller.Caller;
import ca.docgix.core.common.ApiException;
import ca.docgix.core.people.PeopleService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Les listes proposées au guichet. Les membres de chaque service sont gérés par {@link PeopleService}. */
@Service
public class SetupService {

    private static final int MAX_DAYS = 365;

    private final MailroomRepository mailrooms;
    private final DepartmentRepository departments;
    private final RequestTypeRepository requestTypes;
    private final ListItemRepository listItems;
    private final RouteStepRepository routes;
    private final PeopleService people;

    public SetupService(MailroomRepository mailrooms, DepartmentRepository departments,
                        RequestTypeRepository requestTypes, ListItemRepository listItems,
                        RouteStepRepository routes, PeopleService people) {
        this.mailrooms = mailrooms;
        this.departments = departments;
        this.requestTypes = requestTypes;
        this.listItems = listItems;
        this.routes = routes;
        this.people = people;
    }

    public List<Department> departments(Caller caller) {
        return departments.findByOrganizationIdOrderByName(caller.organizationId());
    }

    public List<RequestType> requestTypes(Caller caller) {
        return requestTypes.findByOrganizationIdOrderByName(caller.organizationId());
    }

    @Transactional
    public Department saveDepartment(Caller caller, UUID id, SetupRequest.DepartmentDetails details) {
        lock(caller);
        String name = details.name().trim();
        requireFreeName(id, departments.findByOrganizationIdAndNameIgnoreCase(caller.organizationId(), name),
                Department::getId);
        if (id == null) {
            return departments.save(new Department(caller.organizationId(), name));
        }
        Department department = departments.findByIdAndOrganizationId(id, caller.organizationId())
                .orElseThrow(ApiException::notFound);
        if (!details.active()) {
            requireOffRoute(id);
        }
        department.update(name, details.active());
        return department;
    }

    /** Un circuit ne peut pas mener à un service qui n'est plus proposé. */
    private void requireOffRoute(UUID departmentId) {
        if (routes.existsByDepartmentId(departmentId)) {
            throw ApiException.inARoute();
        }
    }

    @Transactional
    public RequestType saveRequestType(Caller caller, UUID id, SetupRequest.RequestTypeDetails details) {
        lock(caller);
        String name = details.name().trim();
        requireFreeName(id, requestTypes.findByOrganizationIdAndNameIgnoreCase(caller.organizationId(), name),
                RequestType::getId);
        List<SetupRequest.RouteStepDetails> steps = details.steps() == null ? List.of() : details.steps();
        int days = steps.isEmpty() ? details.processingDays()
                : steps.stream().mapToInt(SetupRequest.RouteStepDetails::days).sum();
        if (days > MAX_DAYS) {
            throw ApiException.routeTooLong();
        }
        RequestType type;
        if (id == null) {
            type = requestTypes.saveAndFlush(new RequestType(caller.organizationId(), name, days));
        } else {
            type = requestTypes.findByIdAndOrganizationId(id, caller.organizationId())
                    .orElseThrow(ApiException::notFound);
            type.update(name, days, details.active());
            requestTypes.flush();
            routes.deleteFor(id);
        }
        for (int position = 0; position < steps.size(); position++) {
            SetupRequest.RouteStepDetails step = steps.get(position);
            Department department = departments.findByIdAndOrganizationId(step.departmentId(), caller.organizationId())
                    .filter(Department::isActive).orElseThrow(ApiException::inactiveChoice);
            routes.save(new RouteStep(type, position, step.action().trim(), department,
                    step.assigneeId() == null ? null
                            : people.requireMember(caller, department.getId(), step.assigneeId()), step.days(), step.asksForSignature(),
                    step.isShown()));
        }
        return type;
    }

    /** Le circuit des documents de ce type ; vide s'ils se transmettent librement. */
    public List<RouteStep> route(RequestType type) {
        return routes.findByRequestTypeIdInOrderByPosition(List.of(type.getId()));
    }

    public Map<UUID, List<RouteStep>> routes(List<RequestType> types) {
        return routes.findByRequestTypeIdInOrderByPosition(types.stream().map(RequestType::getId).toList()).stream()
                .collect(Collectors.groupingBy(RouteStep::getRequestTypeId));
    }

    public List<ListItem> listItems(Caller caller) {
        return listItems.findByOrganizationIdOrderByName(caller.organizationId());
    }

    /** Un choix encore proposé. */
    public ListItem activeItem(Caller caller, MailroomList list, UUID id) {
        return listItems.findByIdAndOrganizationIdAndList(id, caller.organizationId(), list)
                .filter(ListItem::isActive).orElseThrow(ApiException::inactiveChoice);
    }

    @Transactional
    public ListItem saveListItem(Caller caller, MailroomList list, UUID id, SetupRequest.ListItemDetails details) {
        lock(caller);
        if (!list.accepts(details.kind())) {
            throw ApiException.inactiveChoice();
        }
        String name = details.name().trim();
        requireFreeName(id, listItems.findByOrganizationIdAndListAndNameIgnoreCase(caller.organizationId(), list,
                name), ListItem::getId);
        if (id == null) {
            return listItems.save(new ListItem(caller.organizationId(), list, name, details.kind()));
        }
        ListItem item = listItem(caller, list, id);
        if (!details.active()) {
            requireAnotherChoice(caller, item);
        }
        item.update(name, details.kind(), details.active());
        return item;
    }

    /** Rien à vérifier dans les courriers : ils gardent une copie du nom. */
    @Transactional
    public void deleteListItem(Caller caller, MailroomList list, UUID id) {
        lock(caller);
        ListItem item = listItem(caller, list, id);
        requireAnotherChoice(caller, item);
        listItems.delete(item);
    }

    @Transactional
    public void deleteDepartment(Caller caller, UUID id) {
        requireOffRoute(id);
        delete(departments, departments.findByIdAndOrganizationId(id, caller.organizationId()));
    }

    @Transactional
    public void deleteRequestType(Caller caller, UUID id) {
        delete(requestTypes, requestTypes.findByIdAndOrganizationId(id, caller.organizationId()));
    }

    /** La base refuse d'effacer ce qu'un courrier utilise : c'est elle qui tranche, même si un agent enregistre au même moment. */
    private static <T> void delete(JpaRepository<T, UUID> repository, Optional<T> found) {
        repository.delete(found.orElseThrow(ApiException::notFound));
        try {
            repository.flush();
        } catch (DataIntegrityViolationException e) {
            throw ApiException.inUse();
        }
    }

    private ListItem listItem(Caller caller, MailroomList list, UUID id) {
        return listItems.findByIdAndOrganizationIdAndList(id, caller.organizationId(), list)
                .orElseThrow(ApiException::notFound);
    }

    private void requireAnotherChoice(Caller caller, ListItem item) {
        if (item.getList().needsAChoice() && !listItems.existsByOrganizationIdAndListAndActiveTrueAndIdNot(
                caller.organizationId(), item.getList(), item.getId())) {
            throw ApiException.lastChoice();
        }
    }

    /** Évite que deux administrateurs créent le même nom au même moment, à une majuscule près. */
    private void lock(Caller caller) {
        mailrooms.findForUpdate(caller.organizationId()).orElseThrow(ApiException::notFound);
    }

    private static <T> void requireFreeName(UUID id, Optional<T> sameName, Function<T, UUID> idOf) {
        if (sameName.isPresent() && !idOf.apply(sameName.get()).equals(id)) {
            throw ApiException.nameAlreadyUsed();
        }
    }
}
