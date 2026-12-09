package io.github.tjkdev1.customquesting.platform;

import org.jspecify.annotations.Nullable;

// Outside Platform so tests can call it without running Platform's initializer, which fails for the rest of the JVM.
public final class ServiceLookup {
    private ServiceLookup() {}

    public static <T> T required(@Nullable T provider, Class<T> service) {
        if (provider == null) {
            throw new IllegalStateException("No " + service.getName() + " in META-INF/services");
        }
        return provider;
    }
}
