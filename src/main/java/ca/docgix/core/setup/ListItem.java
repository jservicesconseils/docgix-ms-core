package ca.docgix.core.setup;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.UUID;

/** Un choix d'une {@link MailroomList}. */
@Entity
@Table(name = "list_items")
public class ListItem {

    @Id
    private UUID id;

    @Column(nullable = false, updatable = false)
    private UUID organizationId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private MailroomList list;

    @Column(nullable = false)
    private String name;

    private String kind;

    @Column(nullable = false)
    private boolean active;

    protected ListItem() {
    }

    ListItem(UUID organizationId, MailroomList list, String name, String kind) {
        this.id = UUID.randomUUID();
        this.organizationId = organizationId;
        this.list = list;
        this.name = name;
        this.kind = kind;
        this.active = true;
    }

    void update(String name, String kind, boolean active) {
        this.name = name;
        this.kind = kind;
        this.active = active;
    }

    public UUID getId() {
        return id;
    }

    public MailroomList getList() {
        return list;
    }

    public String getName() {
        return name;
    }

    public String getKind() {
        return kind;
    }

    public boolean isActive() {
        return active;
    }
}
