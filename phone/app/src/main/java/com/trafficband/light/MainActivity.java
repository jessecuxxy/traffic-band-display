package com.trafficband.light;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/** Single-screen dashboard and self-check UI for the traffic-light band companion. */
public class MainActivity extends Activity {

    /** Notification opens the status UI; launcher/OPPO shortcut runs the auto flow. */
    public static final String EXTRA_SHOW_STATUS = "show_status";

    private static final int REQ_NOTIFICATIONS = 41;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Runnable refreshTask = new Runnable() {
        @Override
        public void run() {
            updateStatus();
            logView.setText(UiLog.dump());
            ui.postDelayed(this, 700L);
        }
    };

    private TextView statusView;
    private TextView logView;
    private Button testButton;
    private int testStep;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (savedInstanceState == null && !getIntent().getBooleanExtra(EXTRA_SHOW_STATUS, false)) {
            autoStartInBackgroundAndHome();
            return;
        }
        setContentView(buildUi());

        WearableBridge.get().init(this);
        TrafficService.start(this);
        UiLog.add("应用已启动");

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIFICATIONS);
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (intent != null) {
            setIntent(intent);
        }
        if (intent != null && !intent.getBooleanExtra(EXTRA_SHOW_STATUS, false)) {
            // The app task may already exist with the status page on top;
            // OPPO's "打开应用" can resume it instead of creating a new
            // activity. Still auto-start AMap and return to home.
            autoStartInBackgroundAndHome();
        }
    }

    /**
     * Start the service, launch AMap Auto, then bring the system home screen
     * to the front. AMap stays in the background. Both launches happen from
     * this foreground activity, so they are allowed even on Android 15.
     */
    private void autoStartInBackgroundAndHome() {
        WearableBridge.get().init(this);
        TrafficService.start(this);

        Intent home = new Intent(Intent.ACTION_MAIN);
        home.addCategory(Intent.CATEGORY_HOME);
        home.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);

        Intent amap = null;
        try {
            amap = getPackageManager().getLaunchIntentForPackage("com.autonavi.amapauto");
        } catch (Throwable ignored) {
        }
        if (amap != null) {
            amap.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        }
        try {
            if (amap != null) {
                startActivities(new Intent[]{amap, home});
            } else {
                startActivity(home);
            }
        } catch (Throwable first) {
            try {
                if (amap != null) {
                    startActivity(amap);
                }
            } catch (Throwable ignored) {
            }
            try {
                startActivity(home);
            } catch (Throwable ignored) {
            }
        }
        finish();
    }

    @Override
    protected void onResume() {
        super.onResume();
        ui.removeCallbacks(refreshTask);
        ui.post(refreshTask);
    }

    @Override
    protected void onPause() {
        super.onPause();
        ui.removeCallbacks(refreshTask);
    }

    @Override
    protected void onDestroy() {
        ui.removeCallbacks(refreshTask);
        super.onDestroy();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_NOTIFICATIONS) {
            boolean granted = grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED;
            UiLog.add(granted ? "通知权限已允许" : "通知权限被拒绝（服务仍可运行，但通知栏不显示）");
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private GradientDrawable rounded(int color, int radiusDp) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radiusDp));
        return drawable;
    }

    private Button buildButton(String label, int background, View.OnClickListener listener) {
        Button button = new Button(this);
        button.setAllCaps(false);
        button.setText(label);
        button.setTextSize(15f);
        button.setTextColor(0xFFF5F5F7);
        button.setBackgroundTintList(android.content.res.ColorStateList.valueOf(background));
        button.setGravity(Gravity.CENTER);
        button.setMinHeight(dp(48));
        button.setPadding(dp(14), dp(8), dp(14), dp(8));
        button.setOnClickListener(listener);
        return button;
    }

    private void addButton(LinearLayout parent, String label, int background, View.OnClickListener listener) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        params.topMargin = dp(8);
        parent.addView(buildButton(label, background, listener), params);
    }

    private View buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF0D0D0F);
        root.setPadding(dp(20), dp(28), dp(20), dp(24));

        TextView title = new TextView(this);
        title.setText("车用红绿灯");
        title.setTextSize(25f);
        title.setTextColor(0xFFF5F5F7);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        root.addView(title);

        TextView subtitle = new TextView(this);
        subtitle.setText("高德车机版 → 小米手环 9 · 实时红灯/黄灯/绿灯读秒");
        subtitle.setTextSize(13f);
        subtitle.setTextColor(0xFF8E8E93);
        LinearLayout.LayoutParams subParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subParams.topMargin = dp(6);
        root.addView(subtitle, subParams);

        statusView = new TextView(this);
        statusView.setTextSize(13f);
        statusView.setTextColor(0xFFD1D1D6);
        statusView.setLineSpacing(dp(4), 1f);
        statusView.setPadding(dp(14), dp(14), dp(14), dp(14));
        statusView.setBackground(rounded(0xFF1C1C1E, 14));
        LinearLayout.LayoutParams statusParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        statusParams.topMargin = dp(16);
        root.addView(statusView, statusParams);

        addButton(root, "一键车机联动（测试）", 0xFF1D9E75, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                UiLog.add("用户点按：一键车机联动");
                startActivity(new Intent(MainActivity.this, CarModeActivity.class));
            }
        });

        addButton(root, "启动监听（保持手环显示）", 0xFF1D9E75, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                TrafficService.start(MainActivity.this);
                UiLog.add("用户启动监听");
                updateStatus();
            }
        });

        addButton(root, "停止监听", 0xFF3A3A3C, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                TrafficService.stop(MainActivity.this);
                UiLog.add("用户停止监听");
                updateStatus();
            }
        });

        addButton(root, "打开高德车机版", 0xFF2C2C2E, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openAmapAuto();
            }
        });

        testButton = buildButton("试灯：红灯 12 秒 → 下次黄灯", 0xFF2C2C2E, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                injectTestLight();
            }
        });
        LinearLayout.LayoutParams testParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        testParams.topMargin = dp(8);
        root.addView(testButton, testParams);

        addButton(root, "重新连接手环", 0xFF2C2C2E, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!TrafficService.isRunning()) {
                    TrafficService.start(MainActivity.this);
                }
                UiLog.add("用户手动重连手环");
                WearableBridge.get().init(MainActivity.this);
                WearableBridge.get().reconnect();
            }
        });

        addButton(root, "申请手环权限（首次可能用到）", 0xFF2C2C2E, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                WearableBridge.get().init(MainActivity.this);
                WearableBridge.get().requestPermissionNow();
            }
        });

        addButton(root, "关闭电池优化 / 允许后台运行", 0xFF2C2C2E, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                requestIgnoreBattery();
            }
        });

        addButton(root, "OPPO 自启动设置", 0xFF2C2C2E, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openOppoAutoStart();
            }
        });

        addButton(root, "打开 OPPO 快捷指令（配置车机联动）", 0xFF2C2C2E, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openOppoShortcuts();
            }
        });

        TextView usage = new TextView(this);
        usage.setText("手机端无感（已配置，不需要车机蓝牙或车机屏幕）：在 OPPO「快捷指令 → 我的 → 自动指令」里，"
                + "「手环 9 连接」会同时打开「车用红绿灯」和「高德地图车机版」；「手环 9 断开」会关闭「车用红绿灯」。"
                + "手环放在车内，上车后它和手机重连即触发；App 会自动拉起手环「红绿灯」并保持显示，高德车机版开始导航/巡航后即可收到灯号。"
                + "离开后手环断开，App 会被关闭；手环端约 12 秒无数据会自动熄屏。"
                + "高德车机版是手机上的 App（不是车机上的导航）；手机版高德不会发送这个红绿灯广播。");
        usage.setTextSize(12f);
        usage.setTextColor(0xFF8E8E93);
        usage.setLineSpacing(dp(3), 1f);
        LinearLayout.LayoutParams usageParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        usageParams.topMargin = dp(18);
        root.addView(usage, usageParams);

        TextView caution = new TextView(this);
        caution.setText("安全提示：倒计时来自高德的大数据推估，不是交警官方数据，可能缺失或滞后。"
                + "始终以现场信号灯和交通规则为准，驾驶中不要操作手机或分心看屏幕。");
        caution.setTextSize(12f);
        caution.setTextColor(0xFFF59E0B);
        caution.setLineSpacing(dp(3), 1f);
        LinearLayout.LayoutParams cautionParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cautionParams.topMargin = dp(10);
        root.addView(caution, cautionParams);

        TextView logTitle = new TextView(this);
        logTitle.setText("运行记录");
        logTitle.setTextSize(14f);
        logTitle.setTextColor(0xFF32D74B);
        LinearLayout.LayoutParams logTitleParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        logTitleParams.topMargin = dp(22);
        root.addView(logTitle, logTitleParams);

        logView = new TextView(this);
        logView.setTextSize(11f);
        logView.setTextColor(0xFF98989D);
        logView.setTypeface(Typeface.MONOSPACE);
        logView.setLineSpacing(dp(4), 1f);
        logView.setText(UiLog.dump());
        LinearLayout.LayoutParams logParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        logParams.topMargin = dp(8);
        root.addView(logView, logParams);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(0xFF0D0D0F);
        scroll.addView(root);
        if (Build.VERSION.SDK_INT >= 35) {
            // Android 15+ draws target-35 apps edge to edge. Keep the content clear of the bars.
            scroll.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
                @Override
                public android.view.WindowInsets onApplyWindowInsets(View v, android.view.WindowInsets insets) {
                    android.graphics.Insets bars = insets.getInsets(android.view.WindowInsets.Type.systemBars());
                    v.setPadding(0, bars.top, 0, bars.bottom);
                    return insets;
                }
            });
        }
        return scroll;
    }

    private void updateStatus() {
        TrafficState.Snapshot snapshot = TrafficState.snapshot(SystemClock.elapsedRealtime());
        boolean notifications = true;
        try {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            notifications = nm == null || nm.areNotificationsEnabled();
        } catch (Throwable ignored) {
        }

        StringBuilder sb = new StringBuilder();
        sb.append("监听服务：").append(TrafficService.isRunning() ? "运行中" : "未启动");
        sb.append("\n手环通道：").append(WearableBridge.get().statusText());
        sb.append("\n手环权限：").append(WearableBridge.get().permissionText());
        sb.append("\n系统通知：").append(notifications ? "已允许" : "未允许");
        sb.append("\n高德数据：");
        if (snapshot.active) {
            sb.append(snapshot.colorName()).append("灯 ")
                    .append(snapshot.remaining).append(" 秒 · ")
                    .append(snapshot.directionName());
            String mode = "nav".equals(snapshot.mode) ? "导航"
                    : "cruise".equals(snapshot.mode) ? "巡航"
                    : "test".equals(snapshot.mode) ? "试灯" : snapshot.mode;
            sb.append(" · ").append(mode);
            if (snapshot.predicted) {
                sb.append("（推算）");
            }
            if (snapshot.road != null && !snapshot.road.isEmpty()) {
                sb.append(" · ").append(snapshot.road);
            }
        } else {
            sb.append("等待高德车机版导航数据");
        }
        statusView.setText(sb.toString());

        if (testButton != null) {
            String[] labels = {
                    "试灯：红灯 12 秒 → 下次黄灯",
                    "试灯：黄灯 4 秒 → 下次绿灯",
                    "试灯：绿灯 15 秒 → 下次红灯"
            };
            testButton.setText(labels[testStep % labels.length]);
        }
    }

    private void injectTestLight() {
        String[] colors = {TrafficUpdate.RED, TrafficUpdate.YELLOW, TrafficUpdate.GREEN};
        int[] seconds = {12, 4, 15};
        String[] names = {"红灯", "黄灯", "绿灯"};
        int i = testStep % colors.length;
        testStep++;
        if (!TrafficService.isRunning()) {
            TrafficService.start(this);
        }
        TrafficState.injectTest(new TrafficUpdate(colors[i], 2, seconds[i]), SystemClock.elapsedRealtime());
        UiLog.add("试灯：" + names[i] + " " + seconds[i] + " 秒（直行）");
        updateStatus();
    }

    private void openAmapAuto() {
        Intent launch = getPackageManager().getLaunchIntentForPackage("com.autonavi.amapauto");
        if (launch == null) {
            UiLog.add("未安装高德车机版");
            new AlertDialog.Builder(this)
                    .setTitle("未安装高德车机版")
                    .setMessage("本方案需要高德地图车机版（包名 com.autonavi.amapauto）。"
                            + "手机版高德地图不会广播红绿灯倒计时。\n\n"
                            + "安装车机版后，在里面开始导航即可。")
                    .setPositiveButton("知道了", null)
                    .show();
            return;
        }
        try {
            startActivity(launch);
            UiLog.add("已打开高德车机版");
        } catch (Throwable t) {
            UiLog.add("打开高德车机版失败：" + t.getMessage());
        }
    }

    private boolean isIgnoringBattery() {
        try {
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            return pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());
        } catch (Throwable t) {
            return false;
        }
    }

    private void requestIgnoreBattery() {
        if (isIgnoringBattery()) {
            Toast.makeText(this, "已经在电池优化白名单中", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            startActivity(new Intent(
                    Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:" + getPackageName())));
            UiLog.add("打开电池优化白名单申请");
        } catch (Throwable t) {
            openAppDetails();
            Toast.makeText(this, "请在「耗电管理」里选允许后台运行", Toast.LENGTH_LONG).show();
        }
    }

    private void openOppoShortcuts() {
        try {
            Intent intent = new Intent();
            intent.setComponent(new ComponentName(
                    "com.coloros.shortcuts",
                    "com.coloros.shortcuts.ui.MainActivity"));
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
            UiLog.add("已打开 OPPO 快捷指令");
        } catch (Throwable t) {
            UiLog.add("打开 OPPO 快捷指令失败：" + t.getClass().getSimpleName());
            Toast.makeText(this, "请手动打开 OPPO「快捷指令」", Toast.LENGTH_LONG).show();
        }
    }

    private void openOppoAutoStart() {
        ComponentName[] candidates = new ComponentName[]{
                new ComponentName("com.coloros.safecenter",
                        "com.coloros.safecenter.permission.startup.StartupAppListActivity"),
                new ComponentName("com.oplus.safecenter",
                        "com.oplus.safecenter.permission.startup.StartupAppListActivity"),
                new ComponentName("com.oplus.safecenter",
                        "com.oplus.safecenter.permission.ui.AutoStartManagementActivity"),
                new ComponentName("com.coloros.safecenter",
                        "com.coloros.safecenter.permission.ui.AutoStartManagementActivity"),
                new ComponentName("com.oppo.safe",
                        "com.oppo.safe.permission.startup.StartupAppListActivity")
        };
        for (ComponentName candidate : candidates) {
            try {
                Intent intent = new Intent();
                intent.setComponent(candidate);
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(intent);
                UiLog.add("已打开 OPPO 自启动设置");
                return;
            } catch (Throwable ignored) {
            }
        }
        openAppDetails();
        Toast.makeText(this, "请在应用信息里允许自启动和后台运行", Toast.LENGTH_LONG).show();
    }

    private void openAppDetails() {
        try {
            startActivity(new Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + getPackageName())));
        } catch (Throwable ignored) {
        }
    }
}
