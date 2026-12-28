package com.kooritea.fcmfix.xposed

import android.content.Intent
import com.kooritea.fcmfix.libxposed.MethodHook
import com.kooritea.fcmfix.libxposed.XposedBridge
import com.kooritea.fcmfix.libxposed.XposedHelpers
import com.kooritea.fcmfix.util.XposedUtils
import java.util.Locale

class AutoStartFix(classLoader: ClassLoader) : XposedModule(classLoader) {

    init {
        try {
            startHook()
            startHookRemovePowerPolicy()
        } catch (e: Throwable) {
            printLog("hook error AutoStartFix:${e.message}")
        }
    }

    private fun startHook() {
        try {
            // miui12
            val broadcastQueueInjector = XposedHelpers.findClass("com.android.server.am.BroadcastQueueInjector", classLoader)
            XposedUtils.findAndHookMethodAnyParam(
                broadcastQueueInjector,
                "checkApplicationAutoStart",
                object : MethodHook() {
                    override fun beforeHookedMethod(param: HookParam) {
                        val record = param.args.getOrNull(2) ?: return
                        val intent = XposedHelpers.getObjectField(record, "intent") as? Intent ?: return
                        if (isFCMIntent(intent)) {
                            val target = extractTargetPackage(intent)
                            if (targetIsAllow(target)) {
                                XposedHelpers.callStaticMethod(
                                    broadcastQueueInjector,
                                    "checkAbnormalBroadcastInQueueLocked",
                                    param.args[1],
                                    param.args[0],
                                )
                                printLog("Allow Auto Start: $target", true)
                                param.result = true
                            }
                        }
                    }
                },
            )
        } catch (_: XposedHelpers.ClassNotFoundError) {
            printLog("No Such Method com.android.server.am.BroadcastQueueInjector.checkApplicationAutoStart")
        } catch (_: NoSuchMethodError) {
            printLog("No Such Method com.android.server.am.BroadcastQueueInjector.checkApplicationAutoStart")
        }

        try {
            // miui13
            val broadcastQueueImpl = XposedHelpers.findClass("com.android.server.am.BroadcastQueueImpl", classLoader)
            XposedUtils.findAndHookMethodAnyParam(
                broadcastQueueImpl,
                "checkApplicationAutoStart",
                object : MethodHook() {
                    override fun beforeHookedMethod(param: HookParam) {
                        val record = param.args.getOrNull(1) ?: return
                        val intent = XposedHelpers.getObjectField(record, "intent") as? Intent ?: return
                        if (isFCMIntent(intent)) {
                            val target = extractTargetPackage(intent)
                            if (targetIsAllow(target)) {
                                param.thisObject?.let {
                                    XposedHelpers.callMethod(it, "checkAbnormalBroadcastInQueueLocked", param.args[0])
                                }
                                printLog("Allow Auto Start: $target", true)
                                param.result = true
                            }
                        }
                    }
                },
            )
        } catch (_: XposedHelpers.ClassNotFoundError) {
            printLog("No Such Method com.android.server.am.BroadcastQueueImpl.checkApplicationAutoStart")
        } catch (_: NoSuchMethodError) {
            printLog("No Such Method com.android.server.am.BroadcastQueueImpl.checkApplicationAutoStart")
        }

        try {
            // hyperos
            val broadcastQueueModernStub = XposedHelpers.findClass("com.android.server.am.BroadcastQueueModernStubImpl", classLoader)
            printLog("start hook com.android.server.am.BroadcastQueueModernStubImpl.checkApplicationAutoStart")
            XposedUtils.findAndHookMethodAnyParam(
                broadcastQueueModernStub,
                "checkApplicationAutoStart",
                object : MethodHook() {
                    override fun beforeHookedMethod(param: HookParam) {
                        val record = param.args.getOrNull(1) ?: return
                        val intent = XposedHelpers.getObjectField(record, "intent") as? Intent ?: return
                        val target = extractTargetPackage(intent)
                        if (isFCMIntent(intent) && targetIsAllow(target)) {
                            printLog("[${intent.action}]checkApplicationAutoStart package_name: $target", true)
                            param.result = true
                        }
                    }
                },
            )

            printLog("start hook com.android.server.am.BroadcastQueueModernStubImpl.checkReceiverIfRestricted")
            XposedUtils.findAndHookMethodAnyParam(
                broadcastQueueModernStub,
                "checkReceiverIfRestricted",
                object : MethodHook() {
                    override fun beforeHookedMethod(param: HookParam) {
                        val record = param.args.getOrNull(1) ?: return
                        val intent = XposedHelpers.getObjectField(record, "intent") as? Intent ?: return
                        val target = extractTargetPackage(intent)
                        if (targetIsAllow(target) && isFCMIntent(intent)) {
                            printLog("BroadcastQueueModernStubImpl.checkReceiverIfRestricted package_name: $target", true)
                            val app = param.args.getOrNull(2)
                            val uid = if (app != null) {
                                try {
                                    (XposedHelpers.getObjectField(app, "uid") as? Int) ?: 0
                                } catch (_: Throwable) {
                                    0
                                }
                            } else {
                                0
                            }
                            if (uid > 0) {
                                HyperOsGreezeFix.unfreezeUid(uid, target)
                            } else {
                                HyperOsGreezeFix.unfreeze(target)
                            }
                            param.result = false
                        }
                    }
                },
            )
        } catch (_: XposedHelpers.ClassNotFoundError) {
            printLog("No Such class com.android.server.am.BroadcastQueueModernStubImpl")
        } catch (_: NoSuchMethodError) {
            printLog("No Such class com.android.server.am.BroadcastQueueModernStubImpl")
        }

        try {
            val autoStartManagerServiceStub = XposedHelpers.findClass("com.android.server.am.AutoStartManagerServiceStubImpl", classLoader)
            val methodHook = object : MethodHook() {
                override fun beforeHookedMethod(param: HookParam) {
                    val intent = param.args.getOrNull(1) as? Intent ?: return
                    val target = extractTargetPackage(intent)
                    if (isFcmServiceIntent(intent) && targetIsAllow(target)) {
                        printLog("[${intent.action}]AutoStartManagerServiceStubImpl.isAllowStartService package_name: $target", true)
                        param.result = true
                    }
                }
            }
            printLog("start hook com.android.server.am.AutoStartManagerServiceStubImpl.isAllowStartService")
            val unhook1 = XposedUtils.tryFindAndHookMethod(autoStartManagerServiceStub, "isAllowStartService", 3, methodHook)
            val unhook2 = XposedUtils.tryFindAndHookMethod(autoStartManagerServiceStub, "isAllowStartService", 4, methodHook)
            if (unhook1 == null && unhook2 == null) {
                throw NoSuchMethodError()
            }
        } catch (_: XposedHelpers.ClassNotFoundError) {
            printLog("No Such Class com.android.server.am.AutoStartManagerServiceStubImpl.isAllowStartService")
        } catch (_: NoSuchMethodError) {
            printLog("No Such Class com.android.server.am.AutoStartManagerServiceStubImpl.isAllowStartService")
        }

        try {
            val smartPowerService = XposedHelpers.findClass("com.android.server.am.SmartPowerService", classLoader)
            printLog("start hook com.android.server.am.SmartPowerService.shouldInterceptBroadcast")
            XposedUtils.findAndHookMethodAnyParam(
                smartPowerService,
                "shouldInterceptBroadcast",
                object : MethodHook() {
                    override fun beforeHookedMethod(param: HookParam) {
                        val record = param.args.getOrNull(1) ?: return
                        val intent = XposedHelpers.getObjectField(record, "intent") as? Intent ?: return
                        val target = extractTargetPackage(intent)
                        if (targetIsAllow(target) && isFCMIntent(intent)) {
                            printLog("SmartPowerService.shouldInterceptBroadcast package_name: $target", true)
                            param.result = false
                        }
                    }
                },
            )
        } catch (_: XposedHelpers.ClassNotFoundError) {
            printLog("No Such Class com.android.server.am.SmartPowerService")
        } catch (_: NoSuchMethodError) {
            printLog("No Such Class com.android.server.am.SmartPowerService")
        }

        try {
            val method = XposedUtils.findMethod(
                XposedHelpers.findClass("com.android.server.am.OplusAppStartupManager", classLoader),
                "shouldPreventSendReceiverReal",
                4,
            )
            if (method != null) {
                XposedBridge.hookMethod(
                    method,
                    object : MethodHook() {
                        override fun beforeHookedMethod(param: HookParam) {
                            val record = param.args.firstOrNull() ?: return
                            val intent = XposedHelpers.getObjectField(record, "intent") as? Intent ?: return
                            if (isFCMIntent(intent) && targetIsAllow(extractTargetPackage(intent))) {
                                param.result = false
                            }
                        }
                    },
                )
            }
        } catch (_: XposedHelpers.ClassNotFoundError) {
            printLog("No Such Method com.android.server.am.OplusAppStartupManager.shouldPreventSendReceiverReal")
        } catch (_: NoSuchMethodError) {
            printLog("No Such Method com.android.server.am.OplusAppStartupManager.shouldPreventSendReceiverReal")
        }
    }

    private fun isFcmServiceIntent(intent: Intent?): Boolean {
        if (isFCMIntent(intent)) return true
        val className = intent?.component?.className?.lowercase(Locale.ROOT) ?: return false
        return className.contains("firebasemessaging") ||
            className.contains("fcm") ||
            className.contains("gcm") ||
            className.contains("pushmessaging")
    }

    private fun startHookRemovePowerPolicy() {
        try {
            val smartPowerPolicy = XposedHelpers.findClass("com.miui.server.smartpower.SmartPowerPolicyManager", classLoader)
            XposedUtils.findAndHookMethodAnyParam(
                smartPowerPolicy,
                "shouldInterceptService",
                object : MethodHook() {
                    override fun afterHookedMethod(param: HookParam) {
                        if (param.hasThrowable) return
                        val intent = param.args.firstOrNull() as? Intent ?: return
                        if (intent.action == "com.google.firebase.MESSAGING_EVENT") {
                            val target = extractTargetPackage(intent)
                            if (targetIsAllow(target)) {
                                printLog("Disable MIUI Intercept: $target", true)
                                param.result = false
                            }
                        }
                    }
                },
            )
        } catch (_: XposedHelpers.ClassNotFoundError) {
            printLog("No Such Method com.miui.server.smartpower.SmartPowerPolicyManager.shouldInterceptService")
        } catch (_: NoSuchMethodError) {
            printLog("No Such Method com.miui.server.smartpower.SmartPowerPolicyManager.shouldInterceptService")
        }
    }
}
