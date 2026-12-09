package io.github.tjkdev1.customquesting.reward;

import io.github.tjkdev1.customquesting.CustomQuesting;
import io.github.tjkdev1.customquesting.quest.Fields;
import io.github.tjkdev1.customquesting.quest.RewardType;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public record LootTableReward(ResourceKey<LootTable> lootTable) implements Reward {
    public static final RewardType<LootTableReward> TYPE = new RewardType<>(
            ResourceLocation.fromNamespaceAndPath(CustomQuesting.MOD_ID, "loot_table"),
            Fields.required("loot_table", ResourceKey.codec(Registries.LOOT_TABLE))
                    .xmap(LootTableReward::new, LootTableReward::lootTable),
            false,
            List.of());

    private static final Logger LOGGER = LoggerFactory.getLogger(LootTableReward.class);

    // Loot tables reload with data packs, after quests may have loaded, so the id is checked when the reward is given.
    // The table rolls as /loot give rolls a chest table.
    @Override
    public void give(ServerPlayer player, ResourceLocation quest) {
        Optional<LootTable> table = player.server
                .reloadableRegistries()
                .get()
                .registryOrThrow(Registries.LOOT_TABLE)
                .getOptional(lootTable);
        if (table.isEmpty()) {
            LOGGER.warn(
                    "Skipped a loot_table reward of quest {}: loot table {} doesn't exist",
                    quest,
                    lootTable.location());
            return;
        }
        LootParams params = new LootParams.Builder(player.serverLevel())
                .withParameter(LootContextParams.THIS_ENTITY, player)
                .withParameter(LootContextParams.ORIGIN, player.position())
                .create(LootContextParamSets.CHEST);
        for (ItemStack stack : table.get().getRandomItems(params)) {
            ItemReward.insert(player, stack);
        }
    }
}
