package ca.docgix.core.mail;

import ca.docgix.core.caller.Caller;
import ca.docgix.core.scan.ScannedFile;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** Une copie numérisée, toujours en PDF. Jamais modifiée ni supprimée : la remplacer ajoute une version. */
@Entity
@Table(name = "mail_scans")
public class Scan {

    @Id
    private UUID id;

    @Column(nullable = false, updatable = false)
    private UUID mailId;

    @Column(nullable = false, updatable = false)
    private int version;

    @Column(nullable = false, updatable = false)
    private String storageKey;

    @Column(nullable = false, updatable = false)
    private long sizeBytes;

    @Column(nullable = false, updatable = false)
    private int pageCount;

    @Column(nullable = false, updatable = false)
    private String sha256;

    @Column(nullable = false, updatable = false)
    private Instant at;

    @Column(nullable = false, updatable = false)
    private UUID byId;

    @Column(nullable = false, updatable = false)
    private String byName;

    protected Scan() {
    }

    Scan(UUID mailId, int version, String storageKey, ScannedFile file, Caller by, Instant at) {
        this.id = UUID.randomUUID();
        this.mailId = mailId;
        this.version = version;
        this.storageKey = storageKey;
        this.sizeBytes = file.content().length;
        this.pageCount = file.pageCount();
        this.sha256 = file.sha256();
        this.at = at;
        this.byId = by.accountId();
        this.byName = by.fullName();
    }

    /** Le document numérisé avant l'enregistrement devient la première copie du courrier. */
    Scan(UUID mailId, int version, ScanDraft draft, Caller by, Instant at) {
        this.id = UUID.randomUUID();
        this.mailId = mailId;
        this.version = version;
        this.storageKey = draft.getStorageKey();
        this.sizeBytes = draft.getSizeBytes();
        this.pageCount = draft.getPageCount();
        this.sha256 = draft.getSha256();
        this.at = at;
        this.byId = by.accountId();
        this.byName = by.fullName();
    }

    public int getVersion() {
        return version;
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

    public Instant getAt() {
        return at;
    }

    public String getByName() {
        return byName;
    }
}
