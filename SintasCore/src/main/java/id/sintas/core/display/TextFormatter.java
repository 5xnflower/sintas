package id.sintas.core.display;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parser teks terpadu untuk Scoreboard &amp; Tab List.
 * Mendukung MiniMessage (&lt;gradient&gt;, &lt;#hex&gt;, &lt;font:...&gt;), karakter Unicode/font custom,
 * serta kode warna legacy (&amp; / &sect; dan &amp;#RRGGBB).
 */
public final class TextFormatter {

    private static final MiniMessage MM = MiniMessage.miniMessage();
    private static final Pattern HEX_AMPERSAND = Pattern.compile("&#([0-9a-fA-F]{6})");
    private static final Pattern LEGACY_CODE = Pattern.compile("&([0-9a-fk-orA-FK-OR])");

    private TextFormatter() {
    }

    public static Component parse(String raw) {
        return parse(raw, TagResolver.empty());
    }

    public static Component parse(String raw, TagResolver resolver) {
        if (raw == null || raw.isEmpty()) {
            return Component.empty();
        }
        String converted = convertLegacyToMiniMessage(raw);
        try {
            return MM.deserialize(converted, resolver);
        } catch (RuntimeException ex) {
            return Component.text(raw);
        }
    }

    static String convertLegacyToMiniMessage(String input) {
        String s = input.indexOf('§') >= 0 ? input.replace('§', '&') : input;
        if (s.indexOf('&') < 0) {
            return s;
        }
        // Konversi &#RRGGBB -> <#RRGGBB>
        s = HEX_AMPERSAND.matcher(s).replaceAll("<#$1>");

        // Konversi &0..&f dan &k..&r -> tag MiniMessage
        Matcher matcher = LEGACY_CODE.matcher(s);
        if (!matcher.find()) {
            return s;
        }
        StringBuilder sb = new StringBuilder(s.length() + 16);
        do {
            char code = Character.toLowerCase(matcher.group(1).charAt(0));
            String tag = switch (code) {
                case '0' -> "<black>";
                case '1' -> "<dark_blue>";
                case '2' -> "<dark_green>";
                case '3' -> "<dark_aqua>";
                case '4' -> "<dark_red>";
                case '5' -> "<dark_purple>";
                case '6' -> "<gold>";
                case '7' -> "<gray>";
                case '8' -> "<dark_gray>";
                case '9' -> "<blue>";
                case 'a' -> "<green>";
                case 'b' -> "<aqua>";
                case 'c' -> "<red>";
                case 'd' -> "<light_purple>";
                case 'e' -> "<yellow>";
                case 'f' -> "<white>";
                case 'k' -> "<obf>";
                case 'l' -> "<bold>";
                case 'm' -> "<st>";
                case 'n' -> "<u>";
                case 'o' -> "<i>";
                case 'r' -> "<reset>";
                default -> matcher.group(0).toLowerCase(Locale.ROOT);
            };
            matcher.appendReplacement(sb, Matcher.quoteReplacement(tag));
        } while (matcher.find());
        matcher.appendTail(sb);
        return sb.toString();
    }
}
