package io.github.tjkdev1.customquesting.quest;

import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.MapLike;
import com.mojang.serialization.RecordBuilder;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;

// Task or reward types by id. Each list of tasks or rewards in a quest decodes through entries, which dispatches on
// the type field.
public final class TypeRegistry<Y extends EntryType<?>> {
    private static final MapCodec<String> ID = Fields.required("id", Fields.KEY);
    private static final MapCodec<ResourceLocation> TYPE = Fields.required("type", ResourceLocation.CODEC);

    private final Map<ResourceLocation, Y> types = new HashMap<>();

    public void register(Y type) {
        if (types.putIfAbsent(type.id(), type) != null) {
            throw new IllegalArgumentException("Type " + type.id() + " is already registered");
        }
    }

    // experimental is the book's flag: without it, an experimental type or field is an error.
    Codec<List<Entry<?>>> entries(boolean experimental) {
        Codec<Entry<?>> entry = new Codec<>() {
            @Override
            public <T> DataResult<Pair<Entry<?>, T>> decode(DynamicOps<T> ops, T input) {
                return ops.getMap(input)
                        .flatMap(map -> decodeEntry(ops, map, experimental))
                        .map(decoded -> Pair.of(decoded, input));
            }

            @Override
            public <T> DataResult<T> encode(Entry<?> input, DynamicOps<T> ops, T prefix) {
                return encodeEntry(input, ops, prefix);
            }
        };
        return Fields.list(entry);
    }

    private <T> DataResult<Entry<?>> decodeEntry(DynamicOps<T> ops, MapLike<T> map, boolean experimental) {
        return ID.decode(ops, map)
                .flatMap(id -> TYPE.decode(ops, map).flatMap(typeId -> {
                    Y type = types.get(typeId);
                    if (type == null) {
                        return DataResult.error(
                                () -> "type: " + DecodeError.Reason.UNKNOWN_TYPE.message(typeId.toString()));
                    }
                    if (!experimental && type.experimental()) {
                        return DataResult.error(
                                () -> "type: " + DecodeError.Reason.EXPERIMENTAL_TYPE.message(typeId.toString()));
                    }
                    if (!experimental) {
                        for (String field : type.experimentalFields()) {
                            if (map.get(field) != null) {
                                return DataResult.error(
                                        () -> field + ": " + DecodeError.Reason.EXPERIMENTAL_FIELD.message(field));
                            }
                        }
                    }
                    EntryType<?> found = type;
                    return decodeValue(found, id, ops, map);
                }));
    }

    private static <T, V> DataResult<Entry<?>> decodeValue(
            EntryType<V> type, String id, DynamicOps<T> ops, MapLike<T> map) {
        return type.codec().decode(ops, map).map(value -> new Entry<>(id, type, value));
    }

    private static <T, V> DataResult<T> encodeEntry(Entry<V> entry, DynamicOps<T> ops, T prefix) {
        RecordBuilder<T> builder = ops.mapBuilder();
        builder.add("id", ops.createString(entry.id()));
        builder.add("type", ResourceLocation.CODEC.encodeStart(ops, entry.type().id()));
        return entry.type().codec().encode(entry.value(), ops, builder).build(prefix);
    }
}
