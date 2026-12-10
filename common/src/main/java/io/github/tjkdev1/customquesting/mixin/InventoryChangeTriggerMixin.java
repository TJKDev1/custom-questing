package io.github.tjkdev1.customquesting.mixin;

import io.github.tjkdev1.customquesting.task.Submissions;
import net.minecraft.advancements.critereon.InventoryChangeTrigger;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Item tasks without consume are checked when the inventory_changed trigger fires, as docs/FORMAT.md#task-fields says.
// Neither NeoForge 21.1.268 nor Fabric API 0.116.19 has an event for a change to a slot of the player's inventory.
// A trigger listener of our own would end in PlayerAdvancementsMixin and have to be added again after every /reload.
@Mixin(InventoryChangeTrigger.class)
abstract class InventoryChangeTriggerMixin {
    @Inject(
            method =
                    "trigger(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/world/entity/player/Inventory;Lnet/minecraft/world/item/ItemStack;)V",
            at = @At("HEAD"))
    void customquesting$inventoryChanged(
            ServerPlayer player, Inventory inventory, ItemStack stack, CallbackInfo callback) {
        Submissions.changed(player.getUUID());
    }
}
