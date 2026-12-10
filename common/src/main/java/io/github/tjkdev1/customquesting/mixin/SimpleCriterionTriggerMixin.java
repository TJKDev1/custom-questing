package io.github.tjkdev1.customquesting.mixin;

import io.github.tjkdev1.customquesting.task.CriterionTaskTracker;
import java.util.function.Predicate;
import net.minecraft.advancements.critereon.SimpleCriterionTrigger;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// PlayerAdvancements.award doesn't say which player fired the trigger. On Fabric, a fake player with its owner's UUID
// shares the owner's PlayerAdvancements, because Fabric API's PlayerAdvancementTrackerMixin keeps the owner as its
// player, so only the trigger call tells a fake player's event apart. Neither loader has an event for it. See
// docs/COMPAT.md#criterion-tasks.
@Mixin(SimpleCriterionTrigger.class)
abstract class SimpleCriterionTriggerMixin {
    // The handlers are package-private because Error Prone reports private methods that nothing in Java calls.
    @Inject(method = "trigger", at = @At("HEAD"))
    void customquesting$startTrigger(ServerPlayer player, Predicate<?> predicate, CallbackInfo callback) {
        CriterionTaskTracker.INSTANCE.triggering(player);
    }

    @Inject(method = "trigger", at = @At("RETURN"))
    void customquesting$endTrigger(ServerPlayer player, Predicate<?> predicate, CallbackInfo callback) {
        CriterionTaskTracker.INSTANCE.triggering(null);
    }
}
