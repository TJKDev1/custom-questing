package io.github.tjkdev1.customquesting.neoforge.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import io.github.tjkdev1.customquesting.task.CraftTaskTracker;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ItemCombinerMenu;
import net.minecraft.world.inventory.SmithingMenu;
import net.minecraft.world.inventory.StonecutterMenu;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// After a shift-click, the stonecutter and smithing table pass the emptied result stack to onTake, so
// ItemStack.onCraftedBy gets an amount of 0, and vanilla's crafted statistic misses the craft too. No loader event
// covers these stations; see ItemStackMixin. This counts what the shift-click moved. If the inventory fills partway
// through a craft, onTake then counts the part that didn't fit, so that craft counts in full.
@Mixin({StonecutterMenu.class, ItemCombinerMenu.class})
abstract class QuickCraftMixin {
    // The handler is package-private because Error Prone reports private methods that nothing in Java calls.
    @Inject(
            method = "quickMoveStack",
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lnet/minecraft/world/inventory/Slot;onQuickCraft(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemStack;)V"))
    void customquesting$countQuickCraft(
            Player player,
            int slot,
            CallbackInfoReturnable<ItemStack> callback,
            @Local(ordinal = 0) ItemStack before,
            @Local(ordinal = 1) ItemStack left) {
        // ItemCombinerMenu is also the anvil's menu, and an anvil doesn't craft.
        Object menu = this;
        if (player instanceof ServerPlayer && (menu instanceof StonecutterMenu || menu instanceof SmithingMenu)) {
            CraftTaskTracker.INSTANCE.craft(player.getUUID(), before, before.getCount() - left.getCount());
        }
    }
}
