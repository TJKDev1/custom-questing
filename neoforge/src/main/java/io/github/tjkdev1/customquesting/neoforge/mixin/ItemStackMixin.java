package io.github.tjkdev1.customquesting.neoforge.mixin;

import io.github.tjkdev1.customquesting.task.CraftTaskTracker;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// The crafting grid, furnace, stonecutter and smithing table result slots call ItemStack.onCraftedBy with the amount
// the player took, except that the stonecutter and smithing table pass 0 after a shift-click and furnace-type slots
// pass
// 0 after a number-key take; QuickCraftMixin and SwapCraftMixin count those. Modded result slots built like them call
// it too. NeoForge's PlayerEvent.ItemCraftedEvent fires only from ResultSlot, so it misses furnaces,
// stonecutters and smithing tables, and its stack has the count before a shift-click moved it. Fabric API for 1.21.1
// has no crafting event. See docs/FORMAT.md#generic-tasks.
@Mixin(ItemStack.class)
abstract class ItemStackMixin {
    // The handler is package-private because Error Prone reports private methods that nothing in Java calls.
    @Inject(method = "onCraftedBy", at = @At("HEAD"))
    void customquesting$countCraft(Level level, Player player, int amount, CallbackInfo callback) {
        // The client runs the same slot code to predict the result. MerchantResultSlot calls onCraftedBy for a trade.
        if (player instanceof ServerPlayer && !(player.containerMenu instanceof MerchantMenu)) {
            CraftTaskTracker.INSTANCE.craft(player.getUUID(), (ItemStack) (Object) this, amount);
        }
    }
}
