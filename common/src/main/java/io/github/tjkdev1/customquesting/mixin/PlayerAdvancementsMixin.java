package io.github.tjkdev1.customquesting.mixin;

import io.github.tjkdev1.customquesting.task.CriterionTaskTracker;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.server.PlayerAdvancements;
import net.minecraft.server.ServerAdvancementManager;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// Criterion task listeners end in PlayerAdvancements.award, which would put an empty progress entry for the task's
// synthetic advancement into the player's progress map. NeoForge's AdvancementEvent.AdvancementProgressEvent fires
// inside award only when progress is granted, which never happens for a task's advancement, and can't cancel. Fabric
// API has no advancement event. Join, leave and reload events exist on both loaders, but the other injections add and
// drop task listeners at the moment vanilla does the same for its own, in the mixin the first injection needs anyway.
// See docs/COMPAT.md#criterion-tasks.
@Mixin(PlayerAdvancements.class)
abstract class PlayerAdvancementsMixin {
    // The handlers are package-private because Error Prone reports private methods that nothing in Java calls.
    @Inject(method = "award", at = @At("HEAD"), cancellable = true)
    void customquesting$awardTask(
            AdvancementHolder holder, String criterion, CallbackInfoReturnable<Boolean> callback) {
        PlayerAdvancements advancements = (PlayerAdvancements) (Object) this;
        ServerPlayer player = ((PlayerAdvancementsAccessor) advancements).customquesting$player();
        if (CriterionTaskTracker.INSTANCE.award(advancements, player, player.getUUID(), holder)) {
            callback.setReturnValue(false);
        }
    }

    // Covers join, where the constructor loads, and /reload, which removes every listener and loads again.
    @Inject(method = "registerListeners(Lnet/minecraft/server/ServerAdvancementManager;)V", at = @At("TAIL"))
    void customquesting$registerTaskListeners(ServerAdvancementManager manager, CallbackInfo callback) {
        PlayerAdvancements advancements = (PlayerAdvancements) (Object) this;
        ServerPlayer player = ((PlayerAdvancementsAccessor) advancements).customquesting$player();
        CriterionTaskTracker.INSTANCE.registerListeners(advancements, player.getUUID());
    }

    // Covers leaving, and /reload before it loads again.
    @Inject(method = "stopListening", at = @At("HEAD"))
    void customquesting$stopTaskListeners(CallbackInfo callback) {
        PlayerAdvancements advancements = (PlayerAdvancements) (Object) this;
        ServerPlayer player = ((PlayerAdvancementsAccessor) advancements).customquesting$player();
        CriterionTaskTracker.INSTANCE.stopListening(advancements, player.getUUID());
    }
}
