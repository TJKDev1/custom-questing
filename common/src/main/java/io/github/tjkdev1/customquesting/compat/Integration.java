package io.github.tjkdev1.customquesting.compat;

// The descriptor of a compat/<modid>/ module. The module names its class in the resource
// customquesting/integrations/<modid>, and the core loads that class only when the mod is loaded. It needs a public
// no-argument constructor.
public interface Integration {
    // Inclusive, in the loader's version order.
    String minVersion();

    // Exclusive, in the loader's version order.
    String maxVersion();

    void register();
}
