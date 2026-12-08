package io.github.tjkdev1.customquesting.fabric.compat.fabricpermissionsapi;

import io.github.tjkdev1.customquesting.fabric.PermissionCheck;
import io.github.tjkdev1.customquesting.platform.QuestPermission;
import me.lucko.fabric.api.permissions.v0.Permissions;
import net.minecraft.commands.CommandSourceStack;

// Without a permissions mod, the library fires its event to no listener, and the default decides.
public final class PermissionsApiCheck implements PermissionCheck {
    @Override
    public boolean hasPermission(CommandSourceStack source, QuestPermission permission) {
        return Permissions.check(source, permission.node(), permission.isGrantedByDefault(source));
    }
}
