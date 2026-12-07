package io.github.tjkdev1.customquesting.client.ui;

// Averages how long a frame's drawing took over windows of one second.
final class DrawTimer {
    private static final long WINDOW_NANOS = 1_000_000_000L;

    private long windowStart;
    private long windowNanos;
    private int windowFrames;
    private long averageMicros;

    DrawTimer(long now) {
        this.windowStart = now;
    }

    // Returns true when this frame closed a window, which updates averageMicros.
    boolean record(long nanos, long now) {
        windowNanos += nanos;
        windowFrames++;
        if (now - windowStart < WINDOW_NANOS) {
            return false;
        }
        averageMicros = windowNanos / 1000 / windowFrames;
        windowStart = now;
        windowNanos = 0;
        windowFrames = 0;
        return true;
    }

    long averageMicros() {
        return averageMicros;
    }
}
