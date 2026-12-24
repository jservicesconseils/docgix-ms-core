package ca.docgix.core.mail;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface SavedSignatureRepository extends JpaRepository<SavedSignature, UUID> {
}
