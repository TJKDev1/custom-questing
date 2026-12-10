package io.github.tjkdev1.customquesting.quest;

import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.Decoder;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.MapLike;
import com.mojang.serialization.RecordBuilder;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import net.minecraft.resources.ResourceLocation;

// DFU names a field only when it's missing. These prefix every error with the field name, so the loader can turn a
// chain of prefixes into the JSON path it reports.
public final class Fields {
    private static final Pattern KEY_PATTERN = Pattern.compile("[a-z0-9_.-]+");
    // An id unique within its parent, such as a task id or a chapter group id.
    static final Codec<String> KEY =
            Codec.STRING.validate(key -> KEY_PATTERN.matcher(key).matches()
                    ? DataResult.success(key)
                    : DataResult.error(() -> "Not a valid id, which uses only a to z, 0 to 9, _, . and -: " + key));
    // Codec.INT truncates 1.9 to 1, where the schema's integer type rejects it.
    public static final Codec<Integer> INT = Codec.of(Codec.INT, new Decoder<>() {
        @Override
        public <T> DataResult<Pair<Integer, T>> decode(DynamicOps<T> ops, T input) {
            return ops.getNumberValue(input).flatMap(number -> {
                double value = number.doubleValue();
                return value == Math.rint(value) && value >= Integer.MIN_VALUE && value <= Integer.MAX_VALUE
                        ? DataResult.success(Pair.of((int) value, ops.empty()))
                        : DataResult.error(() -> "Not a whole number that fits in an int: " + number);
            });
        }
    });
    public static final Codec<Integer> POSITIVE_INT = INT.validate(value ->
            value > 0 ? DataResult.success(value) : DataResult.error(() -> "Value must be positive: " + value));

    private Fields() {}

    public static <A> MapCodec<A> required(String name, Codec<A> codec) {
        return named(name, codec).fieldOf(name).mapResult(new MapCodec.ResultFunction<A>() {
            @Override
            public <T> DataResult<A> apply(DynamicOps<T> ops, MapLike<T> input, DataResult<A> result) {
                return input.get(name) == null
                        ? DataResult.error(() -> name + ": " + DecodeError.Reason.MISSING_FIELD.message(""))
                        : result;
            }

            @Override
            public <T> RecordBuilder<T> coApply(DynamicOps<T> ops, A input, RecordBuilder<T> builder) {
                return builder;
            }
        });
    }

    public static <A> MapCodec<Optional<A>> optional(String name, Codec<A> codec) {
        return named(name, codec).optionalFieldOf(name);
    }

    public static <A> MapCodec<A> optional(String name, Codec<A> codec, A defaultValue) {
        return named(name, codec).optionalFieldOf(name, defaultValue);
    }

    // Unlike Codec.validate, skips the rule when a field already failed: DFU would run it on the partial value and
    // add errors that only follow from the first one.
    static <A> Codec<A> validate(Codec<A> codec, Function<A, DataResult<A>> rule) {
        return codec.mapResult(new Codec.ResultFunction<A>() {
            @Override
            public <T> DataResult<Pair<A, T>> apply(DynamicOps<T> ops, T input, DataResult<Pair<A, T>> result) {
                return result.isError()
                        ? result
                        : result.flatMap(pair -> rule.apply(pair.getFirst()).map(value -> pair));
            }

            @Override
            public <T> DataResult<T> coApply(DynamicOps<T> ops, A input, DataResult<T> result) {
                return result;
            }
        });
    }

    static Codec<List<ResourceLocation>> questIds() {
        return validate(ResourceLocation.CODEC.listOf(), quests -> {
            Set<ResourceLocation> seen = new HashSet<>();
            for (ResourceLocation quest : quests) {
                if (!seen.add(quest)) {
                    return DataResult.error(() -> quest + " is listed twice");
                }
            }
            return DataResult.success(quests);
        });
    }

    // Like Codec.listOf, but stops at the first bad element and prefixes its error with the element's index.
    public static <A> Codec<List<A>> list(Codec<A> codec) {
        Codec<List<A>> plain = codec.listOf();
        return new Codec<>() {
            @Override
            public <T> DataResult<Pair<List<A>, T>> decode(DynamicOps<T> ops, T input) {
                DataResult<Stream<T>> stream = ops.getStream(input);
                if (stream.isError()) {
                    return plain.decode(ops, input);
                }
                List<T> elements = stream.getOrThrow().toList();
                List<A> values = new ArrayList<>(elements.size());
                for (int i = 0; i < elements.size(); i++) {
                    DataResult<A> value = codec.parse(ops, elements.get(i));
                    if (value instanceof DataResult.Error<A> error) {
                        int index = i;
                        return DataResult.error(() -> index + ": " + error.message());
                    }
                    values.add(value.getOrThrow());
                }
                return DataResult.success(Pair.of(List.copyOf(values), ops.empty()));
            }

            @Override
            public <T> DataResult<T> encode(List<A> input, DynamicOps<T> ops, T prefix) {
                return plain.encode(input, ops, prefix);
            }
        };
    }

    private static <A> Codec<A> named(String name, Codec<A> codec) {
        return new Codec<>() {
            @Override
            public <T> DataResult<Pair<A, T>> decode(DynamicOps<T> ops, T input) {
                return codec.decode(ops, input).mapError(error -> name + ": " + error);
            }

            @Override
            public <T> DataResult<T> encode(A input, DynamicOps<T> ops, T prefix) {
                return codec.encode(input, ops, prefix);
            }
        };
    }
}
