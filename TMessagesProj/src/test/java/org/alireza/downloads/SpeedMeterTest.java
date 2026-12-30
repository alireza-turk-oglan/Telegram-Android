package org.alireza.downloads;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class SpeedMeterTest {

    @Test
    public void measuresSpeedAndTimeLeft() {
        final SpeedMeter meter = new SpeedMeter();
        meter.update(0, 10_000, 1000);
        assertEquals(0, meter.speed(1000));
        assertEquals(-1, meter.secondsLeft(1000));
        meter.update(1000, 10_000, 2000);
        assertEquals(1000, meter.speed(2000));
        assertEquals(9, meter.secondsLeft(2000));
        meter.update(1100, 10_000, 2100); // too soon to be a sample
        assertEquals(1000, meter.speed(2100));
        assertEquals(1100, meter.loaded());
    }

    @Test
    public void goesStaleAndRestarts() {
        final SpeedMeter meter = new SpeedMeter();
        meter.update(0, 10_000, 0);
        meter.update(1000, 10_000, 1000);
        assertEquals(0, meter.speed(6000));
        meter.update(9000, 10_000, 60_000); // resumed after a pause: no false peak
        assertEquals(0, meter.speed(60_000));
        meter.update(500, 10_000, 61_000); // restarted from the beginning
        assertEquals(0, meter.speed(61_000));
    }
}
