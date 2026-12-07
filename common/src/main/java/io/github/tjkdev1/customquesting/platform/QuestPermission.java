package io.github.tjkdev1.customquesting.platform;

import io.github.tjkdev1.customquesting.CustomQuesting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;

// The nodes and defaults in docs/EDITORS.md#permissions.
public enum QuestPermission {
    EDIT("edit", true),
    EDIT_PERSONAL("edit.personal", false),
    ADMIN("admin", true);

    private final String path;
    private final boolean grantedToGamemasters;

    QuestPermission(String path, boolean grantedToGamemasters) {
        this.path = path;
        this.grantedToGamemasters = grantedToGamemasters;
    }

    public String path() {
        return path;
    }

    public String node() {
        return CustomQuesting.MOD_ID + "." + path;
    }

    // The answer when no permissions mod gives one.
    public boolean isGrantedByDefault(CommandSourceStack source) {
        return grantedToGamemasters && source.hasPermission(Commands.LEVEL_GAMEMASTERS);
    }
}
