package io.github.tjkdev1.customquesting;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

// Marks a method that runs per tick, per event, per frame or per packet. HotPathCheck in errorprone-checks bans
// allocating constructs inside it and requires a benchmark to cover it; see docs/CODE_STYLE.md#performance.
@Retention(RetentionPolicy.SOURCE)
@Target(ElementType.METHOD)
public @interface HotPath {}
