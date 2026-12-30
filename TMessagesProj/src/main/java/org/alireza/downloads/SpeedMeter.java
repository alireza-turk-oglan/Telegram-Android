package org.alireza.downloads;

/** Smoothed download speed of one file. Plain Java. */
public final class SpeedMeter {

    private static final long MIN_SAMPLE_MS = 400;
    private static final long STALE_MS = 4000;

    private long lastBytes = -1;
    private long lastTime;
    private double speed;
    private long loaded;
    private long total;

    public void update(long loadedBytes, long totalBytes, long nowMs) {
        loaded = loadedBytes;
        total = totalBytes;
        if (lastBytes < 0 || loadedBytes < lastBytes || nowMs - lastTime > STALE_MS) {
            lastBytes = loadedBytes;
            lastTime = nowMs;
            speed = 0;
            return;
        }
        final long elapsed = nowMs - lastTime;
        if (elapsed < MIN_SAMPLE_MS) {
            return;
        }
        final double sample = (loadedBytes - lastBytes) * 1000.0 / elapsed;
        speed = speed == 0 ? sample : speed * 0.7 + sample * 0.3;
        lastBytes = loadedBytes;
        lastTime = nowMs;
    }

    /** Bytes per second; 0 while unknown or when nothing arrived lately. */
    public long speed(long nowMs) {
        return nowMs - lastTime > STALE_MS ? 0 : (long) speed;
    }

    /** Seconds left; -1 while unknown. */
    public long secondsLeft(long nowMs) {
        final long current = speed(nowMs);
        return current <= 0 || total <= 0 ? -1 : (Math.max(0, total - loaded) + current - 1) / current;
    }

    public long loaded() {
        return loaded;
    }

    public long total() {
        return total;
    }
}
