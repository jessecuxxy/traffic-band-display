package com.trafficband.light;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Parses the traffic-light part of AMap Auto's AUTONAVI_STANDARD_BROADCAST_SEND intent.
 *
 * Navigation packet (KEY_TYPE=60073):
 *   trafficLightStatus: 1 red, 4 green, 2/-1 yellow (observed values)
 *   dir: navigation direction, 1 left, 2 straight, 3 right
 *   redLightCountDownSeconds: seconds of the current phase
 *
 * Cruise packet (same KEY_TYPE, lightsData JSON array):
 *   status: 0 red, 1 green, 2 yellow
 *   dir: 1 left, 2 straight, 3 right
 *   countdown: seconds
 *
 * The field names and status values were documented by the open-source
 * AutoNavi_Hardware and Navi-Link projects; see README for links.
 */
public final class TrafficParser {

    private TrafficParser() {
    }

    public static TrafficUpdate parseNav(int status, int direction, int countdown) {
        String color = colorFromNavStatus(status);
        if (color == null) {
            return null;
        }
        return new TrafficUpdate(color, normalizeDirection(direction), countdown);
    }

    public static TrafficUpdate parseLightsData(String json) {
        if (json == null) {
            return null;
        }
        String text = json.trim();
        if (text.isEmpty() || "[]".equals(text)) {
            return null;
        }
        try {
            JSONArray array = new JSONArray(text);
            TrafficUpdate firstValid = null;
            for (int i = 0; i < array.length(); i++) {
                JSONObject item = array.optJSONObject(i);
                if (item == null) {
                    continue;
                }
                String color = colorFromCruiseStatus(item.optInt("status", -1));
                if (color == null) {
                    continue;
                }
                int dir = normalizeDirection(item.optInt("dir", 0));
                int countdown = item.optInt("countdown", 0);
                TrafficUpdate update = new TrafficUpdate(color, dir, countdown);
                if (firstValid == null) {
                    firstValid = update;
                }
                if (dir == 2) {
                    return update;
                }
            }
            return firstValid;
        } catch (Exception e) {
            return null;
        }
    }

    public static String colorFromNavStatus(int status) {
        switch (status) {
            case 1:
            case 21:
                return TrafficUpdate.RED;
            case 4:
            case 23:
                return TrafficUpdate.GREEN;
            case 2:
            case 22:
            case -1:
                return TrafficUpdate.YELLOW;
            default:
                return null;
        }
    }

    public static String colorFromCruiseStatus(int status) {
        switch (status) {
            case 0:
            case 21:
                return TrafficUpdate.RED;
            case 1:
            case 23:
                return TrafficUpdate.GREEN;
            case 2:
            case 22:
                return TrafficUpdate.YELLOW;
            default:
                return null;
        }
    }

    public static int normalizeDirection(int dir) {
        if (dir >= 1 && dir <= 4) {
            return dir;
        }
        return 0;
    }
}
