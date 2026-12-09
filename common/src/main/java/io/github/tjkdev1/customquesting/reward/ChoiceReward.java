package io.github.tjkdev1.customquesting.reward;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.tjkdev1.customquesting.CustomQuesting;
import io.github.tjkdev1.customquesting.quest.Entry;
import io.github.tjkdev1.customquesting.quest.Fields;
import io.github.tjkdev1.customquesting.quest.RewardType;
import java.util.BitSet;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

// Not a Reward: it can't be given without the player's picks, so RewardClaims gives it.
public record ChoiceReward(List<Entry<?>> rewards, int picks) {
    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath(CustomQuesting.MOD_ID, "choice");

    public static RewardType<ChoiceReward> type(Codec<Entry<?>> reward) {
        return new RewardType<>(
                ID,
                RecordCodecBuilder.<ChoiceReward>mapCodec(instance -> instance.group(
                                        Fields.required("rewards", Fields.list(RandomReward.nested(reward)))
                                                .forGetter(ChoiceReward::rewards),
                                        Fields.optional("picks", Fields.POSITIVE_INT, 1)
                                                .forGetter(ChoiceReward::picks))
                                .apply(instance, ChoiceReward::new))
                        .validate(ChoiceReward::check),
                false,
                List.of());
    }

    private static DataResult<ChoiceReward> check(ChoiceReward choice) {
        if (choice.rewards.size() < 2) {
            return DataResult.error(() -> "rewards: A choice needs at least 2 rewards");
        }
        if (choice.picks > choice.rewards.size()) {
            return DataResult.error(
                    () -> "picks: " + choice.picks + " is more than the " + choice.rewards.size() + " rewards");
        }
        return DataResult.success(choice);
    }

    // The client is untrusted: the picks are exactly picks distinct indices into rewards.
    public boolean accepts(List<Integer> indices) {
        if (indices.size() != picks) {
            return false;
        }
        BitSet seen = new BitSet(rewards.size());
        for (int index : indices) {
            if (index < 0 || index >= rewards.size() || seen.get(index)) {
                return false;
            }
            seen.set(index);
        }
        return true;
    }

    // Call only with indices that accepts allows.
    public void give(ServerPlayer player, ResourceLocation quest, List<Integer> indices) {
        for (int index : indices) {
            RandomReward.give(rewards.get(index), player, quest);
        }
    }
}
