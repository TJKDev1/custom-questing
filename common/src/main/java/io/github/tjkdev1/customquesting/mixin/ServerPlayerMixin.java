package io.github.tjkdev1.customquesting.mixin;

import io.github.tjkdev1.customquesting.task.Submissions;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// xp tasks without consume are checked when the player's level changes. doTick notices a change here once per tick,
// whatever made it: orbs, enchanting, anvils or /xp. NeoForge's PlayerXpEvent.LevelChange fires only from
// giveExperienceLevels, which enchanting and /xp set skip, and Fabric API 0.116.19 has no experience event.
@Mixin(ServerPlayer.class)
abstract class ServerPlayerMixin {
    // 181 is PUTFIELD; the ArchUnit rules keep ASM's Opcodes out of common.
    @Inject(
            method = "doTick",
            at =
                    @At(
                            value = "FIELD",
                            target = "Lnet/minecraft/server/level/ServerPlayer;lastRecordedLevel:I",
                            opcode = 181))
    void customquesting$levelChanged(CallbackInfo callback) {
        Submissions.changed(((ServerPlayer) (Object) this).getUUID());
    }
}
