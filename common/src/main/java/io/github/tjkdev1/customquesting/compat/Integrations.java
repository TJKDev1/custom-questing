package io.github.tjkdev1.customquesting.compat;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class Integrations {
    private static final Logger LOGGER = LoggerFactory.getLogger(Integrations.class);

    private Integrations() {}

    // Returns the ids of the mods whose module registered. Class.getResourceAsStream finds the resource inside our
    // own module on NeoForge, where ClassLoader.getResource would refuse a package that isn't opened.
    public static List<String> load(Map<String, String> modVersions, Comparator<String> versionOrder) {
        List<String> registered = new ArrayList<>();
        modVersions.forEach((modId, version) -> {
            try (InputStream descriptor =
                    Integrations.class.getResourceAsStream("/customquesting/integrations/" + modId)) {
                if (descriptor == null) {
                    return;
                }
                String className = new String(descriptor.readAllBytes(), StandardCharsets.UTF_8).strip();
                if (register(modId, version, className, versionOrder)) {
                    registered.add(modId);
                }
            } catch (IOException e) {
                throw new IllegalStateException("Can't read the descriptor name of the " + modId + " integration", e);
            }
        });
        return registered;
    }

    // A LinkageError is how a mod API change inside the supported range usually shows up.
    private static boolean register(String modId, String version, String className, Comparator<String> versionOrder) {
        try {
            Integration integration = Class.forName(className, true, Integrations.class.getClassLoader())
                    .asSubclass(Integration.class)
                    .getDeclaredConstructor()
                    .newInstance();
            if (versionOrder.compare(version, integration.minVersion()) < 0
                    || versionOrder.compare(version, integration.maxVersion()) >= 0) {
                LOGGER.warn(
                        "Skipped the {} integration: {} {} is outside the supported range, at least {} and below {}",
                        modId,
                        modId,
                        version,
                        integration.minVersion(),
                        integration.maxVersion());
                return false;
            }
            integration.register();
            return true;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            LOGGER.error("Disabled the {} integration: {} failed", modId, className, e);
            return false;
        }
    }
}
