package io.github.tjkdev1.customquesting.reward;

import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.tjkdev1.customquesting.CustomQuesting;
import io.github.tjkdev1.customquesting.quest.Fields;
import io.github.tjkdev1.customquesting.quest.RewardType;
import java.util.List;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

// amount is in levels if levels is true, in points otherwise.
public record XpReward(int amount, boolean levels) implements Reward {
    public static final RewardType<XpReward> TYPE = new RewardType<>(
            ResourceLocation.fromNamespaceAndPath(CustomQuesting.MOD_ID, "xp"),
            RecordCodecBuilder.<Pair<Optional<Integer>, Optional<Integer>>>mapCodec(instance -> instance.group(
                                    Fields.optional("levels", Fields.POSITIVE_INT)
                                            .forGetter(Pair::getFirst),
                                    Fields.optional("points", Fields.POSITIVE_INT)
                                            .forGetter(Pair::getSecond))
                            .apply(instance, Pair::of))
                    .flatXmap(
                            XpReward::of,
                            reward -> DataResult.success(
                                    reward.levels
                                            ? Pair.of(Optional.of(reward.amount), Optional.empty())
                                            : Pair.of(Optional.empty(), Optional.of(reward.amount)))),
            false,
            List.of());

    private static DataResult<XpReward> of(Pair<Optional<Integer>, Optional<Integer>> fields) {
        Optional<Integer> levels = fields.getFirst();
        Optional<Integer> points = fields.getSecond();
        if (levels.isPresent() == points.isPresent()) {
            return DataResult.error(() -> "levels: set either levels or points");
        }
        return DataResult.success(levels.map(amount -> new XpReward(amount, true))
                .orElseGet(() -> new XpReward(points.orElseThrow(), false)));
    }

    @Override
    public void give(ServerPlayer player, ResourceLocation quest) {
        if (levels) {
            player.giveExperienceLevels(amount);
        } else {
            player.giveExperiencePoints(amount);
        }
    }
}
