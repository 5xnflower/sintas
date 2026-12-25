package id.sintas.core.fraksi;

import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Material;

/**
 * Color preset for a faction's nametag and scoreboard display.
 */
public record FactionColor(
        String id,
        String displayName,
        TextColor textColor,
        NamedTextColor namedColor,
        Material icon,
        String hex
) {
}
