package io.github.tjkdev1.customquesting.importer;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.regex.Pattern;
import net.minecraft.nbt.ByteArrayTag;
import net.minecraft.nbt.ByteTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.nbt.LongTag;
import net.minecraft.nbt.NumericTag;
import net.minecraft.nbt.ShortTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import org.jspecify.annotations.Nullable;

// Reads the SNBT that FTB Quests writes through FTB Library, which vanilla's TagParser rejects: a newline separates
// entries like a comma, true and false are bytes, a line starting with // or # is a comment, and a number without a
// suffix that isn't an int is a double. Follows dev.ftb.mods.ftblibrary.snbt.SNBTParser.
final class SnbtReader {
    // NbtAccounter's limit for vanilla NBT.
    private static final int MAX_DEPTH = 512;
    private static final Pattern INTEGER = Pattern.compile("[-+]?\\d+");
    private static final Pattern DECIMAL = Pattern.compile("[-+]?(?:\\d+\\.?\\d*|\\.\\d+)(?:[eE][-+]?\\d+)?");

    private final String text;
    private int position;

    private int depth;

    private SnbtReader(String text) {
        this.text = text;
    }

    static CompoundTag read(String file) {
        var text = new StringBuilder();
        file.lines().forEach(line -> {
            String trimmed = line.trim();
            if (!trimmed.startsWith("//") && !trimmed.startsWith("#")) {
                text.append(line);
            }
            text.append('\n');
        });
        var reader = new SnbtReader(text.toString());
        if (reader.readTag(reader.nextNonSpace()) instanceof CompoundTag compound) {
            return compound;
        }
        throw new IllegalArgumentException("The file doesn't start with {");
    }

    private char next() {
        if (position >= text.length()) {
            throw new IllegalArgumentException("The file ends inside a value");
        }
        return text.charAt(position++);
    }

    private char nextNonSpace() {
        char c = next();
        while (c <= ' ') {
            c = next();
        }
        return c;
    }

    private Tag readTag(char first) {
        return switch (first) {
            case '{', '[' -> {
                if (++depth > MAX_DEPTH) {
                    throw error("Nested deeper than " + MAX_DEPTH + " levels");
                }
                Tag tag = first == '{' ? readCompound() : readCollection();
                depth--;
                yield tag;
            }
            case '"', '\'' -> StringTag.valueOf(readQuoted(first));
            default -> {
                String word = readWord();
                yield switch (word) {
                    case "true" -> ByteTag.ONE;
                    case "false" -> ByteTag.ZERO;
                    default -> number(word);
                };
            }
        };
    }

    private CompoundTag readCompound() {
        var compound = new CompoundTag();
        while (true) {
            char c = nextNonSpace();
            if (c == '}') {
                return compound;
            }
            if (c == ',') {
                continue;
            }
            String key = c == '"' || c == '\'' ? readQuoted(c) : readWord();
            char separator = nextNonSpace();
            if (separator != ':' && separator != '=') {
                throw error("Expected : after " + key + ", found " + separator);
            }
            compound.put(key, readTag(nextNonSpace()));
        }
    }

    private Tag readCollection() {
        int start = position;
        char type = Character.toLowerCase(nextNonSpace());
        if (nextNonSpace() == ';' && (type == 'i' || type == 'l' || type == 'b')) {
            return readArray(type);
        }
        position = start;
        var list = new ListTag();
        while (true) {
            char c = nextNonSpace();
            if (c == ']') {
                return list;
            }
            if (c == ',') {
                continue;
            }
            if (!list.addTag(list.size(), readTag(c))) {
                throw error("A list mixes values of different types");
            }
        }
    }

    private Tag readArray(char type) {
        List<Long> values = new ArrayList<>();
        while (true) {
            char c = nextNonSpace();
            if (c == ']') {
                break;
            }
            if (c == ',') {
                continue;
            }
            if (!(readTag(c) instanceof NumericTag number)) {
                throw error("An array holds something other than a number");
            }
            values.add(number.getAsLong());
        }
        return switch (type) {
            case 'i' -> new IntArrayTag(values.stream().mapToInt(Long::intValue).toArray());
            case 'l' ->
                new LongArrayTag(values.stream().mapToLong(Long::longValue).toArray());
            default -> new ByteArrayTag(values.stream().map(Long::byteValue).toList());
        };
    }

    private String readWord() {
        int start = position - 1;
        while (position < text.length() && isWordCharacter(text.charAt(position))) {
            position++;
        }
        return text.substring(start, position);
    }

    private static boolean isWordCharacter(char c) {
        return Character.isAlphabetic(c) || Character.isDigit(c) || "._-+∞".indexOf(c) >= 0;
    }

    // An escape FTB Library doesn't know drops both characters, as it does there.
    private String readQuoted(char quote) {
        var out = new StringBuilder();
        while (true) {
            char c = next();
            if (c == '\n') {
                throw error("A string isn't closed before the end of its line");
            }
            if (c == quote) {
                return out.toString();
            }
            if (c == '\\') {
                switch (next()) {
                    case '"' -> out.append('"');
                    case '\\' -> out.append('\\');
                    case 't' -> out.append('\t');
                    case 'b' -> out.append('\b');
                    case 'n' -> out.append('\n');
                    case 'r' -> out.append('\r');
                    case 'f' -> out.append('\f');
                    default -> {}
                }
            } else {
                out.append(c);
            }
        }
    }

    private static Tag number(String word) {
        String digits = word.substring(0, word.length() - 1);
        Tag suffixed = switch (Character.toLowerCase(word.charAt(word.length() - 1))) {
            case 'b' -> parse(digits, INTEGER, s -> ByteTag.valueOf(Byte.parseByte(s)));
            case 's' -> parse(digits, INTEGER, s -> ShortTag.valueOf(Short.parseShort(s)));
            case 'l' -> parse(digits, INTEGER, s -> LongTag.valueOf(Long.parseLong(s)));
            case 'f' -> parse(digits, DECIMAL, s -> FloatTag.valueOf(Float.parseFloat(s)));
            case 'd' -> parse(digits, DECIMAL, s -> DoubleTag.valueOf(Double.parseDouble(s)));
            default -> null;
        };
        if (suffixed != null) {
            return suffixed;
        }
        Tag integer = parse(word, INTEGER, s -> IntTag.valueOf(Integer.parseInt(s)));
        if (integer != null) {
            return integer;
        }
        Tag decimal = parse(word, DECIMAL, s -> DoubleTag.valueOf(Double.parseDouble(s)));
        return decimal != null ? decimal : StringTag.valueOf(word);
    }

    private static @Nullable Tag parse(String text, Pattern pattern, Function<String, Tag> parser) {
        if (!pattern.matcher(text).matches()) {
            return null;
        }
        try {
            return parser.apply(text);
        } catch (NumberFormatException outOfRange) {
            return null;
        }
    }

    private IllegalArgumentException error(String message) {
        int line = 1;
        int column = 1;
        for (int i = 0; i < position - 1; i++) {
            if (text.charAt(i) == '\n') {
                line++;
                column = 1;
            } else {
                column++;
            }
        }
        return new IllegalArgumentException(message + " at " + line + ":" + column);
    }
}
