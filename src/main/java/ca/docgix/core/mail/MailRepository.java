package ca.docgix.core.mail;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Toujours chercher un courrier avec son organisation : un identifiant deviné ne doit rien donner. */
public interface MailRepository extends JpaRepository<Mail, UUID> {

    @EntityGraph(attributePaths = {"requestType", "department", "step"})
    List<Mail> findByOrganizationIdOrderByRegisteredAtDesc(UUID organizationId);

    Optional<Mail> findByIdAndOrganizationId(UUID id, UUID organizationId);

    /** Pour toute modification : deux agents sur le même courrier passent l'un après l'autre. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select m from Mail m where m.id = :id and m.organizationId = :organizationId")
    Optional<Mail> findForUpdate(UUID id, UUID organizationId);

    Optional<Mail> findByReferenceAndOrganizationId(String reference, UUID organizationId);

    /** Transmis à cette personne, ou à l'un de ses services sans que quelqu'un l'ait pris. */
    @EntityGraph(attributePaths = {"requestType", "department", "step"})
    @Query("""
            select m from Mail m
            where m.organizationId = :organizationId and m.forwardedAt is not null and m.completedAt is null
              and m.duplicateOf is null
              and (m.assigneeId = :accountId or (m.assigneeId is null and m.department.id in :departmentIds))
            order by m.dueOn, m.registeredAt""")
    List<Mail> inbox(UUID organizationId, UUID accountId, Collection<UUID> departmentIds);

    /** Les documents que cette personne a traités, le plus récent d'abord. */
    @EntityGraph(attributePaths = {"requestType", "department", "step"})
    @Query("""
            select m from Mail m
            where m.organizationId = :organizationId and m.duplicateOf is null
              and exists (select 1 from Stay s where s.mailId = m.id and s.endedBy = :accountId and s.department is not null)
            order by m.registeredAt desc""")
    List<Mail> handledBy(UUID organizationId, UUID accountId, Limit limit);

    /** Les organisations déposantes saisies à la main, faute d'être inscrites sur DocGix. */
    @Query("""
            select distinct m.depositorOrganization from Mail m
            where m.organizationId = :organizationId and m.depositorOrganization is not null
              and m.depositorOrganizationId is null
            order by m.depositorOrganization""")
    List<String> typedDepositorOrganizations(UUID organizationId);

    boolean existsByDuplicateOfId(UUID id);

    /** Le service qui reçoit d'habitude ce type de demande vient en premier. */
    @Query("""
            select m.department.id from Mail m
            where m.organizationId = :organizationId and m.requestType.id = :requestTypeId and m.department.active
            group by m.department.id order by count(m) desc""")
    List<UUID> usualDepartments(UUID organizationId, UUID requestTypeId, Limit limit);

    /** Ce que cette organisation a déposé dans d'autres : la seule recherche qui sort de l'organisation de l'appelant. */
    @EntityGraph(attributePaths = "requestType")
    List<Mail> findByDepositorOrganizationIdOrderByRegisteredAtDesc(UUID depositorOrganizationId);

    /**
     * Une organisation saisie à la main s'est inscrite depuis : ses anciens dépôts lui reviennent. Le nom tapé ne
     * prouve rien ; seule compte l'adresse vérifiée à laquelle le guichet l'a invitée.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update Mail m set m.depositorOrganizationId = :organizationId
            where m.depositorOrganizationId is null and m.organizationId <> :organizationId
              and exists (select 1 from OrganizationInvitation i
                          where i.email = :email and i.organizationId = m.organizationId
                            and lower(i.name) = lower(m.depositorOrganization))""")
    void claimDeposits(UUID organizationId, String email);
}
