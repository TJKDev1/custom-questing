package io.github.tjkdev1.customquesting.platform;

import java.util.ServiceLoader;

public interface Platform {
    Platform CURRENT = ServiceLoader.load(Platform.class)
            .findFirst()
            .orElseThrow(() -> new IllegalStateException("No " + Platform.class.getName() + " in META-INF/services"));

    String loaderName();
}
