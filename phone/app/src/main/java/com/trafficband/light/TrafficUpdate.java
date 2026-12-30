package com.trafficband.light;

/** One parsed traffic-light observation. Pure Java so it can be unit-tested on the host. */
public final class TrafficUpdate {

    public static final String RED = "red";
    public static final String YELLOW = "yellow";
    public static final String GREEN = "green";

    public final String color;
    public final int direction;
    public final int remaining;

    public TrafficUpdate(String color, int direction, int remaining) {
        this.color = color;
        this.direction = direction;
        this.remaining = Math.max(0, Math.min(999, remaining));
    }
}
