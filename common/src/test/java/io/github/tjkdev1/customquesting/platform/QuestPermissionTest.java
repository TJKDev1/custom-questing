package io.github.tjkdev1.customquesting.platform;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

class QuestPermissionTest {
    @Test
    void nodesMatchTheNamesInEditorsDoc() {
        assertEquals("customquesting.edit", QuestPermission.EDIT.node());
        assertEquals("customquesting.edit.personal", QuestPermission.EDIT_PERSONAL.node());
        assertEquals("customquesting.admin", QuestPermission.ADMIN.node());
    }

    @Test
    void levelTwoGrantsEditAndAdminByDefault() {
        CommandSourceStack source = sourceAtLevel(Commands.LEVEL_GAMEMASTERS);
        assertTrue(QuestPermission.EDIT.isGrantedByDefault(source));
        assertTrue(QuestPermission.ADMIN.isGrantedByDefault(source));
    }

    @Test
    void levelOneGrantsNothingByDefault() {
        CommandSourceStack source = sourceAtLevel(Commands.LEVEL_MODERATORS);
        for (QuestPermission permission : QuestPermission.values()) {
            assertFalse(permission.isGrantedByDefault(source), permission.node());
        }
    }

    @Test
    void personalEditingIsGrantedToNobodyByDefault() {
        assertFalse(QuestPermission.EDIT_PERSONAL.isGrantedByDefault(sourceAtLevel(Commands.LEVEL_OWNERS)));
    }

    private static CommandSourceStack sourceAtLevel(int level) {
        return new CommandSourceStack(
                CommandSource.NULL, Vec3.ZERO, Vec2.ZERO, null, level, "test", Component.literal("test"), null, null);
    }
}
