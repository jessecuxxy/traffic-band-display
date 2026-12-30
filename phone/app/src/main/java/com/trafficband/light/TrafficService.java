package com.trafficband.light;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;

/**
 * Foreground service that:
 *   1. listens to AMap Auto's global broadcast,
 *   2. keeps the current countdown alive between broadcasts,
 *   3. sends a small JSON frame to the Xiaomi Band 9 Vela app every second,
 *   4. holds a partial wake lock so the countdown still refreshes with the phone screen off.
 */
public class TrafficService extends Service {

    public static final String ACTION_AMAP = "AUTONAVI_STANDARD_BROADCAST_SEND";
    private static final String ACTION_STOP = "com.trafficband.light.action.STOP";
    private static final String CHANNEL_ID = "traffic_band";
    private static final int NOTIFICATION_ID = 1001;

    private static volatile boolean running;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private BroadcastReceiver amapReceiver;
    private PowerManager.WakeLock wakeLock;
    private NotificationManager notificationManager;
    private boolean tickerStarted;
    private long lastIdlePushAt;
    private String lastLoggedState = "";

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            pushCurrentState();
            handler.postDelayed(this, 1000L);
        }
    };

    public static void start(Context context) {
        Intent intent = new Intent(context, TrafficService.class);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(intent);
        } else {
            context.startService(intent);
        }
    }

    public static void stop(Context context) {
        context.stopService(new Intent(context, TrafficService.class));
    }

    public static boolean isRunning() {
        return running;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        running = true;
        notificationManager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        createChannel();
        registerAmapReceiver();
        WearableBridge.get().init(this);

        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        if (pm != null) {
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "TrafficBand:service");
            try {
                wakeLock.acquire();
            } catch (Throwable t) {
                UiLog.add("获取后台唤醒锁失败：" + t.getMessage());
            }
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            stopSelf();
            return START_NOT_STICKY;
        }

        try {
            Notification notification = buildNotification();
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(NOTIFICATION_ID, notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
            } else {
                startForeground(NOTIFICATION_ID, notification);
            }
        } catch (Throwable t) {
            UiLog.add("启动前台服务失败：" + t.getMessage());
            stopSelf();
            return START_NOT_STICKY;
        }

        WearableBridge.get().start();
        WearableBridge.get().launchBandApp();
        if (!tickerStarted) {
            tickerStarted = true;
            handler.post(ticker);
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacks(ticker);
        tickerStarted = false;
        try {
            WearableBridge.get().sendSleep();
        } catch (Throwable ignored) {
        }
        TrafficState.clear();
        if (amapReceiver != null) {
            try {
                unregisterReceiver(amapReceiver);
            } catch (Throwable ignored) {
            }
            amapReceiver = null;
        }
        if (wakeLock != null && wakeLock.isHeld()) {
            try {
                wakeLock.release();
            } catch (Throwable ignored) {
            }
        }
        running = false;
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void createChannel() {
        if (notificationManager == null) {
            return;
        }
        NotificationChannel channel = new NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel),
                NotificationManager.IMPORTANCE_LOW);
        channel.setDescription(getString(R.string.notification_channel_desc));
        channel.setShowBadge(false);
        notificationManager.createNotificationChannel(channel);
    }

    private Notification buildNotification() {
        Intent open = new Intent(this, MainActivity.class);
        open.putExtra(MainActivity.EXTRA_SHOW_STATUS, true);
        open.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent openPending = PendingIntent.getActivity(
                this, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Intent stop = new Intent(this, TrafficService.class).setAction(ACTION_STOP);
        PendingIntent stopPending = PendingIntent.getService(
                this, 1, stop,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification.Builder builder = new Notification.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(getString(R.string.notification_title))
                .setContentText(getString(R.string.notification_text))
                .setContentIntent(openPending)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setCategory(Notification.CATEGORY_SERVICE)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .addAction(new Notification.Action.Builder(
                        R.drawable.ic_notification, "停止", stopPending).build());
        return builder.build();
    }

    private void pushCurrentState() {
        TrafficState.Snapshot snapshot = TrafficState.snapshot(SystemClock.elapsedRealtime());
        WearableBridge bridge = WearableBridge.get();
        if (snapshot.active) {
            bridge.sendLight(snapshot);
        } else {
            long now = SystemClock.elapsedRealtime();
            if (now - lastIdlePushAt >= 3000L) {
                lastIdlePushAt = now;
                bridge.sendIdle();
            }
        }
    }

    private void registerAmapReceiver() {
        amapReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                handleAmapIntent(intent);
            }
        };
        IntentFilter filter = new IntentFilter(ACTION_AMAP);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(amapReceiver, filter, Context.RECEIVER_EXPORTED);
        } else {
            registerReceiver(amapReceiver, filter);
        }
        UiLog.add("开始监听高德车机版红绿灯广播");
    }

    private void handleAmapIntent(Intent intent) {
        if (intent == null || !ACTION_AMAP.equals(intent.getAction())) {
            return;
        }
        int keyType = intent.getIntExtra("KEY_TYPE", 0);
        long now = SystemClock.elapsedRealtime();

        if (keyType == 60073) {
            String lightsData = intent.getStringExtra("lightsData");
            boolean clear = intent.getBooleanExtra("clearLights", false)
                    || intent.getBooleanExtra("EXTRA_CLEAR_LIGHTS", false);
            if (clear || (lightsData != null && "[]".equals(lightsData.trim()))) {
                // Keep the phase predictor running; a clear packet often just
                // means AMap stopped reporting, not that the light vanished.
                TrafficState.onSourceClear(now);
                UiLog.add("高德清除了灯号，继续按推算显示");
                return;
            }

            TrafficUpdate update = null;
            String mode = null;
            if (lightsData != null && lightsData.trim().length() > 2) {
                update = TrafficParser.parseLightsData(lightsData);
                if (update != null) {
                    mode = "cruise";
                }
            }
            if (update == null && intent.hasExtra("trafficLightStatus")) {
                update = TrafficParser.parseNav(
                        intent.getIntExtra("trafficLightStatus", 0),
                        intent.getIntExtra("dir", 0),
                        intent.getIntExtra("redLightCountDownSeconds", 0));
                if (update != null) {
                    mode = "nav";
                }
            }
            if (update != null) {
                boolean changed = TrafficState.update(update, mode, null, now);
                String summary = mode + " " + update.color + " dir=" + update.direction;
                if (changed || !summary.equals(lastLoggedState)) {
                    lastLoggedState = summary;
                    UiLog.add("高德信号灯：" + (TrafficUpdate.RED.equals(update.color) ? "红灯"
                            : TrafficUpdate.GREEN.equals(update.color) ? "绿灯" : "黄灯")
                            + " " + update.remaining + " 秒 · 方向 " + update.direction
                            + (("nav".equals(mode)) ? " · 导航" : " · 巡航"));
                }
            }
            return;
        }

        if (keyType == 10001) {
            String road = intent.getStringExtra("CUR_ROAD_NAME");
            if (TrafficState.setRoad(road, now)) {
                UiLog.add("当前道路：" + road);
            }
            return;
        }

        if (keyType == 60021) {
            String road = intent.getStringExtra("curRoadName");
            if (TrafficState.setRoad(road, now)) {
                UiLog.add("当前道路：" + road);
            }
        }
    }
}
