package io.github.tjkdev1.customquesting.quest;

import com.mojang.serialization.Dynamic;
import com.mojang.serialization.JavaOps;
import com.mojang.serialization.JsonOps;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import net.minecraft.util.GsonHelper;
import org.jspecify.annotations.Nullable;

// Puts a file in canonical form, with key order and defaults read from the schemas in the jar. An object's keys come in
// the order its schema names them: first through $ref, then its own properties, then allOf, anyOf and oneOf members,
// and the then of each if that matches. Keys the schema doesn't name, as in raw Mojang JSON, keep their order after
// those. Values are plain Java values, as JavaOps writes them. Every number becomes a BigDecimal without trailing
// zeros, so the float 4.0 equals the default 4 and writes as 4.
final class SchemaKeyOrder {
    // Where the build copies format/schema/.
    static final String ROOT = "/assets/customquesting/customquesting/schema/";

    private final Map<String, Map<?, ?>> files = new ConcurrentHashMap<>();
    private final Consumer<Node> visit;

    // visit sees every schema file and property the files put in canonical form use.
    SchemaKeyOrder(Consumer<Node> visit) {
        this.visit = visit;
    }

    record Node(URI file, String pointer, Map<?, ?> schema) {
        String location() {
            return pointer.isEmpty() ? file.getPath() : file.getPath() + "#" + pointer;
        }

        Node child(String path, Map<?, ?> schema) {
            return new Node(file, pointer + "/" + path, schema);
        }
    }

    Node root(String file) {
        return resolve(URI.create(ROOT + file));
    }

    Object canonical(Object value, @Nullable Node schema) {
        return switch (value) {
            case Map<?, ?> object -> canonicalObject(object, schema);
            case List<?> array -> {
                Node items = schema == null ? null : itemsOf(schema);
                yield array.stream().map(element -> canonical(element, items)).toList();
            }
            // Float.toString gives the shortest digits that read back as the same float.
            case Float number -> new BigDecimal(Float.toString(number)).stripTrailingZeros();
            case Number number -> new BigDecimal(number.toString()).stripTrailingZeros();
            case String string -> string;
            case Boolean bool -> bool;
            default -> throw new IllegalStateException("Not a JSON value: " + value);
        };
    }

    private Map<String, Object> canonicalObject(Map<?, ?> object, @Nullable Node schema) {
        Map<String, Node> properties = new LinkedHashMap<>();
        if (schema != null) {
            collect(schema, object, properties);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        properties.forEach((key, property) -> {
            Object field = object.get(key);
            if (field != null) {
                visit.accept(property);
                Object written = canonical(field, property);
                if (!written.equals(defaultOf(property))) {
                    result.put(key, written);
                }
            }
        });
        object.forEach((key, field) -> {
            if (!properties.containsKey(key)) {
                result.put((String) key, canonical(field, null));
            }
        });
        return result;
    }

    private void collect(Node node, Map<?, ?> instance, Map<String, Node> properties) {
        visit.accept(new Node(node.file(), "", node.schema()));
        if (node.schema().get("$ref") instanceof String ref) {
            collect(resolve(node, ref), instance, properties);
        }
        if (node.schema().get("properties") instanceof Map<?, ?> declared) {
            declared.forEach((key, property) ->
                    properties.putIfAbsent((String) key, node.child("properties/" + key, (Map<?, ?>) property)));
        }
        for (String keyword : new String[] {"allOf", "anyOf", "oneOf"}) {
            if (node.schema().get(keyword) instanceof List<?> members) {
                for (int i = 0; i < members.size(); i++) {
                    collect(node.child(keyword + "/" + i, (Map<?, ?>) members.get(i)), instance, properties);
                }
            }
        }
        if (node.schema().get("if") instanceof Map<?, ?> condition && matches(condition, instance)) {
            collect(
                    node.child("then", (Map<?, ?>)
                            Objects.requireNonNull(node.schema().get("then"))),
                    instance,
                    properties);
        }
    }

    // The schemas only use if to dispatch on a const property, the type of a task or reward.
    private static boolean matches(Map<?, ?> condition, Map<?, ?> instance) {
        if (condition.size() != 1 || !(condition.get("properties") instanceof Map<?, ?> properties)) {
            throw new IllegalStateException("if supports only const properties: " + condition);
        }
        return properties.entrySet().stream()
                .allMatch(property -> Objects.equals(
                        ((Map<?, ?>) property.getValue()).get("const"), instance.get(property.getKey())));
    }

    private @Nullable Node itemsOf(Node node) {
        if (node.schema().get("items") instanceof Map<?, ?> items) {
            return node.child("items", items);
        }
        return node.schema().get("$ref") instanceof String ref ? itemsOf(resolve(node, ref)) : null;
    }

    private @Nullable Object defaultOf(Node node) {
        Object value = node.schema().get("default");
        if (value != null) {
            return canonical(value, null);
        }
        return node.schema().get("$ref") instanceof String ref ? defaultOf(resolve(node, ref)) : null;
    }

    private Node resolve(Node from, String ref) {
        return resolve(from.file().resolve(ref));
    }

    private Node resolve(URI target) {
        URI file = URI.create(target.getPath());
        @Nullable Object schema = files.computeIfAbsent(file.getPath(), SchemaKeyOrder::load);
        String pointer = Objects.requireNonNullElse(target.getFragment(), "");
        for (String segment : pointer.split("/", -1)) {
            if (!segment.isEmpty()) {
                schema = schema instanceof List<?> list
                        ? list.get(Integer.parseInt(segment))
                        : schema instanceof Map<?, ?> map ? map.get(segment) : null;
            }
        }
        return new Node(file, pointer, (Map<?, ?>) Objects.requireNonNull(schema, target.toString()));
    }

    static Map<?, ?> load(String path) {
        try (InputStream stream = Objects.requireNonNull(SchemaKeyOrder.class.getResourceAsStream(path), path);
                var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            return (Map<?, ?>) parse(reader);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    // common doesn't depend on Gson, so the parsed tree becomes plain Java values. See docs/CODE_STYLE.md#boundaries.
    static Object parse(Reader reader) {
        return new Dynamic<>(JsonOps.INSTANCE, GsonHelper.parse(reader))
                .convert(JavaOps.INSTANCE)
                .getValue();
    }
}
