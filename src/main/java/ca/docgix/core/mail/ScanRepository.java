package ca.docgix.core.mail;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ScanRepository extends JpaRepository<Scan, UUID> {

    List<Scan> findByMailIdOrderByVersionDesc(UUID mailId);

    Optional<Scan> findByMailIdAndVersion(UUID mailId, int version);
}
