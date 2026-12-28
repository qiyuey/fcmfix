package com.kooritea.fcmfix.xposed

import android.os.Process
import com.kooritea.fcmfix.libxposed.MethodHook
import com.kooritea.fcmfix.libxposed.XposedHelpers
import com.kooritea.fcmfix.util.XposedUtils

class HyperOsGreezeFix(classLoader: ClassLoader) : XposedModule(classLoader) {

    init {
        val greezeClass = XposedHelpers.findClassIfExists(GREEZE_SERVICE_CLASS, classLoader)
        if (greezeClass == null) {
            printLog("HyperOsGreezeFix: $GREEZE_SERVICE_CLASS not present on this ROM, skipping")
        } else {
            greezeServiceClass = greezeClass
            hookInit(greezeClass)
            hookFreezeUids(greezeClass)
            hookFreezeUid(greezeClass)
            hookFreezePids(greezeClass)
            hookIsAllowBroadcast(greezeClass)
        }
    }

    private fun hookInit(greezeClass: Class<*>) {
        try {
            XposedUtils.findAndHookMethodAnyParam(
                greezeClass,
                "init",
                object : MethodHook() {
                    override fun afterHookedMethod(param: HookParam) {
                        if (param.hasThrowable) return
                        val service = param.thisObject ?: return
                        try {
                            XposedHelpers.setObjectField(service, "mGmsLimitEnabled", false)
                            printLog("HyperOsGreezeFix: disabled mGmsLimitEnabled")
                        } catch (e: Throwable) {
                            printLog("HyperOsGreezeFix: failed to disable mGmsLimitEnabled: ${e.message}")
                        }
                    }
                },
            )
            printLog("HyperOsGreezeFix: hooked GreezeManagerService.init")
        } catch (e: Throwable) {
            printLog("HyperOsGreezeFix: hook init skipped: ${e.message}")
        }
    }

    private fun hookFreezeUids(greezeClass: Class<*>) {
        try {
            XposedUtils.findAndHookMethodAnyParam(
                greezeClass,
                "freezeUids",
                object : MethodHook() {
                    override fun beforeHookedMethod(param: HookParam) {
                        val service = param.thisObject ?: return
                        val uids = param.args.getOrNull(0) as? IntArray ?: return
                        if (uids.isEmpty()) return

                        var filtered = false
                        val remaining = ArrayList<Int>(uids.size)
                        for (uid in uids) {
                            if (isGmsUid(service, uid)) {
                                filtered = true
                            } else {
                                remaining.add(uid)
                            }
                        }
                        if (!filtered) return

                        if (remaining.isEmpty()) {
                            param.result = ArrayList<Int>()
                        } else {
                            param.args[0] = remaining.toIntArray()
                        }
                    }
                },
            )
            printLog("HyperOsGreezeFix: hooked GreezeManagerService.freezeUids")
        } catch (e: Throwable) {
            printLog("HyperOsGreezeFix: hook freezeUids skipped: ${e.message}")
        }
    }

    private fun hookFreezeUid(greezeClass: Class<*>) {
        try {
            XposedUtils.findAndHookMethodAnyParam(
                greezeClass,
                "freezeUid",
                object : MethodHook() {
                    override fun beforeHookedMethod(param: HookParam) {
                        val service = param.thisObject ?: return
                        val uid = param.args.getOrNull(0) as? Int ?: return
                        if (isGmsUid(service, uid)) {
                            param.result = "fcmfix_gms_exempt"
                        }
                    }
                },
            )
            printLog("HyperOsGreezeFix: hooked GreezeManagerService.freezeUid")
        } catch (e: Throwable) {
            printLog("HyperOsGreezeFix: hook freezeUid skipped: ${e.message}")
        }
    }

    private fun hookFreezePids(greezeClass: Class<*>) {
        try {
            XposedUtils.findAndHookMethodAnyParam(
                greezeClass,
                "freezePids",
                object : MethodHook() {
                    override fun beforeHookedMethod(param: HookParam) {
                        val service = param.thisObject ?: return
                        val pids = param.args.getOrNull(0) as? IntArray ?: return
                        if (pids.isEmpty()) return

                        var filtered = false
                        val remaining = ArrayList<Int>(pids.size)
                        for (pid in pids) {
                            val uid = getUidForPid(pid)
                            if (uid > 0 && isGmsUid(service, uid)) {
                                filtered = true
                            } else {
                                remaining.add(pid)
                            }
                        }
                        if (!filtered) return

                        if (remaining.isEmpty()) {
                            param.result = ArrayList<Int>()
                        } else {
                            param.args[0] = remaining.toIntArray()
                        }
                    }
                },
            )
            printLog("HyperOsGreezeFix: hooked GreezeManagerService.freezePids")
        } catch (e: Throwable) {
            printLog("HyperOsGreezeFix: hook freezePids skipped: ${e.message}")
        }
    }

    private fun hookIsAllowBroadcast(greezeClass: Class<*>) {
        try {
            XposedUtils.findAndHookMethodAnyParam(
                greezeClass,
                "isAllowBroadcast",
                object : MethodHook() {
                    override fun beforeHookedMethod(param: HookParam) {
                        val calleePkg = param.args.getOrNull(3) as? String ?: return
                        val action = param.args.getOrNull(4) as? String
                        if (calleePkg.contains(GMS_PACKAGE)) {
                            param.result = true
                            return
                        }
                        if (isFCMAction(action) && targetIsAllow(calleePkg)) {
                            printLog("HyperOsGreezeFix: allow FCM broadcast to $calleePkg", true)
                            param.result = true
                        }
                    }
                },
            )
            printLog("HyperOsGreezeFix: hooked GreezeManagerService.isAllowBroadcast")
        } catch (e: Throwable) {
            printLog("HyperOsGreezeFix: hook isAllowBroadcast skipped: ${e.message}")
        }
    }

    companion object {
        private const val GREEZE_SERVICE_CLASS = "com.miui.server.greeze.GreezeManagerService"
        private const val GMS_PACKAGE = "com.google.android.gms"
        private const val SYSTEM_CALLER_UID = 1000

        @Volatile
        private var greezeServiceClass: Class<*>? = null

        private fun isGmsUid(service: Any, uid: Int): Boolean = try {
            (XposedHelpers.callMethod(service, "isGmsApp", uid) as? Boolean) == true
        } catch (_: Throwable) {
            false
        }

        private fun getUidForPid(pid: Int): Int = try {
            (XposedHelpers.callStaticMethod(Process::class.java, "getUidForPid", pid) as? Int) ?: -1
        } catch (_: Throwable) {
            -1
        }

        private fun getServiceInstance(): Any? {
            val clazz = greezeServiceClass ?: return null
            return try {
                XposedHelpers.callStaticMethod(clazz, "getService")
            } catch (_: Throwable) {
                null
            }
        }

        fun unfreeze(target: String?) {
            if (target.isNullOrEmpty()) return
            val service = getServiceInstance() ?: return
            val uid = try {
                (XposedHelpers.callMethod(service, "getUidByPackageName", target) as? Int) ?: 0
            } catch (_: Throwable) {
                0
            }
            if (uid > 0) {
                unfreezeUidInternal(service, uid, target)
            }
        }

        fun unfreezeUid(uid: Int, target: String?) {
            if (uid <= 0) return
            val service = getServiceInstance() ?: return
            unfreezeUidInternal(service, uid, target)
        }

        private fun unfreezeUidInternal(service: Any, uid: Int, target: String?) {
            try {
                val isFrozen = (XposedHelpers.callMethod(service, "isUidFrozen", uid) as? Boolean) == true
                if (!isFrozen) return
                XposedHelpers.callMethod(service, "thawUidAsync", uid, SYSTEM_CALLER_UID, "fcmfix")
                printLog("HyperOsGreezeFix: thaw ${target ?: "uid"} (uid=$uid)", true)
            } catch (e: Throwable) {
                printLog("HyperOsGreezeFix: thaw failed for ${target ?: uid}: ${e.message}")
            }
        }
    }
}
