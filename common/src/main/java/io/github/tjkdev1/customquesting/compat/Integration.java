package io.github.tjkdev1.customquesting.compat;

// The descriptor of a compat/<modid>/ module. The resource customquesting/integrations/<modid>.properties names its
// class and the supported version range, so the core checks the range before it loads the class. It needs a public
// no-argument constructor.
public interface Integration {
    void register();
}
