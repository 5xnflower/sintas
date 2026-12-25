package id.sintas.core.config;

import id.sintas.core.display.TextFormatter;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;

/**
 * Config-backed message loader using TextFormatter (MiniMessage, hex, custom fonts, legacy &amp;).
 */
public final class Messages {

    private final FileConfiguration config;
    private final String prefix;

    public Messages(FileConfiguration config) {
        this.config = config;
        this.prefix = config.getString("prefix", "");
    }

    public String prefix() {
        return prefix;
    }

    public Component get(String key) {
        return get(key, TagResolver.empty());
    }

    public Component get(String key, TagResolver... resolvers) {
        String raw = config.getString("messages." + key, "<red>Missing message: " + key + "</red>");
        return TextFormatter.parse(prefix + raw, TagResolver.resolver(resolvers));
    }

    public Component getRaw(String key, TagResolver... resolvers) {
        String raw = config.getString("messages." + key, "<red>Missing message: " + key + "</red>");
        return TextFormatter.parse(raw, TagResolver.resolver(resolvers));
    }

    public void send(CommandSender target, String key) {
        send(target, key, TagResolver.empty());
    }

    public void send(CommandSender target, String key, TagResolver... resolvers) {
        target.sendMessage(get(key, resolvers));
    }

    /** Send without the chat prefix (for clean multi-line list entries). */
    public void sendRaw(CommandSender target, String key, TagResolver... resolvers) {
        target.sendMessage(getRaw(key, resolvers));
    }

    /** Send via action bar to avoid chat spam. */
    public void actionBar(Player target, String key) {
        actionBar(target, key, TagResolver.empty());
    }

    /** Send via action bar with placeholders. */
    public void actionBar(Player target, String key, TagResolver... resolvers) {
        String raw = config.getString("messages." + key, "");
        if (!raw.isEmpty()) {
            target.sendActionBar(TextFormatter.parse(raw, TagResolver.resolver(resolvers)));
        }
    }
}
