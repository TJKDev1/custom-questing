package io.github.tjkdev1.customquesting.reward;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.tjkdev1.customquesting.CustomQuesting;
import io.github.tjkdev1.customquesting.quest.Fields;
import io.github.tjkdev1.customquesting.quest.RewardType;
import java.util.List;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

public record ItemReward(Stack item, int count) implements Reward {
    public static final RewardType<ItemReward> TYPE = new RewardType<>(
            ResourceLocation.fromNamespaceAndPath(CustomQuesting.MOD_ID, "item"),
            RecordCodecBuilder.mapCodec(instance -> instance.group(
                            Fields.required("item", Stack.CODEC).forGetter(ItemReward::item),
                            Fields.optional("count", Fields.POSITIVE_INT, 1).forGetter(ItemReward::count))
                    .apply(instance, ItemReward::new)),
            false,
            List.of());

    // In stacks of the item's maximum size, as /give does.
    @Override
    public void give(ServerPlayer player, ResourceLocation quest) {
        int left = count;
        while (left > 0) {
            ItemStack stack = new ItemStack(item.id, 1, item.components);
            int size = Math.min(stack.getMaxStackSize(), left);
            stack.setCount(size);
            left -= size;
            insert(player, stack);
        }
    }

    // What the inventory can't hold drops at the player's feet.
    static void insert(ServerPlayer player, ItemStack stack) {
        player.getInventory().add(stack);
        if (!stack.isEmpty()) {
            ItemEntity dropped =
                    new ItemEntity(player.level(), player.getX(), player.getY(), player.getZ(), stack, 0, 0, 0);
            dropped.setNoPickUpDelay();
            dropped.setTarget(player.getUUID());
            player.level().addFreshEntity(dropped);
        }
    }

    // A record instead of an ItemStack, which has no equals.
    public record Stack(Holder<Item> id, DataComponentPatch components) {
        static final Codec<Stack> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                        Fields.required("id", ItemStack.ITEM_NON_AIR_CODEC).forGetter(Stack::id),
                        Fields.optional("components", DataComponentPatch.CODEC, DataComponentPatch.EMPTY)
                                .forGetter(Stack::components))
                .apply(instance, Stack::new));
    }
}
