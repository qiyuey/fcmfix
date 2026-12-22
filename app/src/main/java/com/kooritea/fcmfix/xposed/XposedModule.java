package com.kooritea.fcmfix.xposed;

import android.annotation.SuppressLint;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.UserManager;
import android.util.Log;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;

import com.kooritea.fcmfix.libxposed.XC_MethodHook;
import com.kooritea.fcmfix.libxposed.XposedBridge;
import com.kooritea.fcmfix.libxposed.XposedHelpers;

import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

import static android.content.Context.NOTIFICATION_SERVICE;

public abstract class XposedModule {
    static final class ConfigSnapshot {
        static final ConfigSnapshot EMPTY = new ConfigSnapshot(Collections.emptySet(), false, false, false, false);

        final Set<String> allowList;
        final boolean disableAutoCleanNotification;
        final boolean includeIceBoxDisableApp;
        final boolean noResponseNotification;
        final boolean loaded;

        ConfigSnapshot(
                Set<String> allowList,
                boolean disableAutoCleanNotification,
                boolean includeIceBoxDisableApp,
                boolean noResponseNotification,
                boolean loaded
        ) {
            this.allowList = Collections.unmodifiableSet(new HashSet<>(allowList));
            this.disableAutoCleanNotification = disableAutoCleanNotification;
            this.includeIceBoxDisableApp = includeIceBoxDisableApp;
            this.noResponseNotification = noResponseNotification;
            this.loaded = loaded;
        }
    }

    private static volatile String selfPackageName = "UNKNOWN";

    protected final ClassLoader classLoader;
    static final String TAG = "FcmFix";
    private static volatile ConfigSnapshot configSnapshot = ConfigSnapshot.EMPTY;

    @SuppressLint("StaticFieldLeak")
    protected static volatile Context context = null;
    private static final List<XposedModule> instances = new CopyOnWriteArrayList<>();
    private static final AtomicBoolean isInitReceiver = new AtomicBoolean(false);
    public static volatile boolean isBootComplete = false;
    private static final AtomicBoolean reloadScheduled = new AtomicBoolean(false);
    private static final ExecutorService configExecutor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "FcmFix-ConfigLoader");
        t.setDaemon(true);
        return t;
    });

    protected XposedModule(final ClassLoader classLoader) {
        this.classLoader = classLoader;
        instances.add(this);
        if (instances.size() == 1) {
            initContext(classLoader);
        } else {
            Context ctx = context;
            if (ctx != null && isUserUnlocked(ctx)) {
                try {
                    onCanReadConfig();
                } catch (Throwable e) {
                    printLog(String.valueOf(e.getMessage()));
                }
            }
        }
    }

    public static void setSelfPackageName(String packageName) {
        selfPackageName = packageName;
    }

    private static boolean isUserUnlocked(Context ctx) {
        UserManager userManager = ctx.getSystemService(UserManager.class);
        return userManager != null && userManager.isUserUnlocked();
    }

    private static void initContext(final ClassLoader classLoader) {
        XposedHelpers.findAndHookMethod("android.content.ContextWrapper", classLoader, "attachBaseContext", Context.class, new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam methodHookParam) {
                if (methodHookParam.hasThrowable()) {
                    return;
                }
                if (context == null && methodHookParam.thisObject instanceof Context ctx) {
                    context = ctx;
                    if (isUserUnlocked(ctx)) {
                        callAllOnCanReadConfig();
                    } else {
                        IntentFilter userUnlockIntentFilter = new IntentFilter(Intent.ACTION_USER_UNLOCKED);
                        registerExportedReceiver(ctx, unlockBroadcastReceive, userUnlockIntentFilter);
                    }
                }
            }
        });
    }

    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    private static void registerExportedReceiver(Context ctx, BroadcastReceiver receiver, IntentFilter filter) {
        if (Build.VERSION.SDK_INT >= 34) {
            ctx.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED);
        } else {
            ctx.registerReceiver(receiver, filter);
        }
    }

    private static void callAllOnCanReadConfig() {
        initReceiver();
        onUpdateConfig();
        if ("android".equals(getSelfPackageName())) {
            Thread bootWait = new Thread(() -> {
                try {
                    Thread.sleep(60000);
                    isBootComplete = true;
                    printLog("Boot Complete");
                } catch (Throwable e) {
                    printLog(String.valueOf(e.getMessage()));
                }
            }, "FcmFix-BootWait");
            bootWait.setDaemon(true);
            bootWait.start();
        } else {
            isBootComplete = true;
        }
        for (XposedModule instance : instances) {
            try {
                instance.onCanReadConfig();
            } catch (Throwable e) {
                printLog(String.valueOf(e.getMessage()));
            }
        }
    }

    protected void onCanReadConfig() throws Throwable {
    }

    protected static void printLog(String text) {
        printLog(text, false);
    }

    protected static void printLog(String text, boolean isDiagnosticsLog) {
        String safeText = text == null ? "" : text;
        Log.d(TAG, safeText);
        Context ctx = context;
        if (isDiagnosticsLog && ctx != null) {
            Intent log = new Intent("com.kooritea.fcmfix.log");
            log.setPackage("com.google.android.gms");
            log.putExtra("text", "[" + getSelfPackageName() + "]" + safeText);
            try {
                ctx.sendBroadcast(log);
                return;
            } catch (Throwable ignored) {
                // Fall back to XposedBridge.log below.
            }
        }
        XposedBridge.log("[fcmfix] [" + getSelfPackageName() + "]" + safeText);
    }

    protected void checkUserDeviceUnlockAndUpdateConfig() {
        Context ctx = context;
        if (ctx != null && isUserUnlocked(ctx)) {
            try {
                onUpdateConfig();
            } catch (Throwable e) {
                printLog("更新配置文件失败: " + e.getMessage());
            }
        }
    }

    private static final BroadcastReceiver unlockBroadcastReceive = new BroadcastReceiver() {
        @Override
        public void onReceive(Context _context, Intent intent) {
            if (intent != null && Intent.ACTION_USER_UNLOCKED.equals(intent.getAction())) {
                Context ctx = context;
                if (ctx != null) {
                    try {
                        ctx.unregisterReceiver(unlockBroadcastReceive);
                    } catch (Throwable ignored) {
                    }
                }
                callAllOnCanReadConfig();
            }
        }
    };

    protected boolean targetIsAllow(String packageName) {
        if (packageName == null || packageName.isEmpty()) {
            return false;
        }
        ConfigSnapshot snapshot = configSnapshot;
        if (!snapshot.loaded) {
            this.checkUserDeviceUnlockAndUpdateConfig();
        }
        if ("com.kooritea.fcmfix".equals(packageName)) {
            return true;
        }
        return snapshot.allowList.contains(packageName);
    }

    protected boolean getBooleanConfig(String key, boolean defaultValue) {
        ConfigSnapshot snapshot = configSnapshot;
        if (!snapshot.loaded) {
            this.checkUserDeviceUnlockAndUpdateConfig();
        }
        if (!snapshot.loaded) {
            return defaultValue;
        }
        return switch (key) {
            case "disableAutoCleanNotification" -> snapshot.disableAutoCleanNotification;
            case "includeIceBoxDisableApp" -> snapshot.includeIceBoxDisableApp;
            case "noResponseNotification" -> snapshot.noResponseNotification;
            default -> defaultValue;
        };
    }

    protected static void onUpdateConfig() {
        if (!reloadScheduled.compareAndSet(false, true)) {
            return;
        }
        configExecutor.execute(() -> {
            // Clear flag before reading so any update arriving during read schedules one more pass.
            reloadScheduled.set(false);
            try {
                SharedPreferences remotePreferences = XposedBridge.getRemotePreferences("config");
                if (remotePreferences == null) {
                    throw new IllegalStateException("remotePreferences 不可用");
                }
                Set<String> loadedAllow = remotePreferences.getStringSet("allowList", Collections.emptySet());
                ConfigSnapshot next = new ConfigSnapshot(
                        loadedAllow != null ? loadedAllow : Collections.emptySet(),
                        remotePreferences.getBoolean("disableAutoCleanNotification", false),
                        remotePreferences.getBoolean("includeIceBoxDisableApp", false),
                        remotePreferences.getBoolean("noResponseNotification", false),
                        true
                );
                configSnapshot = next;
                if ("android".equals(getSelfPackageName())) {
                    printLog("[Modern Xposed API]onUpdateConfig allowList size: " + next.allowList.size());
                }
            } catch (Throwable e) {
                printLog("通过现代Xposed API读取配置失败: " + e.getMessage());
            }
        });
    }

    private static void onUninstallFcmfix() {
        Context ctx = context;
        if (ctx == null) {
            return;
        }
        NotificationManager notificationManager = (NotificationManager) ctx.getSystemService(NOTIFICATION_SERVICE);
        if (notificationManager == null) {
            return;
        }
        NotificationChannel channel = notificationManager.getNotificationChannel("fcmfix");
        if (channel != null) {
            notificationManager.deleteNotificationChannel(channel.getId());
        }
    }

    private static void initReceiver() {
        Context ctx = context;
        if (ctx == null || !isInitReceiver.compareAndSet(false, true)) {
            return;
        }

        IntentFilter updateConfigIntentFilter = new IntentFilter("com.kooritea.fcmfix.update.config");
        registerExportedReceiver(ctx, new BroadcastReceiver() {
            @Override
            public void onReceive(Context receiverCtx, Intent intent) {
                if (intent != null && "com.kooritea.fcmfix.update.config".equals(intent.getAction())) {
                    onUpdateConfig();
                }
            }
        }, updateConfigIntentFilter);

        IntentFilter unInstallIntentFilter = new IntentFilter(Intent.ACTION_PACKAGE_REMOVED);
        unInstallIntentFilter.addDataScheme("package");
        registerExportedReceiver(ctx, new BroadcastReceiver() {
            @Override
            public void onReceive(Context receiverCtx, Intent intent) {
                if (intent == null || !Intent.ACTION_PACKAGE_REMOVED.equals(intent.getAction())) {
                    return;
                }
                Uri data = intent.getData();
                if (data == null || !"com.kooritea.fcmfix".equals(data.getSchemeSpecificPart())) {
                    return;
                }
                Bundle extras = intent.getExtras();
                if (extras != null && extras.getBoolean(Intent.EXTRA_REPLACING, false)) {
                    return;
                }
                onUninstallFcmfix();
                if ("android".equals(getSelfPackageName())) {
                    printLog("Fcmfix已卸载，重启后停止生效。");
                }
            }
        }, unInstallIntentFilter);
    }

    protected void sendNotification(String title) {
        sendNotification(title, null, null);
    }

    protected void sendNotification(String title, String content) {
        sendNotification(title, content, null);
    }

    @SuppressLint("MissingPermission")
    protected void sendNotification(String title, String content, PendingIntent pendingIntent) {
        Context ctx = context;
        printLog(title, false);
        if (ctx == null) {
            return;
        }
        NotificationManagerCompat notificationManager = NotificationManagerCompat.from(ctx);
        this.createFcmfixChannel(notificationManager);
        NotificationCompat.Builder notification = new NotificationCompat.Builder(ctx, "fcmfix")
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("[fcmfix]" + title)
                .setContentText(content)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT);
        if (pendingIntent != null) {
            notification.setContentIntent(pendingIntent).setAutoCancel(true);
        }
        notificationManager.notify((int) System.currentTimeMillis(), notification.build());
    }

    protected void createFcmfixChannel(NotificationManagerCompat notificationManager) {
        if (notificationManager.getNotificationChannel("fcmfix") == null) {
            NotificationChannel channel = new NotificationChannel("fcmfix", "fcmfix", NotificationManager.IMPORTANCE_HIGH);
            channel.setDescription("[xposed] fcmfix");
            notificationManager.createNotificationChannel(channel);
        }
    }

    protected boolean isFCMAction(String action) {
        return action != null && (action.endsWith(".android.c2dm.intent.RECEIVE") ||
                "com.google.firebase.MESSAGING_EVENT".equals(action) ||
                "com.google.firebase.INSTANCE_ID_EVENT".equals(action));
    }

    protected boolean isFCMIntent(Intent intent) {
        return intent != null && isFCMAction(intent.getAction());
    }

    protected static String extractTargetPackage(Intent intent) {
        if (intent == null) {
            return null;
        }
        return intent.getComponent() != null ? intent.getComponent().getPackageName() : intent.getPackage();
    }

    protected static String getSelfPackageName() {
        return selfPackageName;
    }
}
