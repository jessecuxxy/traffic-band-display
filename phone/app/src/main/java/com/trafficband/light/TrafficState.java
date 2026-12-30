package com.trafficband.light;

import java.util.HashMap;
import java.util.Map;

/**
 * Current light state, extrapolation and an autonomous phase predictor.
 *
 * AMap Auto does not always keep broadcasting while its own light indicator
 * is still on screen. It sends bursts (countdown frames and sometimes a whole
 * upcoming phase sequence), then may stay silent for tens of seconds.
 *
 * The predictor:
 *   - uses the last received phase + countdown as the anchor;
 *   - learns each phase's duration per direction (red/green/yellow), including
 *     phase sequences sent in one burst;
 *   - keeps cycling the phase at the predicted boundary after AMap goes quiet
 *     (red -> green -> yellow -> red -> ...), using learned durations or the
 *     defaults below;
 *   - immediately resynchronises on the next real AMap frame or clear.
 */
public final class TrafficState {

    /**
     * While the car is connected we must always be able to show a countdown.
     * Once a real light has been seen, keep the learned cycle running (24 h
     * safety cap) even through long silent gaps and AMap clear packets.
     * Only the service/band disconnect or an explicit stop ends the display.
     */
    public static final long SOURCE_TIMEOUT_MS = 24L * 60 * 60 * 1000L;

    private static final long TEST_TIMEOUT_MS = 30000L;
    /** Frames closer than this are treated as one burst (a phase plan). */
    private static final long BURST_GAP_MS = 600L;

    private static final int DEFAULT_RED = 45;
    private static final int DEFAULT_GREEN = 35;
    private static final int DEFAULT_YELLOW = 2;
    private static final int MIN_PHASE_SECONDS = 1;
    private static final int MAX_PHASE_SECONDS = 180;

    private static final Map<Integer, PhaseDurations> DURATIONS = new HashMap<>();

    private static String currentColor;
    private static int currentDirection;
    private static String mode = "nav";
    private static String road = "";
    private static long phaseStartAtMs;
    private static long phaseEndsAtMs;
    private static long lastSourceAtMs;
    private static long lastFrameAtMs;
    private static String lastFrameColor;
    private static String burstExpected;
    private static int burstDirection;
    private static boolean predicting;

    private TrafficState() {
    }

    public static synchronized boolean update(TrafficUpdate update, String sourceMode, String roadName, long nowMs) {
        if (update == null || update.color == null) {
            return false;
        }
        if (roadName != null) {
            road = roadName;
        }
        if ("test".equals(sourceMode)) {
            boolean changed = currentColor == null || !currentColor.equals(update.color)
                    || currentDirection != update.direction || !"test".equals(mode);
            currentColor = update.color;
            currentDirection = update.direction;
            mode = "test";
            phaseStartAtMs = nowMs;
            phaseEndsAtMs = nowMs + Math.max(0, update.remaining) * 1000L;
            lastSourceAtMs = nowMs;
            predicting = false;
            lastFrameAtMs = nowMs;
            lastFrameColor = update.color;
            burstExpected = nextPhase(update.color);
            burstDirection = update.direction;
            return changed;
        }

        boolean burst = lastFrameAtMs > 0 && lastFrameColor != null && currentColor != null
                && nowMs >= lastFrameAtMs && nowMs - lastFrameAtMs <= BURST_GAP_MS;

        if (!burst) {
            boolean changed = applyCurrent(update, sourceMode, nowMs);
            burstExpected = nextPhase(update.color);
            burstDirection = update.direction;
            lastFrameAtMs = nowMs;
            lastFrameColor = update.color;
            return changed;
        }

        // A burst from a different direction is a different light: trust it as
        // a new current frame rather than treating it as a future phase.
        if (update.direction != burstDirection || update.direction != currentDirection) {
            boolean changed = applyCurrent(update, sourceMode, nowMs);
            burstExpected = nextPhase(update.color);
            burstDirection = update.direction;
            lastFrameAtMs = nowMs;
            lastFrameColor = update.color;
            return changed;
        }

        if (update.color.equals(currentColor)) {
            // Same current phase; this is usually a queued 1 Hz frame. Resync
            // the end time to the latest countdown instead of restarting the
            // phase from the first queued frame.
            phaseEndsAtMs = nowMs + Math.max(1, update.remaining) * 1000L;
            observe(update.direction, update.color, update.remaining);
            lastSourceAtMs = nowMs;
            predicting = false;
            lastFrameAtMs = nowMs;
            lastFrameColor = update.color;
            return false;
        }

        if (update.color.equals(burstExpected)) {
            // Part of AMap's upcoming phase sequence, e.g. green -> yellow ->
            // red sent together. Learn its duration but keep the current phase.
            observe(update.direction, update.color, update.remaining);
            burstExpected = nextPhase(update.color);
            lastSourceAtMs = nowMs;
            lastFrameAtMs = nowMs;
            lastFrameColor = update.color;
            return false;
        }

        // Unexpected rapid phase change (light really changed): trust it.
        boolean changed = applyCurrent(update, sourceMode, nowMs);
        burstExpected = nextPhase(update.color);
        burstDirection = update.direction;
        lastFrameAtMs = nowMs;
        lastFrameColor = update.color;
        return changed;
    }

    private static boolean applyCurrent(TrafficUpdate update, String sourceMode, long nowMs) {
        boolean changed = currentColor == null || !currentColor.equals(update.color)
                || currentDirection != update.direction;
        if (currentColor != null && !currentColor.equals(update.color)) {
            // The phase we were showing has just ended: learn its real duration.
            int elapsed = Math.round((nowMs - phaseStartAtMs) / 1000.0f);
            if (elapsed >= MIN_PHASE_SECONDS && elapsed <= MAX_PHASE_SECONDS) {
                observe(currentDirection, currentColor, elapsed);
            }
        }
        currentColor = update.color;
        currentDirection = update.direction;
        mode = sourceMode == null ? "nav" : sourceMode;
        phaseStartAtMs = nowMs;
        phaseEndsAtMs = nowMs + Math.max(1, update.remaining) * 1000L;
        observe(update.direction, update.color, update.remaining);
        lastSourceAtMs = nowMs;
        predicting = false;
        return changed;
    }

    private static void observe(int direction, String color, int seconds) {
        if (color == null || seconds <= 0) {
            return;
        }
        PhaseDurations d = DURATIONS.get(direction);
        if (d == null) {
            d = new PhaseDurations();
            DURATIONS.put(direction, d);
        }
        d.observe(color, seconds);
    }

    private static int durationFor(int direction, String color) {
        PhaseDurations d = DURATIONS.get(direction);
        int learned = d == null ? 0 : d.get(color);
        if (learned > 0) {
            return learned;
        }
        if (TrafficUpdate.RED.equals(color)) {
            return DEFAULT_RED;
        }
        if (TrafficUpdate.GREEN.equals(color)) {
            return DEFAULT_GREEN;
        }
        return DEFAULT_YELLOW;
    }

    private static String nextPhase(String color) {
        if (TrafficUpdate.RED.equals(color)) {
            return TrafficUpdate.GREEN;
        }
        if (TrafficUpdate.GREEN.equals(color)) {
            return TrafficUpdate.YELLOW;
        }
        return TrafficUpdate.RED;
    }

    /** Returns true when the road label actually changed. */
    public static synchronized boolean setRoad(String roadName, long nowMs) {
        if (roadName == null) {
            return false;
        }
        String cleaned = roadName.trim();
        if (cleaned.isEmpty() || cleaned.equals(road)) {
            return false;
        }
        road = cleaned;
        return true;
    }

    /**
     * AMap sent an empty/clear packet. Do not blank the band: the car may still
     * be at the light and AMap is known to stop reporting; keep the predicted
     * cycle running until the next real frame or the user stops the service.
     */
    public static synchronized void onSourceClear(long nowMs) {
        if (currentColor == null) {
            clear();
            return;
        }
        lastSourceAtMs = nowMs;
        lastFrameAtMs = 0;
        lastFrameColor = null;
        burstExpected = null;
        predicting = true;
        // Keep currentColor, phaseEndsAtMs, durations and direction intact.
    }

    /** Explicit stop / reset (service stop, band disconnected, tests). */
    public static synchronized void clear() {
        currentColor = null;
        phaseStartAtMs = 0;
        phaseEndsAtMs = 0;
        lastSourceAtMs = 0;
        lastFrameAtMs = 0;
        lastFrameColor = null;
        burstExpected = null;
        predicting = false;
    }

    /** Used by the "试灯" button; it is overwritten by the next real AMap packet. */
    public static synchronized void injectTest(TrafficUpdate update, long nowMs) {
        update(update, "test", "", nowMs);
    }

    public static synchronized Snapshot snapshot(long nowMs) {
        Snapshot snapshot = new Snapshot();
        if (currentColor == null || lastSourceAtMs <= 0) {
            return snapshot;
        }
        long hold = "test".equals(mode) ? TEST_TIMEOUT_MS : SOURCE_TIMEOUT_MS;
        if (nowMs - lastSourceAtMs > hold) {
            return snapshot;
        }

        boolean didPredict = false;
        if (!"test".equals(mode)) {
            int guard = 0;
            while (nowMs >= phaseEndsAtMs && guard++ < 12) {
                String next = nextPhase(currentColor);
                int duration = Math.max(MIN_PHASE_SECONDS, durationFor(currentDirection, next));
                phaseStartAtMs = phaseEndsAtMs;
                phaseEndsAtMs = phaseStartAtMs + duration * 1000L;
                currentColor = next;
                predicting = true;
                didPredict = true;
            }
            if (didPredict) {
                android.util.Log.i("TrafficPredict", "推算相位切换 → " + currentColor
                        + " 方向=" + currentDirection + " 剩余≈" + Math.max(1, (int) Math.ceil((phaseEndsAtMs - nowMs) / 1000.0)) + "秒");
            }
        }

        int remaining;
        if ("test".equals(mode)) {
            remaining = (int) Math.ceil((phaseEndsAtMs - nowMs) / 1000.0);
            if (remaining < 0) {
                remaining = 0;
            }
        } else {
            remaining = (int) Math.ceil((phaseEndsAtMs - nowMs) / 1000.0);
            if (remaining < 1) {
                remaining = 1;
            }
        }

        snapshot.active = true;
        snapshot.color = currentColor;
        snapshot.direction = currentDirection;
        snapshot.remaining = remaining;
        snapshot.mode = mode;
        snapshot.road = road;
        snapshot.ageMs = nowMs - lastSourceAtMs;
        snapshot.predicted = predicting || (nowMs - lastSourceAtMs > 1500L);
        snapshot.redDuration = durationFor(currentDirection, TrafficUpdate.RED);
        snapshot.greenDuration = durationFor(currentDirection, TrafficUpdate.GREEN);
        snapshot.yellowDuration = durationFor(currentDirection, TrafficUpdate.YELLOW);
        return snapshot;
    }

    public static synchronized void resetForTests() {
        currentColor = null;
        currentDirection = 0;
        mode = "nav";
        road = "";
        phaseStartAtMs = 0;
        phaseEndsAtMs = 0;
        lastSourceAtMs = 0;
        lastFrameAtMs = 0;
        lastFrameColor = null;
        burstExpected = null;
        burstDirection = 0;
        predicting = false;
        DURATIONS.clear();
    }

    private static final class PhaseDurations {
        private int red;
        private int green;
        private int yellow;

        void observe(String color, int seconds) {
            if (seconds <= 0) {
                return;
            }
            if (TrafficUpdate.RED.equals(color)) {
                red = Math.max(red, seconds);
            } else if (TrafficUpdate.GREEN.equals(color)) {
                green = Math.max(green, seconds);
            } else if (TrafficUpdate.YELLOW.equals(color)) {
                yellow = Math.max(yellow, seconds);
            }
        }

        int get(String color) {
            if (TrafficUpdate.RED.equals(color)) {
                return red;
            }
            if (TrafficUpdate.GREEN.equals(color)) {
                return green;
            }
            if (TrafficUpdate.YELLOW.equals(color)) {
                return yellow;
            }
            return 0;
        }
    }

    public static final class Snapshot {
        public boolean active;
        public String color;
        public int direction;
        public int remaining;
        public String mode;
        public String road;
        public long ageMs;
        /** True when the value is extrapolated/predicted without a recent AMap frame. */
        public boolean predicted;
        /** Learned/default durations, forwarded to the band so it can keep cycling alone. */
        public int redDuration;
        public int greenDuration;
        public int yellowDuration;

        public String colorName() {
            if (TrafficUpdate.RED.equals(color)) return "红";
            if (TrafficUpdate.YELLOW.equals(color)) return "黄";
            if (TrafficUpdate.GREEN.equals(color)) return "绿";
            return "未知";
        }

        public String directionName() {
            switch (direction) {
                case 1:
                    return "左转";
                case 2:
                    return "直行";
                case 3:
                    return "右转";
                case 4:
                    return "掉头";
                default:
                    return "前方";
            }
        }
    }
}
