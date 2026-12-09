package io.github.tjkdev1.customquesting.reward;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.tjkdev1.customquesting.CustomQuesting;
import io.github.tjkdev1.customquesting.quest.Entry;
import io.github.tjkdev1.customquesting.quest.Fields;
import io.github.tjkdev1.customquesting.quest.RewardType;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

public record RandomReward(List<Weighted> rewards) implements Reward {
    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath(CustomQuesting.MOD_ID, "random");

    public static RewardType<RandomReward> type(Codec<Entry<?>> reward) {
        Codec<Weighted> weighted = RecordCodecBuilder.create(instance -> instance.group(
                        Fields.optional("weight", Fields.POSITIVE_INT, 1).forGetter(Weighted::weight),
                        Fields.required("reward", nested(reward)).forGetter(Weighted::reward))
                .apply(instance, Weighted::new));
        return new RewardType<>(
                ID,
                Fields.required("rewards", Fields.list(weighted))
                        .xmap(RandomReward::new, RandomReward::rewards)
                        .validate(RandomReward::check),
                false,
                List.of());
    }

    // A choice inside another reward would need picks for a reward the player may never get.
    static Codec<Entry<?>> nested(Codec<Entry<?>> reward) {
        return reward.validate(entry -> entry.value() instanceof Reward
                ? DataResult.success(entry)
                : DataResult.error(() -> "type: A " + entry.type().id() + " reward can't be inside another reward"));
    }

    // RandomSource.nextInt takes an int, so the weights add up to at most Integer.MAX_VALUE.
    private static DataResult<RandomReward> check(RandomReward random) {
        if (random.rewards.size() < 2) {
            return DataResult.error(() -> "rewards: A random reward needs at least 2 rewards");
        }
        long total = 0;
        for (Weighted weighted : random.rewards) {
            total += weighted.weight;
        }
        if (total > Integer.MAX_VALUE) {
            return DataResult.error(() -> "rewards: The weights add up to more than " + Integer.MAX_VALUE);
        }
        return DataResult.success(random);
    }

    // Rolled with the level's random source, once per claim. The claim is recorded before this runs, so claiming again
    // can't roll again.
    @Override
    public void give(ServerPlayer player, ResourceLocation quest) {
        int total = 0;
        for (Weighted weighted : rewards) {
            total += weighted.weight;
        }
        int roll = player.serverLevel().getRandom().nextInt(total);
        for (Weighted weighted : rewards) {
            roll -= weighted.weight;
            if (roll < 0) {
                give(weighted.reward, player, quest);
                return;
            }
        }
        throw new IllegalStateException("The roll is below the total weight, so a reward of " + quest + " matches it");
    }

    // nested lets only Reward values into a choice or random reward.
    static void give(Entry<?> entry, ServerPlayer player, ResourceLocation quest) {
        ((Reward) entry.value()).give(player, quest);
    }

    public record Weighted(int weight, Entry<?> reward) {}
}
