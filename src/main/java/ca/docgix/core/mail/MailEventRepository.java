package ca.docgix.core.mail;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface MailEventRepository extends JpaRepository<MailEvent, UUID> {

    List<MailEvent> findByMailIdOrderByAtDesc(UUID mailId);
}
