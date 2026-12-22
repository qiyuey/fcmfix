package com.kooritea.fcmfix.xposed;

import android.content.Context;

import com.kooritea.fcmfix.libxposed.XC_MethodHook;
import com.kooritea.fcmfix.libxposed.XposedHelpers;
import com.kooritea.fcmfix.util.XposedUtils;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

public class PowerkeeperFix extends XposedModule {
    public PowerkeeperFix(ClassLoader classLoader) {
        super(classLoader);
        this.startHook();
    }

    protected void startHook() {
        hookMilletConfig();
        hookSimpleSettingsGmsControl();
        hookMilletPolicy();
    }

    private void hookMilletConfig() {
        try {
            Class<?> milletConfig = XposedHelpers.findClassIfExists("com.miui.powerkeeper.millet.MilletConfig", classLoader);
            if (milletConfig == null) {
                printLog("PowerkeeperFix: MilletConfig not present on this ROM, skipping");
                return;
            }
            XposedHelpers.setStaticBooleanField(milletConfig, "isGlobal", true);
            printLog("Set com.miui.powerkeeper.millet.MilletConfig.isGlobal to true");
        } catch (Throwable e) {
            printLog("PowerkeeperFix: MilletConfig hook skipped: " + e.getMessage());
        }
    }

    private void hookSimpleSettingsGmsControl() {
        try {
            Class<?> misc = XposedHelpers.findClassIfExists("com.miui.powerkeeper.provider.SimpleSettings$Misc", classLoader);
            if (misc == null) {
                printLog("PowerkeeperFix: SimpleSettings$Misc not present on this ROM, skipping");
                return;
            }
            XC_MethodHook gmsControlHook = new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam methodHookParam) {
                    if (methodHookParam.hasThrowable()) {
                        return;
                    }
                    if (methodHookParam.args.length > 1 && "gms_control".equals(methodHookParam.args[1])) {
                        printLog("PowerKeeper: bypassed gms_control limitation", true);
                        methodHookParam.setResult(false);
                    }
                }
            };
            // Prefer getBooleanForUser (underlying target in HyperOS 4.0) to catch both getBoolean and getBooleanForUser.
            if (XposedUtils.tryFindAndHookMethod(misc, "getBooleanForUser", 4, gmsControlHook) != null) {
                printLog("PowerkeeperFix: hooked SimpleSettings$Misc.getBooleanForUser(4)");
            } else if (XposedUtils.tryFindAndHookMethod(misc, "getBoolean", 3, gmsControlHook) != null) {
                printLog("PowerkeeperFix: hooked SimpleSettings$Misc.getBoolean(3)");
            } else {
                printLog("PowerkeeperFix: SimpleSettings$Misc.getBoolean* not found");
            }
        } catch (Throwable e) {
            printLog("PowerkeeperFix: SimpleSettings$Misc hook failed: " + e.getMessage());
        }
    }

    private void hookMilletPolicy() {
        try {
            Class<?> milletPolicy = XposedHelpers.findClassIfExists("com.miui.powerkeeper.millet.MilletPolicy", classLoader);
            if (milletPolicy == null) {
                printLog("PowerkeeperFix: MilletPolicy not present on this ROM, skipping");
                return;
            }
            XC_MethodHook methodHook = new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam methodHookParam) {
                    if (methodHookParam.hasThrowable() || methodHookParam.thisObject == null) {
                        return;
                    }
                    for (Field field : milletPolicy.getDeclaredFields()) {
                        String name = field.getName();
                        if ("mSystemBlackList".equals(name)) {
                            mutateStringListField(methodHookParam.thisObject, name, false, "com.google.android.gms");
                        } else if ("whiteApps".equals(name)) {
                            mutateStringListField(methodHookParam.thisObject, name, false, "com.google.android.gms", "com.google.android.ext.services");
                        } else if ("mDataWhiteList".equals(name)) {
                            mutateStringListField(methodHookParam.thisObject, name, true, "com.google.android.gms");
                        }
                    }
                }
            };
            XposedHelpers.findAndHookConstructor(milletPolicy, Context.class, methodHook);
            printLog("PowerkeeperFix: hooked MilletPolicy(Context)");
        } catch (Throwable e) {
            printLog("PowerkeeperFix: MilletPolicy hook skipped: " + e.getMessage());
        }
    }

    private void mutateStringListField(Object target, String fieldName, boolean add, String... packages) {
        try {
            Object raw = XposedHelpers.getObjectField(target, fieldName);
            if (!(raw instanceof List<?> list)) {
                return;
            }
            List<Object> copy = new ArrayList<>(list);
            boolean changed = false;
            for (String pkg : packages) {
                if (add) {
                    if (!copy.contains(pkg)) {
                        copy.add(pkg);
                        changed = true;
                    }
                } else {
                    if (copy.remove(pkg)) {
                        changed = true;
                    }
                }
            }
            if (changed) {
                XposedHelpers.setObjectField(target, fieldName, copy);
                printLog("PowerkeeperFix: updated MilletPolicy." + fieldName);
            }
        } catch (Throwable e) {
            printLog("PowerkeeperFix: failed to update MilletPolicy." + fieldName + ": " + e.getMessage());
        }
    }
}
