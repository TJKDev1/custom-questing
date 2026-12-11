package io.github.tjkdev1.customquesting.mixin;

import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import io.github.tjkdev1.customquesting.platform.Platform;
import io.github.tjkdev1.customquesting.task.CriterionTaskTracker;
import java.util.function.Predicate;
import net.minecraft.advancements.critereon.SimpleCriterionTrigger;
import net.minecraft.server.level.ServerPlayer;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// PlayerAdvancements.award doesn't say which player fired the trigger. On Fabric, a fake player with its owner's UUID
// shares the owner's PlayerAdvancements, because Fabric API's PlayerAdvancementTrackerMixin keeps the owner as its
// player, so only the trigger call tells a fake player's event apart. NeoForge gives a fake player advancements of its
// own, so the trigger call is also where its events reach the owner's tasks. Neither loader has an event for it. See
// docs/COMPAT.md#criterion-tasks.
@Mixin(SimpleCriterionTrigger.class)
abstract class SimpleCriterionTriggerMixin {
    // The handlers are package-private because Error Prone reports private methods that nothing in Java calls. The
    // predicate takes the trigger's own instance type, a SimpleInstance, and triggerFake only passes it instances of
    // this trigger; Mixin matches a handler by erased types.
    @Inject(method = "trigger", at = @At("HEAD"))
    void customquesting$startTrigger(
            ServerPlayer player,
            Predicate<SimpleCriterionTrigger.SimpleInstance> predicate,
            CallbackInfo callback,
            @Share("previous") LocalRef<@Nullable ServerPlayer> previous) {
        previous.set(CriterionTaskTracker.INSTANCE.triggering(player));
        if (Platform.CURRENT.isFakePlayer(player) && !player.isSpectator()) {
            CriterionTaskTracker.INSTANCE.triggerFake(
                    (SimpleCriterionTrigger<?>) (Object) this,
                    player.getUUID(),
                    player.getAdvancements(),
                    player,
                    predicate);
        }
    }

    @Inject(method = "trigger", at = @At("RETURN"))
    void customquesting$endTrigger(
            ServerPlayer player,
            Predicate<?> predicate,
            CallbackInfo callback,
            @Share("previous") LocalRef<@Nullable ServerPlayer> previous) {
        CriterionTaskTracker.INSTANCE.triggering(previous.get());
    }
}
