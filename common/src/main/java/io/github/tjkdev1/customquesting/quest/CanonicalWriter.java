package io.github.tjkdev1.customquesting.quest;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.JavaOps;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.Map;

// Writes book, chapter and quest files in canonical form, laid out as JSON.stringify(value, null, 2) lays them out so
// the web editor writes the same bytes. See docs/FORMAT.md#canonical-form.
public final class CanonicalWriter {
    private static final SchemaKeyOrder ORDER = new SchemaKeyOrder(node -> {});

    private CanonicalWriter() {}

    // schema is the file's schema in format/schema/: book.json, chapter.json or quest.json.
    public static <A> void write(Path file, String schema, Codec<A> codec, A value) {
        write(file, format(schema, codec, value, JavaOps.INSTANCE));
    }

    // ops is JavaOps, or RegistryOps over it for a value that names data pack registry entries.
    public static <A> String format(String schema, Codec<A> codec, A value, DynamicOps<Object> ops) {
        Object json = codec.encodeStart(ops, value).getOrThrow();
        return text(ORDER.canonical(json, ORDER.root(schema)));
    }

    // Written next to the file and renamed over it, so a crash leaves the old file or the new one, never part of one.
    public static void write(Path file, String text) {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
        try {
            try (FileChannel channel = FileChannel.open(
                    temporary,
                    StandardOpenOption.CREATE,
                    StandardOpenOption.TRUNCATE_EXISTING,
                    StandardOpenOption.WRITE)) {
                ByteBuffer buffer = ByteBuffer.wrap(bytes);
                while (buffer.hasRemaining()) {
                    channel.write(buffer);
                }
                // Without it, a power cut after the rename can leave the renamed file empty.
                channel.force(true);
            }
            Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            try {
                Files.deleteIfExists(temporary);
            } catch (IOException suppressed) {
                e.addSuppressed(suppressed);
            }
            throw new UncheckedIOException(e);
        }
    }

    // value is what SchemaKeyOrder.canonical returns.
    static String text(Object value) {
        var out = new StringBuilder();
        append(out, value, "");
        return out.append('\n').toString();
    }

    private static void append(StringBuilder out, Object value, String indent) {
        String inner = indent + "  ";
        switch (value) {
            case Map<?, ?> object when object.isEmpty() -> out.append("{}");
            case Map<?, ?> object -> {
                String separator = "{\n";
                for (Map.Entry<?, ?> entry : object.entrySet()) {
                    out.append(separator).append(inner);
                    appendString(out, (String) entry.getKey());
                    out.append(": ");
                    append(out, entry.getValue(), inner);
                    separator = ",\n";
                }
                out.append('\n').append(indent).append('}');
            }
            case List<?> array when array.isEmpty() -> out.append("[]");
            case List<?> array -> {
                String separator = "[\n";
                for (Object element : array) {
                    out.append(separator).append(inner);
                    append(out, element, inner);
                    separator = ",\n";
                }
                out.append('\n').append(indent).append(']');
            }
            case String string -> appendString(out, string);
            case BigDecimal number -> out.append(number(number));
            case Boolean bool -> out.append(bool);
            default -> throw new IllegalStateException("Not a canonical JSON value: " + value);
        }
    }

    // JavaScript's Number::toString, which JSON.stringify uses: plain digits from 1e-6 up to below 1e21, exponent form
    // outside. number has no trailing zeros, so its unscaled digits are the shortest ones.
    private static String number(BigDecimal number) {
        if (number.signum() == 0) {
            return "0";
        }
        if (number.signum() < 0) {
            return "-" + number(number.negate());
        }
        String digits = number.unscaledValue().toString();
        int point = digits.length() - number.scale();
        if (point > -6 && point <= 21) {
            return number.toPlainString();
        }
        String mantissa = digits.length() == 1 ? digits : digits.charAt(0) + "." + digits.substring(1);
        int exponent = point - 1;
        return mantissa + (exponent < 0 ? "e-" : "e+") + Math.abs(exponent);
    }

    // Escapes what JSON.stringify escapes and nothing else.
    private static void appendString(StringBuilder out, String string) {
        out.append('"');
        for (int i = 0; i < string.length(); i++) {
            char c = string.charAt(i);
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\b' -> out.append("\\b");
                case '\f' -> out.append("\\f");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (Character.isHighSurrogate(c)
                            && i + 1 < string.length()
                            && Character.isLowSurrogate(string.charAt(i + 1))) {
                        out.append(c).append(string.charAt(++i));
                    } else if (c < 0x20 || Character.isSurrogate(c)) {
                        out.append(String.format("\\u%04x", (int) c));
                    } else {
                        out.append(c);
                    }
                }
            }
        }
        out.append('"');
    }
}
