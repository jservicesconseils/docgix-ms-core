package ca.docgix.core.people;

import ca.docgix.core.caller.Caller;
import ca.docgix.core.caller.Colleague;
import ca.docgix.core.caller.IdentityClient;
import ca.docgix.core.common.ApiException;
import ca.docgix.core.setup.DepartmentRepository;
import ca.docgix.core.setup.MailroomRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Les personnes de chaque service (DFD-24). Les comptes, eux, sont gérés par docgix-ms-identity. */
@Service
public class PeopleService {

    private final IdentityClient identity;
    private final DepartmentMemberRepository members;
    private final DepartmentRepository departments;
    private final MailroomRepository mailrooms;
    private final TransactionTemplate transaction;

    public PeopleService(IdentityClient identity, DepartmentMemberRepository members,
                         DepartmentRepository departments, MailroomRepository mailrooms,
                         TransactionTemplate transaction) {
        this.identity = identity;
        this.members = members;
        this.departments = departments;
        this.mailrooms = mailrooms;
        this.transaction = transaction;
    }

    /** Les comptes désactivés n'y sont pas : on ne peut plus rien leur confier. */
    public List<Person> people(Caller caller) {
        Map<UUID, List<UUID>> departmentsOf = members.findByOrganizationId(caller.organizationId()).stream()
                .collect(Collectors.groupingBy(DepartmentMember::getAccountId,
                        Collectors.mapping(DepartmentMember::getDepartmentId, Collectors.toList())));
        return identity.directory(caller.token()).stream().filter(colleague -> !colleague.isDisabled())
                .map(colleague -> new Person(colleague.id(), colleague.fullName(), colleague.jobTitle(),
                        departmentsOf.getOrDefault(colleague.id(), List.of())))
                .toList();
    }

    public Set<UUID> departmentsOf(Caller caller) {
        return members.findByOrganizationIdAndAccountId(caller.organizationId(), caller.accountId()).stream()
                .map(DepartmentMember::getDepartmentId).collect(Collectors.toSet());
    }

    public List<UUID> membersOf(Caller caller, UUID departmentId) {
        return members.findByOrganizationIdAndDepartmentId(caller.organizationId(), departmentId).stream()
                .map(DepartmentMember::getAccountId).toList();
    }

    /** La personne choisie pour traiter un courrier : active, et du bon service. */
    public Colleague requireMember(Caller caller, UUID departmentId, UUID accountId) {
        return findMember(caller, departmentId, accountId).orElseThrow(ApiException::notAMember);
    }

    public Optional<Colleague> findMember(Caller caller, UUID departmentId, UUID accountId) {
        return identity.directory(caller.token()).stream()
                .filter(colleague -> colleague.id().equals(accountId) && !colleague.isDisabled())
                .filter(colleague -> members.existsByDepartmentIdAndAccountId(departmentId, accountId))
                .findFirst();
    }

    public void setMembers(Caller admin, UUID departmentId, Set<UUID> accountIds) {
        requireDepartments(admin, Set.of(departmentId));
        requireColleagues(admin, accountIds);
        transaction.executeWithoutResult(status -> {
            lock(admin);
            replace(members.findByOrganizationIdAndDepartmentId(admin.organizationId(), departmentId), accountIds,
                    DepartmentMember::getAccountId,
                    accountId -> new DepartmentMember(admin.organizationId(), departmentId, accountId));
        });
    }

    public void setDepartments(Caller admin, UUID accountId, Set<UUID> departmentIds) {
        requireDepartments(admin, departmentIds);
        requireColleagues(admin, Set.of(accountId));
        transaction.executeWithoutResult(status -> {
            lock(admin);
            replace(members.findByOrganizationIdAndAccountId(admin.organizationId(), accountId), departmentIds,
                    DepartmentMember::getDepartmentId,
                    departmentId -> new DepartmentMember(admin.organizationId(), departmentId, accountId));
        });
    }

    private void replace(List<DepartmentMember> current, Set<UUID> wanted, Function<DepartmentMember, UUID> key,
                         Function<UUID, DepartmentMember> create) {
        Set<UUID> missing = new HashSet<>(wanted);
        for (DepartmentMember member : current) {
            if (!missing.remove(key.apply(member))) {
                members.delete(member);
            }
        }
        missing.forEach(id -> members.save(create.apply(id)));
    }

    private void requireDepartments(Caller admin, Set<UUID> ids) {
        for (UUID id : ids) {
            departments.findByIdAndOrganizationId(id, admin.organizationId()).orElseThrow(ApiException::notFound);
        }
    }

    private void requireColleagues(Caller admin, Set<UUID> ids) {
        Set<UUID> known = identity.directory(admin.token()).stream().map(Colleague::id).collect(Collectors.toSet());
        if (!known.containsAll(ids)) {
            throw ApiException.notFound();
        }
    }

    /** Deux administrateurs qui changent les mêmes personnes passent l'un après l'autre. */
    private void lock(Caller admin) {
        mailrooms.findForUpdate(admin.organizationId()).orElseThrow(ApiException::notFound);
    }
}
