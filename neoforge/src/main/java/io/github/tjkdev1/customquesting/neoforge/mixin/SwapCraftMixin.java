package io.github.tjkdev1.customquesting.neoforge.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import io.github.tjkdev1.customquesting.task.CraftTaskTracker;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.FurnaceResultSlot;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

// Taking a result with a number key calls Slot.onSwapCraft, then onTake. FurnaceResultSlot doesn't override
// onSwapCraft, so its onTake passes ItemStack.onCraftedBy an amount of 0, and vanilla awards no smelting experience
// either. This counts the stack, which is still in the slot when onSwapCraft runs. See ItemStackMixin.
@Mixin(AbstractContainerMenu.class)
abstract class SwapCraftMixin {
    // The handler is package-private because Error Prone reports private methods that nothing in Java calls.
    @WrapOperation(
            method = "doClick",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/inventory/Slot;onSwapCraft(I)V"))
    void customquesting$countSwapCraft(
            Slot slot, int amount, Operation<Void> original, @Local(argsOnly = true) Player player) {
        original.call(slot, amount);
        if (slot instanceof FurnaceResultSlot && player instanceof ServerPlayer) {
            CraftTaskTracker.INSTANCE.craft(player.getUUID(), slot.getItem(), amount);
        }
    }
}
