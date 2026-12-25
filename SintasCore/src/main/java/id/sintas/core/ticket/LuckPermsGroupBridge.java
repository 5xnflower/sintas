package id.sintas.core.ticket;

import net.luckperms.api.LuckPerms;
import net.luckperms.api.LuckPermsProvider;
import net.luckperms.api.node.types.InheritanceNode;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Logger;

/**
 * Bridge terisolasi ke LuckPerms API agar SintasCore tetap aman dimuat tanpa LuckPerms.
 */
public final class LuckPermsGroupBridge {

    private LuckPermsGroupBridge() {
    }

    public static CompletableFuture<Boolean> addParentGroup(UUID uuid, String groupName, Logger log) {
        try {
            LuckPerms lp = LuckPermsProvider.get();
            InheritanceNode node = InheritanceNode.builder(groupName).build();
            return lp.getUserManager().modifyUser(uuid, user -> user.data().add(node))
                    .thenApply(v -> true)
                    .exceptionally(ex -> {
                        log.warning("Failed to add LuckPerms group '" + groupName + "' for " + uuid + ": " + ex.getMessage());
                        return false;
                    });
        } catch (RuntimeException ex) {
            log.warning("LuckPerms API error adding group '" + groupName + "' for " + uuid + ": " + ex.getMessage());
            return CompletableFuture.completedFuture(false);
        }
    }

    public static CompletableFuture<Boolean> removeParentGroup(UUID uuid, String groupName, Logger log) {
        try {
            LuckPerms lp = LuckPermsProvider.get();
            InheritanceNode node = InheritanceNode.builder(groupName).build();
            return lp.getUserManager().modifyUser(uuid, user -> user.data().remove(node))
                    .thenApply(v -> true)
                    .exceptionally(ex -> {
                        log.warning("Failed to remove LuckPerms group '" + groupName + "' for " + uuid + ": " + ex.getMessage());
                        return false;
                    });
        } catch (RuntimeException ex) {
            log.warning("LuckPerms API error removing group '" + groupName + "' for " + uuid + ": " + ex.getMessage());
            return CompletableFuture.completedFuture(false);
        }
    }
}
