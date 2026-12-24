package ca.docgix.core.mail;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.util.Optional;
import java.util.UUID;

public interface SignatureCodeRepository extends JpaRepository<SignatureCode, UUID> {

    Optional<SignatureCode> findByMailIdAndAccountId(UUID mailId, UUID accountId);

    /** Renvoie 0 si le code a déjà servi. */
    @Modifying
    @Query("delete from SignatureCode c where c.mailId = :mailId and c.accountId = :accountId")
    int use(UUID mailId, UUID accountId);

    /** Un code demandé pour une version ne sert pas à signer la suivante. */
    @Modifying
    @Query("delete from SignatureCode c where c.mailId = :mailId")
    void cancel(UUID mailId);
}
