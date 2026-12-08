package io.github.tjkdev1.customquesting.quest;

import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.Dynamic;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.MapCodec;
import java.util.List;
import java.util.function.UnaryOperator;
import net.minecraft.util.ExtraCodecs;

// Checks the format field of a book or chapter file and migrates an older file before decoding it.
final class FormatVersion {
    static final int CURRENT = 1;
    static final MapCodec<Integer> FIELD = Fields.required("format", ExtraCodecs.POSITIVE_INT);
    // Migration i turns format i + 1 into format i + 2, so the list has CURRENT - 1 entries.
    private static final List<UnaryOperator<Dynamic<?>>> MIGRATIONS = List.of();

    private FormatVersion() {}

    static <A> Codec<A> migrating(Codec<A> codec) {
        return new Codec<>() {
            @Override
            public <T> DataResult<Pair<A, T>> decode(DynamicOps<T> ops, T input) {
                return ops.getMap(input).flatMap(map -> FIELD.decode(ops, map)).flatMap(format -> {
                    if (format > CURRENT) {
                        return DataResult.error(
                                () -> "format: " + DecodeError.Reason.NEWER_FORMAT.message(String.valueOf(format)));
                    }
                    Dynamic<?> file = new Dynamic<>(ops, input);
                    for (UnaryOperator<Dynamic<?>> migration : MIGRATIONS.subList(format - 1, MIGRATIONS.size())) {
                        file = migration.apply(file);
                    }
                    return codec.decode(ops, file.convert(ops).getValue());
                });
            }

            @Override
            public <T> DataResult<T> encode(A input, DynamicOps<T> ops, T prefix) {
                return codec.encode(input, ops, prefix);
            }
        };
    }
}
