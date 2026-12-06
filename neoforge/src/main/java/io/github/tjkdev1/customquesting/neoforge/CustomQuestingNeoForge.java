package io.github.tjkdev1.customquesting.neoforge;

import io.github.tjkdev1.customquesting.CustomQuesting;
import io.github.tjkdev1.customquesting.pack.QuestPackSource;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.event.AddPackFindersEvent;

@Mod(CustomQuesting.MOD_ID)
public final class CustomQuestingNeoForge {
    public CustomQuestingNeoForge(IEventBus modBus) {
        CustomQuesting.init();
        // Fires for the server's data packs and the client's resource packs; the same folder serves both.
        modBus.addListener(
                AddPackFindersEvent.class,
                event -> event.addRepositorySource(new QuestPackSource(FMLPaths.CONFIGDIR.get())));
    }
}
