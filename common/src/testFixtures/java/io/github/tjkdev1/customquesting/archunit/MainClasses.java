package io.github.tjkdev1.customquesting.archunit;

import com.tngtech.archunit.core.importer.Location;
import com.tngtech.archunit.junit.LocationProvider;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

// Loader modules compile common's sources into their own classes, so there this includes common too.
public final class MainClasses implements LocationProvider {
    private static final String PROPERTY = "customquesting.mainClasses";

    @Override
    public Set<Location> get(Class<?> testClass) {
        String path = System.getProperty(PROPERTY);
        if (path == null) {
            throw new IllegalStateException(PROPERTY + " is not set; run the tests through Gradle");
        }
        return Arrays.stream(path.split(File.pathSeparator))
                .map(Path::of)
                .filter(Files::isDirectory)
                .map(Location::of)
                .collect(Collectors.toSet());
    }
}
