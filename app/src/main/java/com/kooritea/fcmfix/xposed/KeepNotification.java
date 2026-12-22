package com.kooritea.fcmfix.xposed;

import android.os.Build;
import android.service.notification.NotificationListenerService;

import com.kooritea.fcmfix.libxposed.XC_MethodHook;
import com.kooritea.fcmfix.libxposed.XposedBridge;
import com.kooritea.fcmfix.libxposed.XposedHelpers;

import java.lang.reflect.Method;

public class KeepNotification extends XposedModule {

    public KeepNotification(ClassLoader classLoader) {
        super(classLoader);
        try {
            this.startHook();
        } catch (Throwable e) {
            printLog("No Such Method com.android.server.notification.NotificationManagerService.cancelAllNotificationsInt");
        }
    }

    protected void startHook() throws NoSuchMethodError, XposedHelpers.ClassNotFoundError {
        Class<?> clazz = XposedHelpers.findClass("com.android.server.notification.NotificationManagerService", classLoader);
        Method targetMethod = null;
        for (Method method : clazz.getDeclaredMethods()) {
            if ("cancelAllNotificationsInt".equals(method.getName())) {
                if (targetMethod == null || targetMethod.getParameterTypes().length < method.getParameterTypes().length) {
                    targetMethod = method;
                }
            }
        }
        if (targetMethod == null) {
            throw new NoSuchMethodError();
        }
        Class<?>[] paramTypes = targetMethod.getParameterTypes();
        int pkgArgsIndex = 2;
        int reasonArgsIndex;
        if (Build.VERSION.SDK_INT >= 35) {
            reasonArgsIndex = 7;
        } else if (Build.VERSION.SDK_INT == 34) {
            reasonArgsIndex = paramTypes.length == 8 ? 7 : 8;
        } else {
            reasonArgsIndex = 8;
        }
        if (pkgArgsIndex >= paramTypes.length || reasonArgsIndex >= paramTypes.length
                || paramTypes[pkgArgsIndex] != String.class || paramTypes[reasonArgsIndex] != int.class) {
            throw new NoSuchMethodError();
        }
        final int finalPkgArgsIndex = pkgArgsIndex;
        final int finalReasonArgsIndex = reasonArgsIndex;
        XposedBridge.hookMethod(targetMethod, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                if (!isBootComplete || param.args.length <= Math.max(finalPkgArgsIndex, finalReasonArgsIndex)) {
                    return;
                }
                if (!(param.args[finalPkgArgsIndex] instanceof String pkg) || !(param.args[finalReasonArgsIndex] instanceof Integer reason)) {
                    return;
                }
                if (getBooleanConfig("disableAutoCleanNotification", false) && targetIsAllow(pkg)) {
                    if (reason == NotificationListenerService.REASON_PACKAGE_CHANGED || reason == 10020 || reason == 10021) {
                        param.setResult(null);
                    }
                }
            }
        });
    }
}
