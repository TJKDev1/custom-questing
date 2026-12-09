package io.github.tjkdev1.customquesting.neoforge.client;

import io.github.tjkdev1.customquesting.platform.client.ClientPlatform;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Predicate;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

public final class NeoForgeClientPlatform implements ClientPlatform {
    // NeoForge takes key mappings only during RegisterKeyMappingsEvent, which fires after every mod's constructor.
    private static final List<KeyMapping> KEYS = new ArrayList<>();

    @Override
    public void registerKey(KeyMapping key, Runnable onPress) {
        KEYS.add(key);
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> {
            while (key.consumeClick()) {
                onPress.run();
            }
        });
    }

    static void registerKeys(RegisterKeyMappingsEvent event) {
        KEYS.forEach(event::register);
    }

    @Override
    public void registerScreenWidget(Function<Screen, Optional<? extends AbstractWidget>> widget) {
        NeoForge.EVENT_BUS.addListener(
                ScreenEvent.Init.Post.class,
                event -> widget.apply(event.getScreen()).ifPresent(event::addListener));
    }

    // The event fires on both sides; the integrated server's copy has a server level.
    @Override
    public void registerItemUse(Predicate<ItemStack> use) {
        NeoForge.EVENT_BUS.addListener(PlayerInteractEvent.RightClickItem.class, event -> {
            if (event.getLevel().isClientSide() && use.test(event.getItemStack())) {
                event.setCancellationResult(InteractionResult.SUCCESS);
                event.setCanceled(true);
            }
        });
    }
}
