package ca.docgix.core.mail;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** La signature d'une personne, prête à être appliquée. Elle seule peut la voir et s'en servir. */
@Entity
@Table(name = "saved_signatures")
public class SavedSignature {

    @Id
    private UUID accountId;

    /** PNG. */
    @Column(nullable = false)
    private byte[] image;

    @Column(nullable = false)
    private Instant savedAt;

    protected SavedSignature() {
    }

    SavedSignature(UUID accountId, byte[] image, Instant now) {
        this.accountId = accountId;
        this.image = image;
        this.savedAt = now;
    }

    public byte[] getImage() {
        return image;
    }

    public Instant getSavedAt() {
        return savedAt;
    }
}
