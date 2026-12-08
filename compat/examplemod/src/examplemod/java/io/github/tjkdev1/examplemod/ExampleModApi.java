package io.github.tjkdev1.examplemod;

// Stands in for the API of the mod a compat module integrates with.
public final class ExampleModApi {
    private static int listeners;

    private ExampleModApi() {}

    public static void addListener() {
        listeners++;
    }

    public static int listeners() {
        return listeners;
    }
}
