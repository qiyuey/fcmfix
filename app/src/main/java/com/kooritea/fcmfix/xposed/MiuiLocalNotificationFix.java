package com.kooritea.fcmfix.xposed;

import com.kooritea.fcmfix.libxposed.XC_MethodHook;
import com.kooritea.fcmfix.libxposed.XposedBridge;
import com.kooritea.fcmfix.libxposed.XposedHelpers;

import java.lang.reflect.Method;

public class MiuiLocalNotificationFix extends XposedModule {

    private static final String[] CANDIDATE_CLASSES = {
            "com.android.server.notification.NotificationManagerServiceInjector",
            "com.android.server.notification.NotificationManagerServiceImpl",
    };

    public MiuiLocalNotificationFix(ClassLoader classLoader) {
        super(classLoader);
        this.startHook();
    }

    protected void startHook() {
        try {
            Method targetMethod = null;
            for (String className : CANDIDATE_CLASSES) {
                Class<?> clazz = XposedHelpers.findClassIfExists(className, classLoader);
                if (clazz == null) {
                    continue;
                }
                for (Method method : clazz.getDeclaredMethods()) {
                    if (!"isAllowLocalNotification".equals(method.getName())
                            && !"isDeniedLocalNotification".equals(method.getName())) {
                        continue;
                    }
                    Class<?>[] params = method.getParameterTypes();
                    if ((method.getReturnType() == boolean.class || method.getReturnType() == Boolean.class)
                            && params.length > 3
                            && params[3] == String.class) {
                        targetMethod = method;
                        break;
                    }
                }
                if (targetMethod != null) {
                    break;
                }
            }
            if (targetMethod != null) {
                final boolean allowResult = "isAllowLocalNotification".equals(targetMethod.getName());
                XposedBridge.hookMethod(targetMethod, new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam methodHookParam) {
                        if (methodHookParam.hasThrowable()) {
                            return;
                        }
                        if (methodHookParam.args.length > 3 && methodHookParam.args[3] instanceof String pkg && targetIsAllow(pkg)) {
                            methodHookParam.setResult(allowResult);
                        }
                    }
                });
                printLog("MiuiLocalNotificationFix: hooked " + targetMethod.getDeclaringClass().getName() + "." + targetMethod.getName());
            } else {
                printLog("MiuiLocalNotificationFix: no compatible local notification hook found, skipping");
            }
        } catch (Throwable e) {
            printLog("MiuiLocalNotificationFix hook error: " + e.getMessage());
        }
    }
}
