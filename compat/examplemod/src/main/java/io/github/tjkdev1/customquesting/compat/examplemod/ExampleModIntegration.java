package io.github.tjkdev1.customquesting.compat.examplemod;

import io.github.tjkdev1.customquesting.compat.Integration;
import io.github.tjkdev1.examplemod.ExampleModApi;

public final class ExampleModIntegration implements Integration {
    @Override
    public String minVersion() {
        return "1.0";
    }

    @Override
    public String maxVersion() {
        return "2.0";
    }

    @Override
    public void register() {
        ExampleModApi.addListener();
    }
}
