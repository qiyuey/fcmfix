package com.kooritea.fcmfix.xposed;

import android.content.Intent;
import android.os.Build;

import com.kooritea.fcmfix.libxposed.XC_MethodHook;
import com.kooritea.fcmfix.libxposed.XposedBridge;
import com.kooritea.fcmfix.util.XposedUtils;

import java.lang.reflect.Method;
import java.lang.reflect.Parameter;

public class BroadcastFix extends XposedModule {

    public BroadcastFix(ClassLoader classLoader) {
        super(classLoader);
        try {
            this.startHookBroadcastIntentLocked();
        } catch (Throwable e) {
            printLog("hook error broadcastIntentLocked:" + e.getMessage());
        }
    }

    protected void startHookBroadcastIntentLocked() {
        Method targetMethod = null;
        int intentArgsIndex = -1;
        int appOpArgsIndex = -1;

        if (Build.VERSION.SDK_INT >= 35) {
            targetMethod = XposedUtils.tryFindMethodMostParam(classLoader, "com.android.server.am.BroadcastController", "broadcastIntentLocked");
            if (targetMethod != null) {
                Class<?>[] types = targetMethod.getParameterTypes();
                intentArgsIndex = findIntentIndex(types, 3);
                appOpArgsIndex = findAppOpIndex(targetMethod, 13);
            }
        }
        if (targetMethod == null) {
            targetMethod = XposedUtils.tryFindMethodMostParam(classLoader, "com.android.server.am.ActivityManagerService", "broadcastIntentLocked");
            if (targetMethod != null) {
                Class<?>[] types = targetMethod.getParameterTypes();
                int preferredIntent = Build.VERSION.SDK_INT == Build.VERSION_CODES.Q ? 2 : 3;
                int preferredAppOp = switch (Build.VERSION.SDK_INT) {
                    case Build.VERSION_CODES.Q -> 9;
                    case Build.VERSION_CODES.R -> 10;
                    case 31, 32 -> (types.length > 12 && types[12] == int.class) ? 12 : 11;
                    case 33 -> 12;
                    default -> (types.length > 13 && types[13] == int.class) ? 13 : 12;
                };
                intentArgsIndex = findIntentIndex(types, preferredIntent);
                appOpArgsIndex = findAppOpIndex(targetMethod, preferredAppOp);
            }
        }

        if (targetMethod != null
                && intentArgsIndex >= 0
                && appOpArgsIndex >= 0
                && intentArgsIndex < targetMethod.getParameterTypes().length
                && appOpArgsIndex < targetMethod.getParameterTypes().length
                && targetMethod.getParameterTypes()[intentArgsIndex] == Intent.class
                && targetMethod.getParameterTypes()[appOpArgsIndex] == int.class) {
            createBroadcastIntentLockedHooker(intentArgsIndex, appOpArgsIndex, targetMethod);
        } else {
            printLog("broadcastIntentLocked hook 位置查找失败，fcmfix将不会工作。");
        }
    }

    static int findIntentIndex(Class<?>[] types, int preferredIndex) {
        if (preferredIndex >= 0 && preferredIndex < types.length && types[preferredIndex] == Intent.class) {
            return preferredIndex;
        }
        for (int i = 0; i < types.length; i++) {
            if (types[i] == Intent.class) {
                return i;
            }
        }
        return -1;
    }

    static int findAppOpIndex(Method method, int preferredIndex) {
        Parameter[] parameters = method.getParameters();
        for (int i = 0; i < parameters.length; i++) {
            if ("appOp".equals(parameters[i].getName()) && parameters[i].getType() == int.class) {
                return i;
            }
        }
        if (preferredIndex >= 0 && preferredIndex < parameters.length && parameters[preferredIndex].getType() == int.class) {
            return preferredIndex;
        }
        return -1;
    }

    protected void createBroadcastIntentLockedHooker(int intentArgsIndex, int appOpArgsIndex, Method method) {
        printLog("Android API: " + Build.VERSION.SDK_INT);
        printLog("appOp_args_index: " + appOpArgsIndex);
        printLog("intent_args_index: " + intentArgsIndex);
        printLog("hook target: " + method.getDeclaringClass().getName());

        XposedBridge.hookMethod(method, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam methodHookParam) {
                if (!isBootComplete || methodHookParam.args.length <= Math.max(intentArgsIndex, appOpArgsIndex)) {
                    return;
                }
                if (!(methodHookParam.args[intentArgsIndex] instanceof Intent intent)) {
                    return;
                }
                if ((intent.getFlags() & Intent.FLAG_INCLUDE_STOPPED_PACKAGES) == 0 && isFCMIntent(intent)) {
                    String target = extractTargetPackage(intent);
                    if (targetIsAllow(target)) {
                        Object rawAppOp = methodHookParam.args[appOpArgsIndex];
                        if (rawAppOp instanceof Integer appOp && appOp == -1) {
                            methodHookParam.args[appOpArgsIndex] = 11;
                        }
                        intent.addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES);
                        printLog("Send Forced Start Broadcast: " + target, true);
                        OplusProxyFix.unfreeze(target);
                    }
                }
            }
        });
    }
}
