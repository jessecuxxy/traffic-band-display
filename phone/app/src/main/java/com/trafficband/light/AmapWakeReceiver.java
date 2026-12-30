package com.trafficband.light;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Manifest receiver for AMap Auto traffic-light broadcasts.
 *
 * The OPPO automation normally starts the activity/service when the band
 * connects. This receiver is an extra guarantee for cruise mode: once AMap
 * Auto enters cruise and emits traffic-light data, the service can start
 * itself and open the band display even if the activity was not launched
 * for this drive.
 *
 * It only wakes on a real traffic-light packet (KEY_TYPE=60073); it never
 * starts anything for clear/empty packets.
 */
public class AmapWakeReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        if (context == null || intent == null) {
            return;
        }
        if (!TrafficService.ACTION_AMAP.equals(intent.getAction())) {
            return;
        }
        if (TrafficService.isRunning()) {
            // The running service already has its own dynamic receiver.
            return;
        }
        if (intent.getIntExtra("KEY_TYPE", 0) != 60073) {
            return;
        }
        boolean clear = intent.getBooleanExtra("clearLights", false)
                || intent.getBooleanExtra("EXTRA_CLEAR_LIGHTS", false);
        if (clear) {
            return;
        }
        String lightsData = intent.getStringExtra("lightsData");
        boolean hasLights = lightsData != null && lightsData.trim().length() > 2;
        boolean hasNavLight = intent.hasExtra("trafficLightStatus");
        if (!hasLights && !hasNavLight) {
            return;
        }
        try {
            TrafficService.start(context);
            UiLog.add("高德信号灯唤醒后台服务");
        } catch (Throwable t) {
            // Android may reject a background FGS start. OPPO's automation
            // or the next foreground launch remains the fallback.
            UiLog.add("高德唤醒服务失败：" + t.getClass().getSimpleName());
        }
    }
}
