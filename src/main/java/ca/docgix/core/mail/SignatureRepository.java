package ca.docgix.core.mail;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface SignatureRepository extends JpaRepository<Signature, UUID> {

    List<Signature> findByMailIdOrderByVersion(UUID mailId);

    List<Signature> findByMailIdAndVoidedAtIsNull(UUID mailId);
}
