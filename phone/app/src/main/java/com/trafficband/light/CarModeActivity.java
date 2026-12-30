package com.trafficband.light;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

/**
 * Invisible entry used by an OPPO quick command (or a manual tap):
 * car Bluetooth connected -> open this activity -> start the foreground listener,
 * open the band RPK, and bring the AMap Auto app to the foreground.
 */
public class CarModeActivity extends Activity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        try {
            UiLog.add("车机联动入口被触发");
            TrafficService.start(this);
            WearableBridge.get().init(this);
            WearableBridge.get().launchBandApp();
            openAmapAuto();
        } finally {
            finish();
        }
    }

    private void openAmapAuto() {
        Intent launch = getPackageManager().getLaunchIntentForPackage("com.autonavi.amapauto");
        if (launch == null) {
            UiLog.add("车机联动：未安装高德车机版");
            return;
        }
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        try {
            startActivity(launch);
            UiLog.add("车机联动：已打开高德车机版");
        } catch (Throwable t) {
            UiLog.add("车机联动：打开高德车机版失败 " + t.getClass().getSimpleName());
        }
    }
}
