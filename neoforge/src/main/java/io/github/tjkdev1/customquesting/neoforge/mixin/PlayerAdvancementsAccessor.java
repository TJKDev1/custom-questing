package io.github.tjkdev1.customquesting.neoforge.mixin;

import net.minecraft.server.PlayerAdvancements;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

// PlayerAdvancements has no getter for its player.
@Mixin(PlayerAdvancements.class)
public interface PlayerAdvancementsAccessor {
    @Accessor("player")
    ServerPlayer customquesting$player();
}
