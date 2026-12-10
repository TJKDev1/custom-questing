package io.github.tjkdev1.customquesting.fabric.client;

import io.github.tjkdev1.customquesting.platform.client.ClientPlatform;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.item.ItemStack;

public final class FabricClientPlatform implements ClientPlatform {
    @Override
    public void registerKey(KeyMapping key, Runnable onPress) {
        KeyBindingHelper.registerKeyBinding(key);
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (key.consumeClick()) {
                onPress.run();
            }
        });
    }

    @Override
    public void registerScreenWidget(Function<Screen, Optional<? extends AbstractWidget>> widget) {
        ScreenEvents.AFTER_INIT.register(
                (client, screen, width, height) -> widget.apply(screen).ifPresent(Screens.getButtons(screen)::add));
    }

    // The callback fires on both sides; the integrated server's copy has a server level.
    @Override
    public void registerItemUse(Predicate<ItemStack> use) {
        UseItemCallback.EVENT.register((player, level, hand) -> {
            ItemStack stack = player.getItemInHand(hand);
            return level.isClientSide() && use.test(stack)
                    ? InteractionResultHolder.success(stack)
                    : InteractionResultHolder.pass(ItemStack.EMPTY);
        });
    }
}
