package ca.docgix.core.setup;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.util.Optional;
import java.util.UUID;

public interface MailroomRepository extends JpaRepository<Mailroom, UUID> {

    boolean existsByReferencePrefix(String referencePrefix);

    /** Bloque les autres enregistrements de la même organisation jusqu'à la fin de la transaction. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select m from Mailroom m where m.organizationId = :organizationId")
    Optional<Mailroom> findForUpdate(UUID organizationId);
}
