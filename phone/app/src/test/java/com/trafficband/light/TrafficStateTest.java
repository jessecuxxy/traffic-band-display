package com.trafficband.light;

import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class TrafficStateTest {

    @Before
    public void reset() {
        TrafficState.resetForTests();
    }

    @Test
    public void countdownIsExtrapolatedBetweenPackets() {
        long t0 = 100_000L;
        TrafficState.update(new TrafficUpdate(TrafficUpdate.RED, 2, 12), "nav", "中山路", t0);
        TrafficState.Snapshot immediate = TrafficState.snapshot(t0 + 100);
        assertTrue(immediate.active);
        assertEquals(12, immediate.remaining);
        assertEquals("中山路", immediate.road);
        assertEquals("直行", immediate.directionName());

        TrafficState.Snapshot later = TrafficState.snapshot(t0 + 3000);
        assertTrue(later.active);
        assertEquals(9, later.remaining);
    }

    @Test
    public void staleSourceExpires() {
        long t0 = 100_000L;
        TrafficState.update(new TrafficUpdate(TrafficUpdate.GREEN, 2, 30), "nav", "", t0);
        assertFalse(TrafficState.snapshot(t0 + TrafficState.SOURCE_TIMEOUT_MS + 1).active);
    }

    @Test
    public void predictsNextPhaseWhenRedEnds() {
        long t0 = 100_000L;
        TrafficState.update(new TrafficUpdate(TrafficUpdate.RED, 2, 2), "nav", "", t0);
        TrafficState.Snapshot red = TrafficState.snapshot(t0 + 1000);
        assertEquals(TrafficUpdate.RED, red.color);
        assertEquals(1, red.remaining);

        TrafficState.Snapshot green = TrafficState.snapshot(t0 + 2100);
        assertTrue(green.active);
        assertEquals(TrafficUpdate.GREEN, green.color);
        assertTrue(green.remaining > 0);
        assertTrue(green.predicted);
    }

    @Test
    public void burstPlanLearnsWholeCycle() {
        long t0 = 100_000L;
        TrafficState.update(new TrafficUpdate(TrafficUpdate.GREEN, 2, 10), "nav", "", t0);
        TrafficState.update(new TrafficUpdate(TrafficUpdate.YELLOW, 2, 2), "nav", "", t0 + 10);
        TrafficState.update(new TrafficUpdate(TrafficUpdate.RED, 2, 12), "nav", "", t0 + 20);

        TrafficState.Snapshot s1 = TrafficState.snapshot(t0 + 1000);
        assertEquals(TrafficUpdate.GREEN, s1.color);
        assertEquals(9, s1.remaining);

        TrafficState.Snapshot s2 = TrafficState.snapshot(t0 + 10001);
        assertEquals(TrafficUpdate.YELLOW, s2.color);
        assertEquals(2, s2.remaining);

        TrafficState.Snapshot s3 = TrafficState.snapshot(t0 + 12001);
        assertEquals(TrafficUpdate.RED, s3.color);
        assertEquals(12, s3.remaining);
    }

    @Test
    public void cyclesAfterSourceStops() {
        long t0 = 100_000L;
        TrafficState.update(new TrafficUpdate(TrafficUpdate.GREEN, 2, 10), "nav", "", t0);

        TrafficState.Snapshot yellow = TrafficState.snapshot(t0 + 10001);
        assertEquals(TrafficUpdate.YELLOW, yellow.color);
        assertEquals(2, yellow.remaining);

        TrafficState.Snapshot red = TrafficState.snapshot(t0 + 13000);
        assertEquals(TrafficUpdate.RED, red.color);
        // Learned red duration is not available, so the default 45 s is used.
        assertEquals(44, red.remaining);

        TrafficState.Snapshot green = TrafficState.snapshot(t0 + 58000);
        assertEquals(TrafficUpdate.GREEN, green.color);
    }

    @Test
    public void sourceClearKeepsPredictionRunning() {
        long t0 = 100_000L;
        TrafficState.update(new TrafficUpdate(TrafficUpdate.GREEN, 2, 10), "nav", "", t0);
        TrafficState.onSourceClear(t0 + 2000);
        TrafficState.Snapshot s = TrafficState.snapshot(t0 + 10001);
        assertTrue(s.active);
        assertEquals(TrafficUpdate.YELLOW, s.color);
        assertEquals(2, s.remaining);
    }

    @Test
    public void clearRemovesReading() {
        long t0 = 100_000L;
        TrafficState.update(new TrafficUpdate(TrafficUpdate.YELLOW, 2, 4), "cruise", "", t0);
        assertTrue(TrafficState.snapshot(t0 + 200).active);
        TrafficState.clear();
        assertFalse(TrafficState.snapshot(t0 + 200).active);
    }

    @Test
    public void colorChangeIsReported() {
        long t0 = 100_000L;
        assertTrue(TrafficState.update(new TrafficUpdate(TrafficUpdate.RED, 2, 12), "nav", "", t0));
        assertFalse(TrafficState.update(new TrafficUpdate(TrafficUpdate.RED, 2, 11), "nav", "", t0 + 1000));
        assertTrue(TrafficState.update(new TrafficUpdate(TrafficUpdate.GREEN, 2, 20), "nav", "", t0 + 2000));
    }
}
