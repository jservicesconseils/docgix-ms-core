package ca.docgix.core.mail;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/** Le code à six chiffres envoyé au signataire. Mêmes délais que BorderBridge. */
@Entity
@Table(name = "signature_codes")
public class SignatureCode {

    static final Duration LIFE = Duration.ofMinutes(10);
    static final Duration RESEND_AFTER = Duration.ofSeconds(45);
    private static final int MAX_ATTEMPTS = 5;

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final BCryptPasswordEncoder ENCODER = new BCryptPasswordEncoder();

    @Id
    private UUID id;

    @Column(nullable = false, updatable = false)
    private UUID mailId;

    @Column(nullable = false, updatable = false)
    private UUID accountId;

    @Column(nullable = false)
    private String codeHash;

    @Column(nullable = false)
    private Instant sentAt;

    @Column(nullable = false)
    private int attempts;

    protected SignatureCode() {
    }

    SignatureCode(UUID mailId, UUID accountId) {
        this.id = UUID.randomUUID();
        this.mailId = mailId;
        this.accountId = accountId;
    }

    static String random() {
        return "%06d".formatted(RANDOM.nextInt(1_000_000));
    }

    void renew(String code, Instant now) {
        this.codeHash = ENCODER.encode(code);
        this.sentAt = now;
        this.attempts = 0;
    }

    boolean isTooRecent(Instant now) {
        return now.isBefore(sentAt.plus(RESEND_AFTER));
    }

    boolean isUsable(Instant now) {
        return attempts < MAX_ATTEMPTS && now.isBefore(sentAt.plus(LIFE));
    }

    /** Compte l'essai, réussi ou non. */
    boolean accepts(String code) {
        attempts++;
        return ENCODER.matches(code, codeHash);
    }
}
