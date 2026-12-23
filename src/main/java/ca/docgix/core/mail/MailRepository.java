package ca.docgix.core.mail;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Toujours chercher un courrier avec son organisation : un identifiant deviné ne doit rien donner. */
public interface MailRepository extends JpaRepository<Mail, UUID> {

    @EntityGraph(attributePaths = {"requestType", "department"})
    List<Mail> findByOrganizationIdOrderByRegisteredAtDesc(UUID organizationId);

    Optional<Mail> findByIdAndOrganizationId(UUID id, UUID organizationId);

    /** Pour toute modification : deux agents sur le même courrier passent l'un après l'autre. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select m from Mail m where m.id = :id and m.organizationId = :organizationId")
    Optional<Mail> findForUpdate(UUID id, UUID organizationId);

    Optional<Mail> findByReferenceAndOrganizationId(String reference, UUID organizationId);

    boolean existsByDuplicateOfId(UUID id);
}
