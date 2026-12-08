package io.github.tjkdev1.customquesting;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

// Names the @HotPath methods a benchmark measures, as "fully.qualified.Class#method". HotPathCheck reads these from
// the benchmark sources; see docs/CODE_STYLE.md#performance.
@Retention(RetentionPolicy.SOURCE)
@Target(ElementType.METHOD)
public @interface Covers {
    String[] value();
}
