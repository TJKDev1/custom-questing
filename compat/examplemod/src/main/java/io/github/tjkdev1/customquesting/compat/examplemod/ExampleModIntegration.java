package io.github.tjkdev1.customquesting.compat.examplemod;

import io.github.tjkdev1.customquesting.compat.Integration;
import io.github.tjkdev1.examplemod.ExampleModApi;

public final class ExampleModIntegration implements Integration {
    @Override
    public void register() {
        ExampleModApi.addListener();
    }
}
