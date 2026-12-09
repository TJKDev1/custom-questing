package io.github.tjkdev1.customquesting.platform.client;

import io.github.tjkdev1.customquesting.platform.ServiceLookup;
import java.util.Optional;
import java.util.ServiceLoader;
import java.util.function.Function;
import java.util.function.Predicate;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.world.item.ItemStack;

// Platform's client half. It lives in a client package because its signatures name client classes, which a dedicated
// server doesn't have.
public interface ClientPlatform {
    ClientPlatform CURRENT = ServiceLookup.required(
            ServiceLoader.load(ClientPlatform.class).findFirst().orElse(null), ClientPlatform.class);

    // Runs onPress on the client thread once for each press.
    void registerKey(KeyMapping key, Runnable onPress);

    // Adds the widget, if there is one, to every screen once the screen's init has run.
    void registerScreenWidget(Function<Screen, Optional<? extends AbstractWidget>> widget);

    // Asked on the client when the player uses an item. True ends the use there.
    void registerItemUse(Predicate<ItemStack> use);
}
