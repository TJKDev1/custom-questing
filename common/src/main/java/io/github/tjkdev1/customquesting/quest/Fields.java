package io.github.tjkdev1.customquesting.quest;

import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.MapLike;
import com.mojang.serialization.RecordBuilder;
import java.util.Optional;
import java.util.function.Function;

// DFU names a field only when it's missing. These prefix every error with the field name, so the loader can turn a
// chain of prefixes into the JSON path it reports.
public final class Fields {
    private Fields() {}

    public static <A> MapCodec<A> required(String name, Codec<A> codec) {
        return named(name, codec).fieldOf(name).mapResult(new MapCodec.ResultFunction<A>() {
            @Override
            public <T> DataResult<A> apply(DynamicOps<T> ops, MapLike<T> input, DataResult<A> result) {
                return input.get(name) == null ? DataResult.error(() -> name + ": missing") : result;
            }

            @Override
            public <T> RecordBuilder<T> coApply(DynamicOps<T> ops, A input, RecordBuilder<T> builder) {
                return builder;
            }
        });
    }

    static <A> MapCodec<Optional<A>> optional(String name, Codec<A> codec) {
        return named(name, codec).optionalFieldOf(name);
    }

    static <A> MapCodec<A> optional(String name, Codec<A> codec, A defaultValue) {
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
