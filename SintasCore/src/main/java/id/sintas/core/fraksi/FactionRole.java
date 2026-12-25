package id.sintas.core.fraksi;

import java.util.EnumSet;
import java.util.Set;

/**
 * A leader-defined custom role inside a faction.
 */
public final class FactionRole {

    private final int id;
    private final int fraksiId;
    private final String name;
    private final Set<FactionPermission> permissions;
    private final long createdAt;

    public FactionRole(int id, int fraksiId, String name, Set<FactionPermission> permissions, long createdAt) {
        this.id = id;
        this.fraksiId = fraksiId;
        this.name = name;
        this.permissions = permissions == null || permissions.isEmpty()
                ? EnumSet.noneOf(FactionPermission.class)
                : EnumSet.copyOf(permissions);
        this.createdAt = createdAt;
    }

    public int id() {
        return id;
    }

    public int fraksiId() {
        return fraksiId;
    }

    public String name() {
        return name;
    }

    public Set<FactionPermission> permissions() {
        return permissions;
    }

    public long createdAt() {
        return createdAt;
    }

    public boolean has(FactionPermission permission) {
        return permissions.contains(permission);
    }

    public boolean toggle(FactionPermission permission) {
        if (permissions.contains(permission)) {
            permissions.remove(permission);
            return false;
        }
        permissions.add(permission);
        return true;
    }
}
