package ca.docgix.core.setup;

import ca.docgix.core.caller.Caller;
import ca.docgix.core.common.ApiException;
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

    public SetupService(MailroomRepository mailrooms, DepartmentRepository departments,
                        RequestTypeRepository requestTypes) {
        this.mailrooms = mailrooms;
        this.departments = departments;
        this.requestTypes = requestTypes;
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
