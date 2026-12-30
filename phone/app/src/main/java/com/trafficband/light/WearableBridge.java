package com.trafficband.light;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import com.xiaomi.xms.wearable.Wearable;
import com.xiaomi.xms.wearable.auth.AuthApi;
import com.xiaomi.xms.wearable.auth.Permission;
import com.xiaomi.xms.wearable.message.MessageApi;
import com.xiaomi.xms.wearable.message.OnMessageReceivedListener;
import com.xiaomi.xms.wearable.node.Node;
import com.xiaomi.xms.wearable.node.NodeApi;
import com.xiaomi.xms.wearable.tasks.OnFailureListener;
import com.xiaomi.xms.wearable.tasks.OnSuccessListener;

import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Xiaomi Vela interconnect channel (phone <-> Vela quick app).
 *
 * Official order required by xms-wearable-lib:
 *   1. getConnectedNodes()
 *   2. isWearAppInstalled()
 *   3. AuthApi.requestPermission(DEVICE_MANAGER, NOTIFY)
 *   4. MessageApi.addListener()
 *
 * The APK applicationId and the RPK package must be identical and both packages must
 * be signed with the same certificate. The implementation is based on BandPad
 * (MIT), adapted to send countdown telemetry instead of receiving gestures.
 */
public final class WearableBridge {

    private static final WearableBridge INSTANCE = new WearableBridge();
    private static final long RETRY_MS = 15000L;

    private final Handler main = new Handler(Looper.getMainLooper());

    private final OnMessageReceivedListener listener = new OnMessageReceivedListener() {
        @Override
        public void onMessageReceived(String deviceId, byte[] message) {
            handlePayload(message);
        }
    };

    private final Runnable retryTask = new Runnable() {
        @Override
        public void run() {
            query();
        }
    };

    private Context app;
    private NodeApi nodeApi;
    private MessageApi messageApi;
    private AuthApi authApi;

    private volatile String nodeId;
    private volatile boolean listening;
    private volatile boolean registering;
    private volatile boolean querying;
    private volatile boolean permissionGranted;
    private volatile boolean appInstalled = true;
    private volatile boolean peerActive;
    private volatile int rxCount;
    private volatile boolean pendingLaunch;
    private volatile boolean launching;
    private volatile boolean launchRequested;
    private volatile String lastError = "";

    private WearableBridge() {
    }

    public static WearableBridge get() {
        return INSTANCE;
    }

    public void init(Context context) {
        if (app == null && context != null) {
            app = context.getApplicationContext();
        }
    }

    public synchronized void start() {
        if (app == null) {
            return;
        }
        try {
            if (nodeApi == null) {
                nodeApi = Wearable.getNodeApi(app);
            }
            if (messageApi == null) {
                messageApi = Wearable.getMessageApi(app);
            }
            if (authApi == null) {
                authApi = Wearable.getAuthApi(app);
            }
        } catch (Throwable t) {
            lastError = text(t.getMessage());
            UiLog.add("穿戴 SDK 初始化失败：" + lastError);
            return;
        }
        query();
    }

    /** Detach and reconnect manually. The Mi Fitness SDK only allows one listener per device. */
    public synchronized void reconnect() {
        final String id = nodeId;
        if (listening && messageApi != null && id != null) {
            UiLog.add("先解绑现有通道…");
            try {
                messageApi.removeListener(id)
                        .addOnSuccessListener(new OnSuccessListener<Void>() {
                            @Override
                            public void onSuccess(Void result) {
                                synchronized (WearableBridge.this) {
                                    listening = false;
                                    registering = false;
                                    permissionGranted = false;
                                    peerActive = false;
                                    launchRequested = false;
                                    pendingLaunch = true;
                                    nodeId = null;
                                }
                                UiLog.add("旧通道已解绑，重新连接");
                                start();
                            }
                        })
                        .addOnFailureListener(new OnFailureListener() {
                            @Override
                            public void onFailure(Exception e) {
                                UiLog.add("解绑失败：" + text(e.getMessage())
                                        + "，现有通道仍在运行，未做改动");
                            }
                        });
                return;
            } catch (Throwable t) {
                UiLog.add("解绑异常：" + text(t.getMessage()) + "，继续重连");
            }
        }
        listening = false;
        registering = false;
        permissionGranted = false;
        peerActive = false;
        launchRequested = false;
        pendingLaunch = true;
        nodeId = null;
        start();
    }

    /**
     * Ask the band to open the installed "红绿灯" RPK. Safe to call before the channel is
     * ready: the request is remembered and repeated once registration/listening finishes.
     */
    public void launchBandApp() {
        pendingLaunch = true;
        maybeLaunchBandApp();
    }

    private void maybeLaunchBandApp() {
        final String id = nodeId;
        if (!pendingLaunch || !listening || launching || nodeApi == null || id == null || !appInstalled) {
            return;
        }
        launching = true;
        UiLog.add("正在自动打开手环「红绿灯」…");
        try {
            nodeApi.launchWearApp(id, "/pages/index")
                    .addOnSuccessListener(new OnSuccessListener<Void>() {
                        @Override
                        public void onSuccess(Void result) {
                            launching = false;
                            pendingLaunch = false;
                            launchRequested = true;
                            UiLog.add("已请求打开手环「红绿灯」");
                        }
                    })
                    .addOnFailureListener(new OnFailureListener() {
                        @Override
                        public void onFailure(Exception e) {
                            UiLog.add("打开手环失败：" + text(e == null ? null : e.getMessage()) + "，重试另一入口");
                            launchFallback(id);
                        }
                    });
        } catch (Throwable t) {
            launching = false;
            pendingLaunch = true;
            lastError = text(t.getMessage());
            UiLog.add("打开手环异常：" + lastError);
            main.postDelayed(new Runnable() {
                @Override
                public void run() {
                    maybeLaunchBandApp();
                }
            }, 5000L);
        }
    }

    private void launchFallback(final String id) {
        try {
            nodeApi.launchWearApp(id, "pages/index")
                    .addOnSuccessListener(new OnSuccessListener<Void>() {
                        @Override
                        public void onSuccess(Void result) {
                            launching = false;
                            pendingLaunch = false;
                            launchRequested = true;
                            UiLog.add("已请求打开手环「红绿灯」");
                        }
                    })
                    .addOnFailureListener(new OnFailureListener() {
                        @Override
                        public void onFailure(Exception e) {
                            launching = false;
                            pendingLaunch = true;
                            lastError = text(e == null ? null : e.getMessage());
                            UiLog.add("自动打开手环未成功：" + lastError);
                            main.postDelayed(new Runnable() {
                                @Override
                                public void run() {
                                    maybeLaunchBandApp();
                                }
                            }, 8000L);
                        }
                    });
        } catch (Throwable t) {
            launching = false;
            pendingLaunch = true;
            lastError = text(t.getMessage());
            UiLog.add("自动打开手环异常：" + lastError);
        }
    }

    /** User-triggered first-time authorization. The band will show a confirmation prompt. */
    public void requestPermissionNow() {
        if (listening) {
            UiLog.add("通道已经在运行，不需要再申请权限");
            return;
        }
        final String id = nodeId;
        if (id == null) {
            UiLog.add("还没发现手环，先点「重新连接手环」");
            start();
            return;
        }
        UiLog.add("正在向手环申请权限，请在手环上点允许");
        ensurePermission(id, new Runnable() {
            @Override
            public void run() {
                register(id);
            }
        });
    }

    public boolean isListening() {
        return listening;
    }

    public boolean isPeerActive() {
        return peerActive;
    }

    public String statusText() {
        if (listening) {
            if (peerActive) {
                return "已连通（已收到手环消息 " + rxCount + " 条）";
            }
            if (launchRequested) {
                return "通道已建立；已请求打开手环，等待回执";
            }
            return "通道已建立，等待手环打开「红绿灯」快应用";
        }
        if (!appInstalled) {
            return "手环未安装「红绿灯」RPK";
        }
        if (nodeId != null) {
            if (registering) {
                return "正在注册通道…";
            }
            return permissionGranted ? "已授权，等待注册通道" : "已发现手环，等待授权";
        }
        return "等待小米运动健康连接手环";
    }

    public String permissionText() {
        if (permissionGranted) {
            return "已授权";
        }
        return nodeId == null ? "未知" : "未授权";
    }

    public String lastError() {
        return lastError;
    }

    private void query() {
        synchronized (this) {
            if (nodeApi == null || listening || querying) {
                return;
            }
            querying = true;
        }
        try {
            nodeApi.getConnectedNodes()
                    .addOnSuccessListener(new OnSuccessListener<List<Node>>() {
                        @Override
                        public void onSuccess(List<Node> nodes) {
                            synchronized (WearableBridge.this) {
                                querying = false;
                            }
                            onNodes(nodes);
                        }
                    })
                    .addOnFailureListener(new OnFailureListener() {
                        @Override
                        public void onFailure(Exception e) {
                            synchronized (WearableBridge.this) {
                                querying = false;
                            }
                            lastError = text(e.getMessage());
                            UiLog.add("查询手环失败：" + lastError);
                            scheduleRetry();
                        }
                    });
        } catch (Throwable t) {
            synchronized (this) {
                querying = false;
            }
            lastError = text(t.getMessage());
            UiLog.add("查询手环异常：" + lastError);
            scheduleRetry();
        }
    }

    private void onNodes(List<Node> nodes) {
        if (nodes == null || nodes.isEmpty()) {
            nodeId = null;
            UiLog.add("没发现已连接的手环，15 秒后重试（确认小米运动健康已连上手环）");
            scheduleRetry();
            return;
        }
        Node node = nodes.get(0);
        if (node == null || node.id == null) {
            scheduleRetry();
            return;
        }
        nodeId = node.id;
        UiLog.add("发现设备：" + (node.name == null ? node.id : node.name));
        checkInstalled(node.id);
    }

    private void checkInstalled(final String id) {
        final Runnable next = new Runnable() {
            @Override
            public void run() {
                register(id);
            }
        };
        try {
            nodeApi.isWearAppInstalled(id)
                    .addOnSuccessListener(new OnSuccessListener<Boolean>() {
                        @Override
                        public void onSuccess(Boolean installed) {
                            boolean ok = installed != null && installed;
                            appInstalled = ok;
                            if (ok) {
                                UiLog.add("手环端「红绿灯」快应用已安装");
                                ensurePermission(id, next);
                            } else {
                                UiLog.add("手环上没装「红绿灯」RPK：先用 AstroBox 安装 RPK，再点「重新连接手环」");
                                scheduleRetry();
                            }
                        }
                    })
                    .addOnFailureListener(new OnFailureListener() {
                        @Override
                        public void onFailure(Exception e) {
                            UiLog.add("查手环应用失败：" + text(e.getMessage()) + "，继续尝试授权");
                            ensurePermission(id, next);
                        }
                    });
        } catch (Throwable t) {
            UiLog.add("查手环应用异常：" + text(t.getMessage()));
            ensurePermission(id, next);
        }
    }

    private void ensurePermission(final String id, final Runnable next) {
        if (authApi == null) {
            next.run();
            return;
        }
        final Permission[] perms = new Permission[]{Permission.DEVICE_MANAGER, Permission.NOTIFY};
        try {
            authApi.checkPermissions(id, perms)
                    .addOnSuccessListener(new OnSuccessListener<boolean[]>() {
                        @Override
                        public void onSuccess(boolean[] granted) {
                            boolean all = granted != null && granted.length == perms.length;
                            if (all) {
                                for (boolean g : granted) {
                                    if (!g) {
                                        all = false;
                                        break;
                                    }
                                }
                            }
                            if (all) {
                                permissionGranted = true;
                                UiLog.add("手环权限已授权");
                                next.run();
                            } else {
                                requestPermission(id, perms, next);
                            }
                        }
                    })
                    .addOnFailureListener(new OnFailureListener() {
                        @Override
                        public void onFailure(Exception e) {
                            UiLog.add("查询权限失败：" + text(e.getMessage()) + "，改为直接申请");
                            requestPermission(id, perms, next);
                        }
                    });
        } catch (Throwable t) {
            UiLog.add("查询权限异常：" + text(t.getMessage()));
            requestPermission(id, perms, next);
        }
    }

    private void requestPermission(final String id, final Permission[] perms, final Runnable next) {
        try {
            UiLog.add("正在申请手环权限，手环上若弹出确认请点允许");
            authApi.requestPermission(id, perms)
                    .addOnSuccessListener(new OnSuccessListener<Permission[]>() {
                        @Override
                        public void onSuccess(Permission[] granted) {
                            permissionGranted = true;
                            UiLog.add("授权完成");
                            next.run();
                        }
                    })
                    .addOnFailureListener(new OnFailureListener() {
                        @Override
                        public void onFailure(Exception e) {
                            permissionGranted = false;
                            lastError = text(e.getMessage());
                            UiLog.add("权限申请失败：" + lastError + "，仍尝试注册监听");
                            next.run();
                        }
                    });
        } catch (Throwable t) {
            permissionGranted = false;
            lastError = text(t.getMessage());
            UiLog.add("权限申请异常：" + lastError);
            next.run();
        }
    }

    private void register(final String id) {
        synchronized (this) {
            if (listening) {
                UiLog.add("通道已经在运行，跳过重复注册");
                return;
            }
            if (registering) {
                UiLog.add("上一次注册还没结束，先等它完成");
                return;
            }
            registering = true;
        }
        try {
            messageApi.addListener(id, listener)
                    .addOnSuccessListener(new OnSuccessListener<Void>() {
                        @Override
                        public void onSuccess(Void result) {
                            synchronized (WearableBridge.this) {
                                listening = true;
                                registering = false;
                            }
                            UiLog.add("消息通道已就绪，可以打开手环上的「红绿灯」");
                            maybeLaunchBandApp();
                        }
                    })
                    .addOnFailureListener(new OnFailureListener() {
                        @Override
                        public void onFailure(Exception e) {
                            final String msg = text(e == null ? null : e.getMessage());
                            boolean dup = msg.contains("already") || msg.contains("exist")
                                    || msg.contains("registered")
                                    || (permissionGranted && msg.contains("permission"));
                            synchronized (WearableBridge.this) {
                                registering = false;
                                listening = dup;
                            }
                            if (dup) {
                                UiLog.add("注册被拒但通道其实还在（重复注册），继续正常使用");
                                return;
                            }
                            lastError = msg;
                            if (msg.contains("permission")) {
                                UiLog.add("注册监听被拒（权限未授予）：点「申请手环权限」并在手环上允许");
                            } else if (msg.contains("fingerprint") || msg.contains("signature")) {
                                UiLog.add("签名校验失败：APK 与 RPK 必须使用同一套签名");
                            } else if (msg.contains("not installed")) {
                                UiLog.add("手环端应用未安装或包名不一致：" + msg);
                            } else {
                                UiLog.add("注册监听失败：" + msg);
                            }
                            scheduleRetry();
                        }
                    });
        } catch (Throwable t) {
            synchronized (this) {
                registering = false;
            }
            lastError = text(t.getMessage());
            UiLog.add("注册监听异常：" + lastError);
            scheduleRetry();
        }
    }

    /** Send the current countdown snapshot to the band. Returns false when the channel is not ready. */
    public boolean sendLight(TrafficState.Snapshot snapshot) {
        if (snapshot == null || !snapshot.active) {
            return false;
        }
        try {
            JSONObject obj = new JSONObject();
            obj.put("t", "light");
            obj.put("c", snapshot.color);
            obj.put("n", snapshot.remaining);
            obj.put("d", snapshot.direction);
            obj.put("r", snapshot.road == null ? "" : snapshot.road);
            obj.put("m", snapshot.mode == null ? "nav" : snapshot.mode);
            // Let the band continue the learned phase cycle locally when the
            // phone app is frozen in the background by the system.
            obj.put("dr", snapshot.redDuration);
            obj.put("dg", snapshot.greenDuration);
            obj.put("dy", snapshot.yellowDuration);
            return send(obj.toString());
        } catch (Throwable t) {
            return false;
        }
    }

    public boolean sendIdle() {
        try {
            JSONObject obj = new JSONObject();
            obj.put("t", "idle");
            return send(obj.toString());
        } catch (Throwable t) {
            return false;
        }
    }

    /** Tell the band app to drop keep-screen-on and stop local wake state. */
    public boolean sendSleep() {
        try {
            JSONObject obj = new JSONObject();
            obj.put("t", "sleep");
            return send(obj.toString());
        } catch (Throwable t) {
            return false;
        }
    }

    private boolean send(String text) {
        final String id = nodeId;
        if (!listening || messageApi == null || id == null) {
            return false;
        }
        try {
            messageApi.sendMessage(id, text.getBytes(StandardCharsets.UTF_8));
            return true;
        } catch (Throwable t) {
            lastError = text(t.getMessage());
            return false;
        }
    }

    private void handlePayload(byte[] message) {
        if (message == null) {
            return;
        }
        String text = new String(message, StandardCharsets.UTF_8).trim();
        if (text.isEmpty()) {
            return;
        }
        if (text.length() > 1 && text.charAt(0) == '"' && text.charAt(text.length() - 1) == '"') {
            text = text.substring(1, text.length() - 1).replace("\\\"", "\"");
        }
        rxCount++;
        peerActive = true;
        if (rxCount == 1) {
            UiLog.add("收到手环首条消息，双向通道已打通");
        }
        try {
            JSONObject obj = new JSONObject(text);
            String type = obj.optString("t", "");
            if ("ping".equals(type)) {
                JSONObject pong = new JSONObject();
                pong.put("t", "pong");
                send(pong.toString());
            } else if ("hello".equals(type)) {
                UiLog.add("手环端已就绪");
            } else if (!"ack".equals(type)) {
                UiLog.add("收到手环消息：" + type);
            }
        } catch (Throwable ignored) {
            // Older/hand-written RPK versions may send plain text. Any message still proves liveness.
            UiLog.add("收到手环文本消息");
        }
    }

    private static String text(String s) {
        return s == null ? "未知错误" : s;
    }

    private void scheduleRetry() {
        main.removeCallbacks(retryTask);
        main.postDelayed(retryTask, RETRY_MS);
    }
}
