package ca.docgix.core.setup;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.UUID;

/** Une carte en haut de « Mes documents ». L'organisation choisit les mots et l'ordre, DocGix compte. */
@Entity
@Table(name = "inbox_cards")
public class InboxCard {

    /**
     * Les documents comptés, dans l'ordre de départ. Une organisation a une carte de chaque
     * genre, sauf STEP : ce sont ses propres étapes, où chacun place ses documents.
     */
    public enum Kind {ALL, MINE, DEPARTMENT, LATE, HANDLED, STEP}

    @Id
    private UUID id;

    @Column(nullable = false, updatable = false)
    private UUID organizationId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private Kind kind;

    @Column(nullable = false)
    private int position;

    /** Nul : le mot de DocGix, dans la langue de chacun. */
    private String name;

    private String description;

    @Column(nullable = false)
    private boolean shown;

    protected InboxCard() {
    }

    InboxCard(UUID organizationId, Kind kind) {
        this.id = UUID.randomUUID();
        this.organizationId = organizationId;
        this.kind = kind;
    }

    void update(int position, String name, String description, boolean shown) {
        this.position = position;
        this.name = name;
        this.description = description;
        this.shown = shown;
    }

    public UUID getId() {
        return id;
    }

    public Kind getKind() {
        return kind;
    }

    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }

    public boolean isShown() {
        return shown;
    }
}
