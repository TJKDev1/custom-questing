package io.github.tjkdev1.customquesting.progress;

import io.github.tjkdev1.customquesting.quest.Entry;
import io.github.tjkdev1.customquesting.reward.ChoiceReward;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.resources.ResourceLocation;

public record RewardKey(ResourceLocation quest, String reward) {
    // The keys a reward's claims use: its own, and for a choice, one for each of its rewards, recorded as the picks are
    // given.
    public static List<RewardKey> of(ResourceLocation quest, Entry<?> reward) {
        if (!(reward.value() instanceof ChoiceReward choice)) {
            return List.of(new RewardKey(quest, reward.id()));
        }
        List<RewardKey> keys = new ArrayList<>(choice.rewards().size() + 1);
        keys.add(new RewardKey(quest, reward.id()));
        for (Entry<?> pick : choice.rewards()) {
            keys.add(new RewardKey(quest, pick.id()));
        }
        return keys;
    }
}
