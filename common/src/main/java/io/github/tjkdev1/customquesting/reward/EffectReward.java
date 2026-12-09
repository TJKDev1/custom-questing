package io.github.tjkdev1.customquesting.reward;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.tjkdev1.customquesting.CustomQuesting;
import io.github.tjkdev1.customquesting.quest.Fields;
import io.github.tjkdev1.customquesting.quest.RewardType;
import java.util.List;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;

public record EffectReward(Holder<MobEffect> effect, int duration, int amplifier) implements Reward {
    private static final Codec<Integer> DURATION =
            Fields.INT.validate(duration -> duration == MobEffectInstance.INFINITE_DURATION || duration > 0
                    ? DataResult.success(duration)
                    : DataResult.error(() -> "Value must be -1 or positive: " + duration));
    // MobEffectInstance clamps the amplifier to this range; a value outside it is a mistake in the file.
    private static final Codec<Integer> AMPLIFIER = Fields.INT.validate(
            amplifier -> amplifier >= MobEffectInstance.MIN_AMPLIFIER && amplifier <= MobEffectInstance.MAX_AMPLIFIER
                    ? DataResult.success(amplifier)
                    : DataResult.error(() -> "Value must be from 0 to 255: " + amplifier));

    public static final RewardType<EffectReward> TYPE = new RewardType<>(
            ResourceLocation.fromNamespaceAndPath(CustomQuesting.MOD_ID, "effect"),
            RecordCodecBuilder.mapCodec(instance -> instance.group(
                            Fields.required("effect", MobEffect.CODEC).forGetter(EffectReward::effect),
                            Fields.required("duration", DURATION).forGetter(EffectReward::duration),
                            Fields.optional("amplifier", AMPLIFIER, 0).forGetter(EffectReward::amplifier))
                    .apply(instance, EffectReward::new)),
            false,
            List.of());

    @Override
    public void give(ServerPlayer player, ResourceLocation quest) {
        player.addEffect(new MobEffectInstance(effect, duration, amplifier));
    }
}
