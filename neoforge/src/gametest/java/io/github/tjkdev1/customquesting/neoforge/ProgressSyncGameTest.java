package io.github.tjkdev1.customquesting.neoforge;

import io.github.tjkdev1.customquesting.CustomQuesting;
import io.github.tjkdev1.customquesting.gametest.ProgressSyncGameTests;
import io.github.tjkdev1.customquesting.network.ProgressUpdate;
import java.util.List;
import net.minecraft.gametest.framework.GameTestGenerator;
import net.minecraft.gametest.framework.TestFunction;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.network.registration.ChannelAttributes;

@GameTestHolder(CustomQuesting.MOD_ID)
public final class ProgressSyncGameTest {
    private ProgressSyncGameTest() {}

    // See QuestPackGameTest.openChannels.
    @GameTestGenerator
    public static List<TestFunction> progressSync() {
        return ProgressSyncGameTests.create(
                CustomQuesting.MOD_ID + ":empty",
                player -> ChannelAttributes.getOrCreateAdHocChannels(player.connection.getConnection())
                        .add(ProgressUpdate.TYPE.id()));
    }
}
