package ca.docgix.core.mail;

import ca.docgix.core.scan.ScannedFile;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** Un document numérisé dont le courrier n'est pas encore enregistré. */
@Entity
@Table(name = "scan_drafts")
public class ScanDraft {

    @Id
    private UUID id;

    @Column(nullable = false, updatable = false)
    private UUID organizationId;

    @Column(nullable = false, updatable = false)
    private String storageKey;

    @Column(nullable = false, updatable = false)
    private long sizeBytes;

    @Column(nullable = false, updatable = false)
    private int pageCount;

    @Column(nullable = false, updatable = false)
    private String sha256;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    protected ScanDraft() {
    }

    ScanDraft(UUID organizationId, String storageKey, ScannedFile file, Instant now) {
        this.id = UUID.randomUUID();
        this.organizationId = organizationId;
        this.storageKey = storageKey;
        this.sizeBytes = file.content().length;
        this.pageCount = file.pageCount();
        this.sha256 = file.sha256();
        this.createdAt = now;
    }

    public UUID getId() {
        return id;
    }

    public String getStorageKey() {
        return storageKey;
    }

    public long getSizeBytes() {
        return sizeBytes;
    }

    public int getPageCount() {
        return pageCount;
    }

    public String getSha256() {
        return sha256;
    }
}
