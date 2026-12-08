package io.github.tjkdev1.customquesting.quest;

import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.MapLike;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.ExtraCodecs;

public sealed interface Dependencies {
    // Picks the form by the JSON shape and keys instead of trying each, so an error describes the form the author
    // wrote.
    Codec<Dependencies> CODEC = new Codec<>() {
        @Override
        public <T> DataResult<Pair<Dependencies, T>> decode(DynamicOps<T> ops, T input) {
            DataResult<MapLike<T>> map = ops.getMap(input);
            if (map.isError()) {
                return All.CODEC.decode(ops, input).map(pair -> pair.mapFirst(dependencies -> dependencies));
            }
            // MapLike.get treats a null value as absent, so a key written as null is found through the entries.
            Set<String> keys = map.getOrThrow()
                    .entries()
                    .map(entry -> ops.getStringValue(entry.getFirst()).result().orElse(""))
                    .collect(Collectors.toSet());
            if (keys.contains("any") && (keys.contains("count") || keys.contains("of"))) {
                return DataResult.error(() -> "any: can't be combined with count or of");
            }
            if (keys.contains("any")) {
                return Any.CODEC.decode(ops, input).map(pair -> pair.mapFirst(dependencies -> dependencies));
            }
            return CountOf.CODEC.decode(ops, input).map(pair -> pair.mapFirst(dependencies -> dependencies));
        }

        @Override
        public <T> DataResult<T> encode(Dependencies input, DynamicOps<T> ops, T prefix) {
            return switch (input) {
                case All all -> All.CODEC.encode(all, ops, prefix);
                case Any any -> Any.CODEC.encode(any, ops, prefix);
                case CountOf countOf -> CountOf.CODEC.encode(countOf, ops, prefix);
            };
        }
    };

    boolean isMet(Predicate<ResourceLocation> isComplete);

    private static Codec<List<ResourceLocation>> questIds() {
        return Fields.validate(ResourceLocation.CODEC.listOf(), quests -> {
            Set<ResourceLocation> seen = new HashSet<>();
            for (ResourceLocation quest : quests) {
                if (!seen.add(quest)) {
                    return DataResult.error(() -> quest + " is listed twice");
                }
            }
            return DataResult.success(quests);
        });
    }

    record All(List<ResourceLocation> quests) implements Dependencies {
        static final Codec<All> CODEC = questIds().xmap(All::new, All::quests);

        @Override
        public boolean isMet(Predicate<ResourceLocation> isComplete) {
            for (ResourceLocation quest : quests) {
                if (!isComplete.test(quest)) {
                    return false;
                }
            }
            return true;
        }
    }

    record Any(List<ResourceLocation> quests) implements Dependencies {
        static final Codec<Any> CODEC = Fields.required("any", ExtraCodecs.nonEmptyList(questIds()))
                .xmap(Any::new, Any::quests)
                .codec();

        @Override
        public boolean isMet(Predicate<ResourceLocation> isComplete) {
            for (ResourceLocation quest : quests) {
                if (isComplete.test(quest)) {
                    return true;
                }
            }
            return false;
        }
    }

    record CountOf(int count, List<ResourceLocation> quests) implements Dependencies {
        static final Codec<CountOf> CODEC = Fields.validate(
                RecordCodecBuilder.<CountOf>create(instance -> instance.group(
                                Fields.required("count", ExtraCodecs.POSITIVE_INT)
                                        .forGetter(CountOf::count),
                                Fields.required("of", questIds()).forGetter(CountOf::quests))
                        .apply(instance, CountOf::new)),
                countOf -> countOf.count <= countOf.quests.size()
                        ? DataResult.success(countOf)
                        : DataResult.error(() -> "count: " + countOf.count + " is more than the "
                                + countOf.quests.size() + " quests in of"));

        @Override
        public boolean isMet(Predicate<ResourceLocation> isComplete) {
            int remaining = count;
            for (ResourceLocation quest : quests) {
                if (isComplete.test(quest) && --remaining == 0) {
                    return true;
                }
            }
            return false;
        }
    }
}
