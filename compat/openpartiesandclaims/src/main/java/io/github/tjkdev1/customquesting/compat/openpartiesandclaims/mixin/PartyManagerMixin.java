package io.github.tjkdev1.customquesting.compat.openpartiesandclaims.mixin;

import io.github.tjkdev1.customquesting.compat.openpartiesandclaims.OpenPartiesAndClaimsIntegration;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import xaero.pac.common.parties.party.member.PartyMember;
import xaero.pac.common.server.parties.party.PartyManager;
import xaero.pac.common.server.parties.party.ServerParty;

// Open Parties and Claims 0.34.1 has no event or listener for party changes. Its API registers listeners for claims
// only, and OPACServerAddonRegisterEvent registers party systems for claims, not party listeners. Creating, joining,
// leaving, kicking and removing a party all end in onMemberAdded or onMemberRemoved. OpenPartiesAndClaimsMixins lists
// the mixin only when the mod is installed. Its config doesn't require the injections, because they target internal
// methods that another version may change, and the mixin applies even when the descriptor's range skips the
// integration.
@Mixin(value = PartyManager.class, remap = false)
abstract class PartyManagerMixin {
    // The handlers are package-private because Error Prone reports private methods that nothing in Java calls.
    @Inject(method = "onMemberAdded", at = @At("TAIL"))
    void customquesting$added(ServerParty party, PartyMember member, CallbackInfo callback) {
        OpenPartiesAndClaimsIntegration.added((PartyManager) (Object) this, party, member.getUUID());
    }

    @Inject(method = "onMemberRemoved", at = @At("TAIL"))
    void customquesting$removed(ServerParty party, PartyMember member, CallbackInfo callback) {
        OpenPartiesAndClaimsIntegration.removed((PartyManager) (Object) this, party, member.getUUID());
    }
}
