package ca.docgix.core.setup;

import ca.docgix.core.caller.Caller;
import ca.docgix.core.common.ApiException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

/** Les listes proposées au guichet. Les membres de chaque service viendront avec DFD-24. */
@Service
public class SetupService {

    private final MailroomRepository mailrooms;
    private final DepartmentRepository departments;
    private final RequestTypeRepository requestTypes;
    private final ListItemRepository listItems;

    public SetupService(MailroomRepository mailrooms, DepartmentRepository departments,
                        RequestTypeRepository requestTypes, ListItemRepository listItems) {
        this.mailrooms = mailrooms;
        this.departments = departments;
        this.requestTypes = requestTypes;
        this.listItems = listItems;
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
        department.update(name, details.active());
        return department;
    }

    @Transactional
    public RequestType saveRequestType(Caller caller, UUID id, SetupRequest.RequestTypeDetails details) {
        lock(caller);
        String name = details.name().trim();
        requireFreeName(id, requestTypes.findByOrganizationIdAndNameIgnoreCase(caller.organizationId(), name),
                RequestType::getId);
        if (id == null) {
            return requestTypes.save(new RequestType(caller.organizationId(), name, details.processingDays()));
        }
        RequestType type = requestTypes.findByIdAndOrganizationId(id, caller.organizationId())
                .orElseThrow(ApiException::notFound);
        type.update(name, details.processingDays(), details.active());
        return type;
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
