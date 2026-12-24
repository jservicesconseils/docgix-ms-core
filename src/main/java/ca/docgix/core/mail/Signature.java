package ca.docgix.core.mail;

import ca.docgix.core.caller.Caller;
import ca.docgix.core.signature.SignatureInk;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** Une signature électronique : qui, quand, et sur quelle version du document. */
@Entity
@Table(name = "signatures")
public class Signature {

    /** D'où la personne a signé. {@code userAgent} vient du navigateur : un indice, pas une preuve. */
    public record Origin(String ip, String userAgent) {

        public Origin {
            userAgent = userAgent == null ? null : userAgent.substring(0, Math.min(300, userAgent.length()));
        }
    }

    @Id
    private UUID id;

    @Column(nullable = false, updatable = false)
    private UUID mailId;

    @Column(nullable = false, updatable = false)
    private int signedVersion;

    @Column(name = "signed_sha256", nullable = false, updatable = false)
    private String signedSha256;

    @Column(nullable = false, updatable = false)
    private int version;

    @Column(updatable = false)
    private Integer routePosition;

    @Column(nullable = false, updatable = false)
    private UUID accountId;

    @Column(nullable = false, updatable = false)
    private String signerName;

    @Column(updatable = false)
    private String jobTitle;

    @Column(nullable = false, updatable = false)
    private String email;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private SignatureInk.Method method;

    @Column(updatable = false)
    private String ip;

    @Column(updatable = false)
    private String userAgent;

    @Column(nullable = false, updatable = false)
    private Instant signedAt;

    private Instant voidedAt;

    protected Signature() {
    }

    Signature(UUID mailId, Scan signed, int version, Integer routePosition, Caller signer, SignatureInk.Method method,
              Origin origin, Instant now) {
        this.id = UUID.randomUUID();
        this.mailId = mailId;
        this.signedVersion = signed.getVersion();
        this.signedSha256 = signed.getSha256();
        this.version = version;
        this.routePosition = routePosition;
        this.accountId = signer.accountId();
        this.signerName = signer.fullName();
        this.jobTitle = signer.jobTitle();
        this.email = signer.email();
        this.method = method;
        this.ip = origin.ip();
        this.userAgent = origin.userAgent();
        this.signedAt = now;
    }

    void cancel(Instant now) {
        this.voidedAt = now;
    }

    public int getSignedVersion() {
        return signedVersion;
    }

    public int getVersion() {
        return version;
    }

    public Integer getRoutePosition() {
        return routePosition;
    }

    public String getSignerName() {
        return signerName;
    }

    public String getJobTitle() {
        return jobTitle;
    }

    public Instant getSignedAt() {
        return signedAt;
    }

    public boolean isVoided() {
        return voidedAt != null;
    }
}
