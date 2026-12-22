package com.kooritea.fcmfix.xposed;

import android.content.Intent;

import com.kooritea.fcmfix.libxposed.XC_MethodHook;
import com.kooritea.fcmfix.libxposed.XposedBridge;
import com.kooritea.fcmfix.libxposed.XposedHelpers;
import com.kooritea.fcmfix.util.XposedUtils;

import java.lang.reflect.Method;

public class AutoStartFix extends XposedModule {

    public AutoStartFix(ClassLoader classLoader) {
        super(classLoader);
        try {
            this.startHook();
            this.startHookRemovePowerPolicy();
        } catch (Throwable e) {
            printLog("hook error AutoStartFix:" + e.getMessage());
        }
    }

    protected void startHook() {
        try {
            // miui12
            Class<?> broadcastQueueInjector = XposedHelpers.findClass("com.android.server.am.BroadcastQueueInjector", classLoader);
            XposedUtils.findAndHookMethodAnyParam(broadcastQueueInjector, "checkApplicationAutoStart", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam methodHookParam) {
                    if (methodHookParam.args.length < 3 || methodHookParam.args[2] == null) {
                        return;
                    }
                    Intent intent = (Intent) XposedHelpers.getObjectField(methodHookParam.args[2], "intent");
                    if (isFCMIntent(intent)) {
                        String target = extractTargetPackage(intent);
                        if (targetIsAllow(target)) {
                            XposedHelpers.callStaticMethod(broadcastQueueInjector, "checkAbnormalBroadcastInQueueLocked", methodHookParam.args[1], methodHookParam.args[0]);
                            printLog("Allow Auto Start: " + target, true);
                            methodHookParam.setResult(true);
                        }
                    }
                }
            });
        } catch (XposedHelpers.ClassNotFoundError | NoSuchMethodError e) {
            printLog("No Such Method com.android.server.am.BroadcastQueueInjector.checkApplicationAutoStart");
        }

        try {
            // miui13
            Class<?> broadcastQueueImpl = XposedHelpers.findClass("com.android.server.am.BroadcastQueueImpl", classLoader);
            XposedUtils.findAndHookMethodAnyParam(broadcastQueueImpl, "checkApplicationAutoStart", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam methodHookParam) {
                    if (methodHookParam.args.length < 2 || methodHookParam.args[1] == null) {
                        return;
                    }
                    Intent intent = (Intent) XposedHelpers.getObjectField(methodHookParam.args[1], "intent");
                    if (isFCMIntent(intent)) {
                        String target = extractTargetPackage(intent);
                        if (targetIsAllow(target)) {
                            XposedHelpers.callMethod(methodHookParam.thisObject, "checkAbnormalBroadcastInQueueLocked", methodHookParam.args[0]);
                            printLog("Allow Auto Start: " + target, true);
                            methodHookParam.setResult(true);
                        }
                    }
                }
            });
        } catch (XposedHelpers.ClassNotFoundError | NoSuchMethodError e) {
            printLog("No Such Method com.android.server.am.BroadcastQueueImpl.checkApplicationAutoStart");
        }

        try {
            // hyperos
            Class<?> broadcastQueueModernStub = XposedHelpers.findClass("com.android.server.am.BroadcastQueueModernStubImpl", classLoader);
            printLog("start hook com.android.server.am.BroadcastQueueModernStubImpl.checkApplicationAutoStart");
            XposedUtils.findAndHookMethodAnyParam(broadcastQueueModernStub, "checkApplicationAutoStart", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam methodHookParam) {
                    if (methodHookParam.args.length < 2 || methodHookParam.args[1] == null) {
                        return;
                    }
                    Intent intent = (Intent) XposedHelpers.getObjectField(methodHookParam.args[1], "intent");
                    String target = extractTargetPackage(intent);
                    if (isFCMIntent(intent) && targetIsAllow(target)) {
                        printLog("[" + intent.getAction() + "]checkApplicationAutoStart package_name: " + target, true);
                        methodHookParam.setResult(true);
                    }
                }
            });

            printLog("start hook com.android.server.am.BroadcastQueueModernStubImpl.checkReceiverIfRestricted");
            XposedUtils.findAndHookMethodAnyParam(broadcastQueueModernStub, "checkReceiverIfRestricted", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam methodHookParam) {
                    if (methodHookParam.args.length < 2 || methodHookParam.args[1] == null) {
                        return;
                    }
                    Intent intent = (Intent) XposedHelpers.getObjectField(methodHookParam.args[1], "intent");
                    String target = extractTargetPackage(intent);
                    if (targetIsAllow(target) && isFCMIntent(intent)) {
                        printLog("BroadcastQueueModernStubImpl.checkReceiverIfRestricted package_name: " + target, true);
                        methodHookParam.setResult(false);
                    }
                }
            });
        } catch (XposedHelpers.ClassNotFoundError | NoSuchMethodError e) {
            printLog("No Such class com.android.server.am.BroadcastQueueModernStubImpl");
        }

        try {
            Class<?> autoStartManagerServiceStub = XposedHelpers.findClass("com.android.server.am.AutoStartManagerServiceStubImpl", classLoader);
            XC_MethodHook methodHook = new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam methodHookParam) {
                    if (methodHookParam.args.length < 2 || !(methodHookParam.args[1] instanceof Intent intent)) {
                        return;
                    }
                    String target = extractTargetPackage(intent);
                    if (isFcmServiceIntent(intent) && targetIsAllow(target)) {
                        printLog("[" + intent.getAction() + "]AutoStartManagerServiceStubImpl.isAllowStartService package_name: " + target, true);
                        methodHookParam.setResult(true);
                    }
                }
            };

            printLog("start hook com.android.server.am.AutoStartManagerServiceStubImpl.isAllowStartService");
            XC_MethodHook.Unhook unhook1 = XposedUtils.tryFindAndHookMethod(autoStartManagerServiceStub, "isAllowStartService", 3, methodHook);
            XC_MethodHook.Unhook unhook2 = XposedUtils.tryFindAndHookMethod(autoStartManagerServiceStub, "isAllowStartService", 4, methodHook);
            if (unhook1 == null && unhook2 == null) {
                throw new NoSuchMethodError();
            }
        } catch (XposedHelpers.ClassNotFoundError | NoSuchMethodError e) {
            printLog("No Such Class com.android.server.am.AutoStartManagerServiceStubImpl.isAllowStartService");
        }

        try {
            Class<?> smartPowerService = XposedHelpers.findClass("com.android.server.am.SmartPowerService", classLoader);
            printLog("start hook com.android.server.am.SmartPowerService.shouldInterceptBroadcast");
            XposedUtils.findAndHookMethodAnyParam(smartPowerService, "shouldInterceptBroadcast", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam methodHookParam) {
                    if (methodHookParam.args.length < 2 || methodHookParam.args[1] == null) {
                        return;
                    }
                    Intent intent = (Intent) XposedHelpers.getObjectField(methodHookParam.args[1], "intent");
                    String target = extractTargetPackage(intent);
                    if (targetIsAllow(target) && isFCMIntent(intent)) {
                        printLog("SmartPowerService.shouldInterceptBroadcast package_name: " + target, true);
                        methodHookParam.setResult(false);
                    }
                }
            });
        } catch (XposedHelpers.ClassNotFoundError | NoSuchMethodError e) {
            printLog("No Such Class com.android.server.am.SmartPowerService");
        }

        try {
            // oos15/cos15
            Method method = XposedUtils.findMethod(XposedHelpers.findClass("com.android.server.am.OplusAppStartupManager", classLoader), "shouldPreventSendReceiverReal", 4);
            if (method != null) {
                XposedBridge.hookMethod(method, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam methodHookParam) {
                        if (methodHookParam.args.length > 0 && methodHookParam.args[0] != null) {
                            Object rawIntent = XposedHelpers.getObjectField(methodHookParam.args[0], "intent");
                            if (rawIntent instanceof Intent intent && isFCMIntent(intent) && targetIsAllow(extractTargetPackage(intent))) {
                                methodHookParam.setResult(false);
                            }
                        }
                    }
                });
            }
        } catch (XposedHelpers.ClassNotFoundError | NoSuchMethodError e) {
            printLog("No Such Method com.android.server.am.OplusAppStartupManager.shouldPreventSendReceiverReal");
        }
    }

    private boolean isFcmServiceIntent(Intent intent) {
        if (isFCMIntent(intent)) {
            return true;
        }
        if (intent != null && intent.getComponent() != null) {
            String className = intent.getComponent().getClassName();
            if (className != null) {
                String lower = className.toLowerCase(java.util.Locale.ROOT);
                return lower.contains("firebasemessaging")
                        || lower.contains("fcm")
                        || lower.contains("gcm")
                        || lower.contains("pushmessaging");
            }
        }
        return false;
    }

    protected void startHookRemovePowerPolicy() {
        try {
            // MIUI13+
            Class<?> smartPowerPolicy = XposedHelpers.findClass("com.miui.server.smartpower.SmartPowerPolicyManager", classLoader);
            XposedUtils.findAndHookMethodAnyParam(smartPowerPolicy, "shouldInterceptService", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (param.hasThrowable()) {
                        return;
                    }
                    if (param.args.length == 0 || !(param.args[0] instanceof Intent intent)) {
                        return;
                    }
                    if ("com.google.firebase.MESSAGING_EVENT".equals(intent.getAction())) {
                        String target = extractTargetPackage(intent);
                        if (targetIsAllow(target)) {
                            printLog("Disable MIUI Intercept: " + target, true);
                            param.setResult(false);
                        }
                    }
                }
            });
        } catch (XposedHelpers.ClassNotFoundError | NoSuchMethodError e) {
            printLog("No Such Method com.miui.server.smartpower.SmartPowerPolicyManager.shouldInterceptService");
        }
    }
}
