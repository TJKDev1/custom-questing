package io.github.tjkdev1.customquesting;

import io.github.tjkdev1.customquesting.platform.Platform;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class CustomQuesting {
    public static final String MOD_ID = "customquesting";

    private static final Logger LOGGER = LoggerFactory.getLogger(CustomQuesting.class);

    private CustomQuesting() {}

    public static void init() {
        LOGGER.info("Custom Questing loaded on {}", Platform.CURRENT.loaderName());
    }
}
