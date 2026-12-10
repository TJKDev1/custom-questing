package io.github.tjkdev1.customquesting.compat.openpartiesandclaims;

import java.util.List;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

// Lists PartyManagerMixin only when Open Parties and Claims is installed, which it tells from the class file of the
// mod's PartyManager without loading the class. Without the mod, NeoForge's Mixin would warn about the missing target.
public final class OpenPartiesAndClaimsMixins implements IMixinConfigPlugin {
    private static final String PARTY_MANAGER = "xaero/pac/common/server/parties/party/PartyManager.class";

    @Override
    public void onLoad(String mixinPackage) {}

    @Override
    public @Nullable String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        return true;
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {}

    @Override
    public @Nullable List<String> getMixins() {
        return OpenPartiesAndClaimsMixins.class.getClassLoader().getResource(PARTY_MANAGER) == null
                ? List.of()
                : List.of("PartyManagerMixin");
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}
}
