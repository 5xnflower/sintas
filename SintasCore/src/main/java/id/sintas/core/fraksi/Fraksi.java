package id.sintas.core.fraksi;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * In-memory model for a single Faction, including member capacity, color, custom roles, and allies.
 */
public final class Fraksi {

    private final int id;
    private final String name;
    private final UUID leaderUuid;
    private final long createdAt;

    private volatile int maxMembers;
    private volatile String colorId;

    private final Map<UUID, String> members = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> memberRoles = new ConcurrentHashMap<>();
    private final Map<Integer, FactionRole> roles = new ConcurrentHashMap<>();
    private final Set<Integer> allies = ConcurrentHashMap.newKeySet();

    public Fraksi(int id, String name, UUID leaderUuid, long createdAt, int maxMembers, String colorId) {
        this.id = id;
        this.name = name;
        this.leaderUuid = leaderUuid;
        this.createdAt = createdAt;
        this.maxMembers = Math.max(1, maxMembers);
        this.colorId = (colorId == null || colorId.isBlank()) ? "gold" : colorId;
    }

    public int id() {
        return id;
    }

    public String name() {
        return name;
    }

    public UUID leaderUuid() {
        return leaderUuid;
    }

    public long createdAt() {
        return createdAt;
    }

    public int maxMembers() {
        return maxMembers;
    }

    public void setMaxMembers(int maxMembers) {
        this.maxMembers = Math.max(1, maxMembers);
    }

    public String colorId() {
        return colorId;
    }

    public void setColorId(String colorId) {
        this.colorId = (colorId == null || colorId.isBlank()) ? "gold" : colorId;
    }

    public Map<UUID, String> members() {
        return members;
    }

    public Map<UUID, Integer> memberRoles() {
        return memberRoles;
    }

    public Map<Integer, FactionRole> roles() {
        return roles;
    }

    public Set<Integer> allies() {
        return allies;
    }

    public String leaderName() {
        String n = members.get(leaderUuid);
        return (n != null && !n.isBlank()) ? n : "Unknown";
    }

    public boolean isLeader(UUID uuid) {
        return leaderUuid.equals(uuid);
    }

    public boolean isMember(UUID uuid) {
        return members.containsKey(uuid);
    }

    public boolean isAlly(int otherFraksiId) {
        return allies.contains(otherFraksiId);
    }

    public int size() {
        return members.size();
    }

    public FactionRole customRoleOf(UUID uuid) {
        Integer roleId = memberRoles.get(uuid);
        return roleId == null ? null : roles.get(roleId);
    }

    public String roleNameOf(UUID uuid) {
        if (isLeader(uuid)) {
            return "Leader";
        }
        FactionRole role = customRoleOf(uuid);
        return role != null ? role.name() : "Member";
    }

    public boolean hasPermission(UUID uuid, FactionPermission perm) {
        if (isLeader(uuid)) {
            return true;
        }
        FactionRole role = customRoleOf(uuid);
        return role != null && role.has(perm);
    }

    public int countMembersWithRole(int roleId) {
        int count = 0;
        for (Integer assigned : memberRoles.values()) {
            if (assigned != null && assigned == roleId) {
                count++;
            }
        }
        return count;
    }
}
