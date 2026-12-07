package io.github.tjkdev1.customquesting.fabric;

import io.github.tjkdev1.customquesting.platform.QuestPermission;
import net.minecraft.commands.CommandSourceStack;

// FabricPlatform loads the fabric-permissions-api check by name through this type, so the library's classes load only
// when a mod provides it.
public interface PermissionCheck {
    boolean hasPermission(CommandSourceStack source, QuestPermission permission);
}
