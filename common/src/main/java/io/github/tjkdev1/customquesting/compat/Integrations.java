package io.github.tjkdev1.customquesting.compat;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Properties;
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
            Properties descriptor = new Properties();
            try (InputStream file =
                    Integrations.class.getResourceAsStream("/customquesting/integrations/" + modId + ".properties")) {
                if (file == null) {
                    return;
                }
                descriptor.load(file);
            } catch (IOException e) {
                throw new IllegalStateException("Can't read the descriptor of the " + modId + " integration", e);
            }
            String minVersion = required(descriptor, "minVersion", modId);
            String maxVersion = required(descriptor, "maxVersion", modId);
            if (versionOrder.compare(version, minVersion) < 0 || versionOrder.compare(version, maxVersion) >= 0) {
                LOGGER.warn(
                        "Skipped the {} integration: {} {} is outside the supported range, at least {} and below {}",
                        modId,
                        modId,
                        version,
                        minVersion,
                        maxVersion);
            } else if (register(modId, required(descriptor, "class", modId))) {
                registered.add(modId);
            }
        });
        return registered;
    }

    private static String required(Properties descriptor, String key, String modId) {
        String value = descriptor.getProperty(key);
        if (value == null) {
            throw new IllegalStateException("The descriptor of the " + modId + " integration has no " + key);
        }
        return value;
    }

    // A LinkageError is how a mod API change inside the supported range usually shows up.
    private static boolean register(String modId, String className) {
        try {
            Class.forName(className, true, Integrations.class.getClassLoader())
                    .asSubclass(Integration.class)
                    .getDeclaredConstructor()
                    .newInstance()
                    .register();
            return true;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            LOGGER.error("Disabled the {} integration: {} failed", modId, className, e);
            return false;
        }
    }
}
