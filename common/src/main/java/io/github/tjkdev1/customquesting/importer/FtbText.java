package io.github.tjkdev1.customquesting.importer;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.StringJoiner;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.jspecify.annotations.Nullable;

// Converts FTB Quests text to ours. FTB Quests reads a line as raw JSON text, as a line of its own such as
// {image:...} or {@pagebreak}, or else in its legacy markup of & codes, {substitutes} and \n. See
// dev.ftb.mods.ftbquests.util.TextUtils and dev.ftb.mods.ftblibrary.util.TextComponentParser.
final class FtbText {
    private static final Pattern UNICODE_ESCAPE = Pattern.compile("\\\\u([0-9a-fA-F]{4})");
    // What Markup reads as the start of a bullet or numbered item.
    private static final Pattern LIST_ITEM = Pattern.compile("(- |\\d{1,9}\\. ).*");
    private static final Set<String> IMAGE_KEYS = Set.of("image", "width");
    private static final int DEFAULT_IMAGE_WIDTH = 100;

    private FtbText() {}

    private sealed interface Piece {
        record Text(String text, boolean bold, boolean italic) implements Piece {}

        record Image(ResourceLocation path, int width) implements Piece {}
    }

    // Each line becomes a line of the description, so a blank line still separates paragraphs.
    static String markup(List<String> lines, HolderLookup.Provider registries, Consumer<String> problems) {
        var out = new StringJoiner("\n");
        for (String line : lines) {
            var markup = new StringBuilder();
            boolean afterStars = false;
            for (Piece piece : merge(pieces(line, registries, problems))) {
                afterStars = switch (piece) {
                    case Piece.Image image -> {
                        markup.append("<image:")
                                .append(image.path())
                                .append(" width=")
                                .append(image.width())
                                .append('>');
                        yield false;
                    }
                    case Piece.Text text -> appendEmphasized(markup, text, afterStars, problems);
                };
            }
            out.add(markup);
        }
        String description = out.toString();
        // FTB Quests shows such a line as written, and the line after it on a line of its own.
        if (description.lines().anyMatch(line -> LIST_ITEM.matcher(line).matches())) {
            problems.accept("line starting with - or a number became a list item, which the next line joins");
        }
        return description;
    }

    // Titles and subtitles show as written, without markup.
    static String plain(String line, HolderLookup.Provider registries, Consumer<String> problems) {
        var out = new StringBuilder();
        for (Piece piece : pieces(line, registries, problems)) {
            switch (piece) {
                case Piece.Image image -> problems.accept("image " + image.path() + " dropped");
                case Piece.Text text -> {
                    if (text.bold() || text.italic()) {
                        problems.accept("bold and italic dropped");
                    }
                    out.append(text.text());
                }
            }
        }
        return out.toString();
    }

    private static List<Piece> pieces(String line, HolderLookup.Provider registries, Consumer<String> problems) {
        String trimmed = line.trim();
        if (trimmed.equals("{@pagebreak}")) {
            problems.accept("page break became a blank line");
            return List.of();
        }
        boolean json = (trimmed.startsWith("{") && trimmed.endsWith("}"))
                || (trimmed.startsWith("[") && trimmed.endsWith("]"));
        if (json && !trimmed.startsWith("{image:") && !trimmed.startsWith("{open_url:")) {
            // FTB Quests' own item, fluid and image lines are JSON objects with this key.
            if (trimmed.contains("\"ftb:custom\"")) {
                problems.accept("FTB Quests content line dropped: " + trimmed);
                return List.of();
            }
            try {
                Component component = Component.Serializer.fromJson(unescape(trimmed), registries);
                if (component != null) {
                    problems.accept("raw JSON text lost its formatting");
                    return List.of(new Piece.Text(component.getString(), false, false));
                }
            } catch (RuntimeException notJson) {
                // A whole-line {translation.key} lands here too. Read as legacy markup, either keeps its words.
            }
        }
        return legacy(unescape(line), false, false, problems);
    }

    private static String unescape(String text) {
        return UNICODE_ESCAPE
                .matcher(text)
                .replaceAll(
                        match -> Matcher.quoteReplacement(String.valueOf((char) Integer.parseInt(match.group(1), 16))));
    }

    // As in FTB Library's TextComponentParser, a character right after \ is literal even when that \ is itself
    // escaped, and a \ that isn't escaped is dropped.
    private static List<Piece> legacy(String raw, boolean bold, boolean italic, Consumer<String> problems) {
        String text = raw.replace("\\n", "\n");
        if (text.indexOf('{') < 0 && text.indexOf('&') < 0 && text.indexOf('§') < 0) {
            return text.isEmpty() ? List.of() : List.of(new Piece.Text(text, bold, italic));
        }
        var pieces = new ArrayList<Piece>();
        var run = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            boolean escaped = i > 0 && text.charAt(i - 1) == '\\';
            if (!escaped && (c == '&' || c == '§') && i + 1 < text.length()) {
                flush(pieces, run, bold, italic);
                char code = text.charAt(++i);
                switch (code) {
                    // FTB Quests shows an error for the line instead; the author meant the & as text.
                    case ' ' -> {
                        run.append(c).append(' ');
                        problems.accept(c + " before a space kept as text");
                    }
                    case 'l' -> bold = true;
                    case 'o' -> italic = true;
                    case 'r' -> {
                        bold = false;
                        italic = false;
                    }
                    case '#' -> {
                        i += "RRGGBB".length();
                        problems.accept("colors dropped");
                    }
                    default -> problems.accept("& codes other than &l, &o and &r dropped");
                }
            } else if (!escaped && c == '{') {
                flush(pieces, run, bold, italic);
                int end = text.indexOf('}', i);
                end = end < 0 ? text.length() : end;
                pieces.addAll(substitute(text.substring(i + 1, end), bold, italic, problems));
                i = end;
            } else if (c != '\\' || escaped) {
                run.append(c);
            }
        }
        flush(pieces, run, bold, italic);
        return pieces;
    }

    private static void flush(List<Piece> pieces, StringBuilder run, boolean bold, boolean italic) {
        if (!run.isEmpty()) {
            pieces.add(new Piece.Text(run.toString(), bold, italic));
            run.setLength(0);
        }
    }

    // Substitutes are {image:id width:N ...}, {open_url:url text:words} or a translation key.
    private static List<Piece> substitute(String content, boolean bold, boolean italic, Consumer<String> problems) {
        Map<String, String> properties = properties(content);
        String image = properties.get("image");
        if (image != null) {
            ResourceLocation path = ResourceLocation.tryParse(image);
            Integer width = width(properties.getOrDefault("width", String.valueOf(DEFAULT_IMAGE_WIDTH)));
            if (path == null || width == null) {
                problems.accept("image dropped: {" + content + "}");
                return List.of();
            }
            if (!IMAGE_KEYS.containsAll(properties.keySet())) {
                problems.accept("image " + path + " kept only its width");
            }
            return List.of(new Piece.Image(path, width));
        }
        if (properties.containsKey("open_url")) {
            problems.accept("link to " + properties.get("open_url") + " became plain text");
            return legacy(properties.getOrDefault("text", ""), bold, italic, problems);
        }
        problems.accept("translation key {" + content + "} kept as text");
        return List.of(new Piece.Text(content, bold, italic));
    }

    // Follows dev.ftb.mods.ftblibrary.util.StringUtils.splitProperties.
    private static Map<String, String> properties(String content) {
        Map<String, String> properties = new LinkedHashMap<>();
        if (content.indexOf(':') < 0) {
            return properties;
        }
        for (String property : content.split(" ", -1)) {
            if (!property.isEmpty()) {
                String[] keyValue = property.split(":", 2);
                properties.put(keyValue[0], keyValue.length == 2 ? keyValue[1].replace("%20", " ") : "");
            }
        }
        return properties;
    }

    private static @Nullable Integer width(String text) {
        try {
            int width = Integer.parseInt(text);
            return width > 0 ? width : null;
        } catch (NumberFormatException notANumber) {
            return null;
        }
    }

    private static List<Piece> merge(List<Piece> pieces) {
        var merged = new ArrayList<Piece>();
        for (Piece piece : pieces) {
            if (piece instanceof Piece.Text text
                    && !merged.isEmpty()
                    && merged.getLast() instanceof Piece.Text last
                    && last.bold() == text.bold()
                    && last.italic() == text.italic()) {
                merged.set(merged.size() - 1, new Piece.Text(last.text() + text.text(), text.bold(), text.italic()));
            } else {
                merged.add(piece);
            }
        }
        return merged;
    }

    // Stars open only before a character other than whitespace and close only after one, so the whitespace at either
    // end of a run goes outside them. Stars that close one run and open the next with nothing between make a run of
    // 4 or more, or one that closes and opens at once, which the markup shows as written; so the second run loses its
    // emphasis instead. Returns whether out now ends with closing stars.
    private static boolean appendEmphasized(
            StringBuilder out, Piece.Text text, boolean afterStars, Consumer<String> problems) {
        String value = text.text();
        String stars = text.bold() ? (text.italic() ? "***" : "**") : (text.italic() ? "*" : "");
        int start = 0;
        int end = value.length();
        while (start < end && Character.isWhitespace(value.charAt(start))) {
            start++;
        }
        while (end > start && Character.isWhitespace(value.charAt(end - 1))) {
            end--;
        }
        if (!stars.isEmpty() && afterStars && start == 0 && end > 0) {
            problems.accept("bold or italic that changes with no space between dropped");
            stars = "";
        }
        if (stars.isEmpty() || start == end) {
            appendEscaped(out, value);
            return false;
        }
        appendEscaped(out, value.substring(0, start));
        out.append(stars);
        appendEscaped(out, value.substring(start, end));
        out.append(stars);
        appendEscaped(out, value.substring(end));
        return end == value.length();
    }

    private static void appendEscaped(StringBuilder out, String text) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '*' || c == '<' || c == '\\') {
                out.append('\\');
            }
            out.append(c);
        }
    }
}
