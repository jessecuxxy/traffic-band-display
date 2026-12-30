package com.trafficband.light;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

public class TrafficParserTest {

    @Test
    public void navRedRight() {
        TrafficUpdate update = TrafficParser.parseNav(1, 3, 25);
        assertNotNull(update);
        assertEquals(TrafficUpdate.RED, update.color);
        assertEquals(3, update.direction);
        assertEquals(25, update.remaining);
    }

    @Test
    public void navGreenLeft() {
        TrafficUpdate update = TrafficParser.parseNav(4, 1, 30);
        assertNotNull(update);
        assertEquals(TrafficUpdate.GREEN, update.color);
        assertEquals(1, update.direction);
    }

    @Test
    public void navYellowAccepted() {
        assertNotNull(TrafficParser.parseNav(-1, 2, 3));
        assertNotNull(TrafficParser.parseNav(2, 2, 3));
    }

    @Test
    public void unknownNavStatusIgnored() {
        assertNull(TrafficParser.parseNav(99, 2, 10));
    }

    @Test
    public void cruisePrefersStraight() {
        String json = "[{\"status\":0,\"countdown\":18,\"dir\":1},"
                + "{\"status\":1,\"countdown\":12,\"dir\":2},"
                + "{\"status\":0,\"countdown\":25,\"dir\":3}]";
        TrafficUpdate update = TrafficParser.parseLightsData(json);
        assertNotNull(update);
        assertEquals(TrafficUpdate.GREEN, update.color);
        assertEquals(2, update.direction);
        assertEquals(12, update.remaining);
    }

    @Test
    public void cruiseFallsBackToFirstValid() {
        String json = "[{\"status\":2,\"countdown\":4,\"dir\":1},"
                + "{\"status\":1,\"countdown\":12,\"dir\":3}]";
        TrafficUpdate update = TrafficParser.parseLightsData(json);
        assertNotNull(update);
        assertEquals(TrafficUpdate.YELLOW, update.color);
        assertEquals(1, update.direction);
    }

    @Test
    public void emptyCruiseArrayIgnored() {
        assertNull(TrafficParser.parseLightsData("[]"));
        assertNull(TrafficParser.parseLightsData("not json"));
        assertNull(TrafficParser.parseLightsData(null));
    }
}
