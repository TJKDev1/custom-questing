package io.github.tjkdev1.customquesting.quest;

import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Optional;
import net.minecraft.network.chat.Component;
import net.minecraft.util.ExtraCodecs;
import org.jspecify.annotations.Nullable;

public sealed interface QuestText {
    // Picks the form by the JSON shape instead of trying both, so an error describes the form the author wrote.
    Codec<QuestText> CODEC = new Codec<>() {
        @Override
        public <T> DataResult<Pair<QuestText, T>> decode(DynamicOps<T> ops, T input) {
            if (ops.getMap(input).isSuccess()) {
                return Translated.CODEC.decode(ops, input).map(pair -> pair.mapFirst(text -> text));
            }
            return Codec.STRING.decode(ops, input).map(pair -> pair.mapFirst(Literal::new));
        }

        @Override
        public <T> DataResult<T> encode(QuestText input, DynamicOps<T> ops, T prefix) {
            return switch (input) {
                case Literal literal -> Codec.STRING.encode(literal.text(), ops, prefix);
                case Translated translated -> Translated.CODEC.encode(translated, ops, prefix);
            };
        }
    };

    Component toComponent();

    record Literal(String text) implements QuestText {
        @Override
        public Component toComponent() {
            return Component.literal(text);
        }
    }

    record Translated(String key, @Nullable String fallback) implements QuestText {
        static final Codec<Translated> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                        Fields.required("translate", ExtraCodecs.NON_EMPTY_STRING)
                                .forGetter(Translated::key),
                        Fields.optional("fallback", Codec.STRING)
                                .forGetter(translated -> Optional.ofNullable(translated.fallback)))
                .apply(instance, (key, fallback) -> new Translated(key, fallback.orElse(null))));

        @Override
        public Component toComponent() {
            return Component.translatableWithFallback(key, fallback);
        }
    }
}
