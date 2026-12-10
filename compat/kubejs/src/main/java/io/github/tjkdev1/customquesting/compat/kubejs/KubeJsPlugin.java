package io.github.tjkdev1.customquesting.compat.kubejs;

import dev.latvian.mods.kubejs.event.EventGroup;
import dev.latvian.mods.kubejs.event.EventGroupRegistry;
import dev.latvian.mods.kubejs.event.EventHandler;
import dev.latvian.mods.kubejs.plugin.KubeJSPlugin;
import dev.latvian.mods.kubejs.script.BindingRegistry;
import io.github.tjkdev1.customquesting.CustomQuesting;

// KubeJS creates this from kubejs.plugins.txt, apart from the integration descriptor. Scripts listen with
// CustomQuestingEvents.<name>. The handlers live here, not in KubeJsIntegration, because creating one needs KubeJS's
// paths, which exist only once the game runs.
public final class KubeJsPlugin implements KubeJSPlugin {
    private static final EventGroup EVENTS = EventGroup.of("CustomQuestingEvents");
    static final EventHandler STARTED = EVENTS.server("started", () -> QuestKubeEvent.class);
    static final EventHandler PROGRESS = EVENTS.server("progress", () -> TaskKubeEvent.class);
    static final EventHandler COMPLETED = EVENTS.server("completed", () -> QuestKubeEvent.class);
    static final EventHandler CLAIMED = EVENTS.server("claimed", () -> ClaimKubeEvent.class);
    static final EventHandler RESET = EVENTS.server("reset", () -> QuestKubeEvent.class);

    @Override
    public void registerEvents(EventGroupRegistry registry) {
        registry.register(EVENTS);
    }

    @Override
    public void registerBindings(BindingRegistry bindings) {
        if (bindings.type().isServer()) {
            bindings.add("CustomQuesting", new QuestFunctions(CustomQuesting::index));
        }
    }
}
