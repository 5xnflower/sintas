package id.sintas.core.command;

import id.sintas.core.SintasCore;
import id.sintas.core.skill.SkillManager;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

public final class SkillCommand implements CommandExecutor {

    private final SintasCore plugin;
    private final SkillManager skillManager;

    public SkillCommand(SintasCore plugin, SkillManager skillManager) {
        this.plugin = plugin;
        this.skillManager = skillManager;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {
        if (!(sender instanceof Player player)) {
            plugin.messages().send(sender, "player-only");
            return true;
        }
        skillManager.openSkillGui(player, true);
        return true;
    }
}
