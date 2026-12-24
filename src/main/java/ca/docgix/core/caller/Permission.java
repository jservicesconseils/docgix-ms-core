package ca.docgix.core.caller;

import java.util.Arrays;
import java.util.Collection;
import java.util.EnumSet;
import java.util.Set;

/**
 * Les droits de docgix-ms-identity (Permission.java) qui servent ici. Un groupe
 * les donne, avec les menus où ils se trouvent.
 */
public enum Permission {
    STATISTICS_READ("statistics.read"),
    /** Le temps passé par chaque employé, en plus du reste. */
    STATISTICS_PEOPLE("statistics.people"),
    INBOX_COMPLETE("inbox.complete"),
    INBOX_ASSIGN("inbox.assign"),
    INBOX_FORWARD("inbox.forward"),
    INBOX_SIGN("inbox.sign"),
    FRONT_DESK_REGISTER("front-desk.register"),
    FRONT_DESK_RECEIPT("front-desk.receipt"),
    REGISTRY_READ("registry.read"),
    REGISTRY_CLASSIFY("registry.classify"),
    /** Agir sur tout document, même confié à quelqu'un d'autre, et le sortir de son circuit. */
    REGISTRY_FORWARD("registry.forward"),
    REGISTRY_MOVE("registry.move"),
    SCAN_ADD("scan.add"),
    /** Suivre ce que l'organisation a déposé dans d'autres. */
    DEPOSITS_READ("deposits.read"),
    SETTINGS_MANAGE("settings.manage"),
    USERS_READ("users.read"),
    USERS_INVITE("users.invite"),
    USERS_UPDATE("users.update");

    private final String key;

    Permission(String key) {
        this.key = key;
    }

    /** Les droits qui ne concernent pas ce service sont ignorés. */
    static Set<Permission> of(Collection<String> keys) {
        Set<Permission> permissions = EnumSet.noneOf(Permission.class);
        Arrays.stream(values()).filter(permission -> keys.contains(permission.key)).forEach(permissions::add);
        return permissions;
    }
}
