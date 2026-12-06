package io.github.tjkdev1.customquesting.fabric.mixin;

import java.util.Set;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.server.packs.repository.RepositorySource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

// PackRepository has no getter or setter for its sources, and the field is final.
@Mixin(PackRepository.class)
public interface PackRepositoryAccessor {
    @Accessor("sources")
    Set<RepositorySource> customquesting$sources();

    @Accessor("sources")
    @Mutable
    void customquesting$setSources(Set<RepositorySource> sources);
}
