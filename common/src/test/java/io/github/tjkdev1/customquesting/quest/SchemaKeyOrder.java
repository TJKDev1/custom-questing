package io.github.tjkdev1.customquesting.quest;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import org.jspecify.annotations.Nullable;

// Rewrites a file in canonical form, with key order and defaults read from format/schema/ on the test classpath.
// An object's keys come in the order its schema names them: first through $ref, then its own properties, then
// allOf, anyOf and oneOf members, and the then of each if that matches. Keys the schema doesn't name, as in raw
// Mojang JSON, keep their order after those.
final class SchemaKeyOrder {
    private final Map<String, JsonObject> files = new HashMap<>();
    // Every schema file and property the rewritten files used, as file#pointer.
    final Set<String> used = new TreeSet<>();

    record Node(URI file, String pointer, JsonObject schema) {
        String location() {
            return file.getPath() + "#" + pointer;
        }

        Node child(String path, JsonObject schema) {
            return new Node(file, pointer + "/" + path, schema);
        }
    }

    Node root(String file) {
        return resolve(URI.create("/" + file));
    }

    JsonElement canonical(JsonElement value, Node schema) {
        if (value instanceof JsonObject object) {
            Map<String, Node> properties = new LinkedHashMap<>();
            collect(schema, object, properties);
            var result = new JsonObject();
            properties.forEach((key, property) -> {
                JsonElement field = object.get(key);
                if (field != null) {
                    used.add(property.location());
                    JsonElement written = canonical(field, property);
                    if (!written.equals(defaultOf(property))) {
                        result.add(key, written);
                    }
                }
            });
            object.entrySet().stream()
                    .filter(field -> !properties.containsKey(field.getKey()))
                    .forEach(field -> result.add(field.getKey(), field.getValue()));
            return result;
        }
        if (value instanceof JsonArray array) {
            Node items = itemsOf(schema);
            var result = new JsonArray();
            array.forEach(element -> result.add(items == null ? element : canonical(element, items)));
            return result;
        }
        return value;
    }

    private void collect(Node node, JsonObject instance, Map<String, Node> properties) {
        used.add(node.file().getPath());
        if (node.schema().has("$ref")) {
            collect(resolve(node, node.schema().get("$ref").getAsString()), instance, properties);
        }
        if (node.schema().get("properties") instanceof JsonObject declared) {
            declared.entrySet()
                    .forEach(property -> properties.putIfAbsent(
                            property.getKey(),
                            node.child(
                                    "properties/" + property.getKey(),
                                    property.getValue().getAsJsonObject())));
        }
        for (String keyword : new String[] {"allOf", "anyOf", "oneOf"}) {
            if (node.schema().get(keyword) instanceof JsonArray members) {
                for (int i = 0; i < members.size(); i++) {
                    collect(node.child(keyword + "/" + i, members.get(i).getAsJsonObject()), instance, properties);
                }
            }
        }
        if (node.schema().get("if") instanceof JsonObject condition && matches(condition, instance)) {
            collect(node.child("then", node.schema().getAsJsonObject("then")), instance, properties);
        }
    }

    // The schemas only use if to dispatch on a const property, the type of a task or reward.
    private static boolean matches(JsonObject condition, JsonObject instance) {
        if (condition.keySet().size() != 1 || !condition.has("properties")) {
            throw new IllegalStateException("if supports only const properties: " + condition);
        }
        return condition.getAsJsonObject("properties").entrySet().stream()
                .allMatch(property ->
                        property.getValue().getAsJsonObject().get("const").equals(instance.get(property.getKey())));
    }

    private @Nullable Node itemsOf(Node node) {
        if (node.schema().get("items") instanceof JsonObject items) {
            return node.child("items", items);
        }
        return node.schema().has("$ref")
                ? itemsOf(resolve(node, node.schema().get("$ref").getAsString()))
                : null;
    }

    private @Nullable JsonElement defaultOf(Node node) {
        if (node.schema().has("default")) {
            return node.schema().get("default");
        }
        return node.schema().has("$ref")
                ? defaultOf(resolve(node, node.schema().get("$ref").getAsString()))
                : null;
    }

    private Node resolve(Node from, String ref) {
        return resolve(from.file().resolve(ref));
    }

    private Node resolve(URI target) {
        URI file = URI.create(target.getPath());
        JsonElement schema = files.computeIfAbsent(file.getPath(), SchemaKeyOrder::load);
        String pointer = Objects.requireNonNullElse(target.getFragment(), "");
        for (String segment : pointer.split("/", -1)) {
            if (!segment.isEmpty()) {
                schema = schema.isJsonArray()
                        ? schema.getAsJsonArray().get(Integer.parseInt(segment))
                        : schema.getAsJsonObject().get(segment);
            }
        }
        return new Node(file, pointer, schema.getAsJsonObject());
    }

    static JsonObject load(String path) {
        try (InputStream stream = Objects.requireNonNull(SchemaKeyOrder.class.getResourceAsStream(path), path);
                var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
