package com.kooritea.fcmfix.xposed

import android.content.pm.PackageManager
import android.os.WorkSource
import com.kooritea.fcmfix.libxposed.MethodHook
import com.kooritea.fcmfix.libxposed.MethodReplacement
import com.kooritea.fcmfix.libxposed.XposedHelpers
import com.kooritea.fcmfix.util.XposedUtils

class OplusProxyFix(classLoader: ClassLoader) : XposedModule(classLoader) {

    init {
        try {
            startHookOplusProxyWakeLock()
            startHookOplusProxyBroadcast()
        } catch (e: Throwable) {
            printLog("hook error OplusProxy:${e.message}")
        }
        try {
            XposedHelpers.findAndHookMethod(
                "com.android.server.hans.scene.OplusBgSceneManager",
                classLoader,
                "registerGmsRestrictObserver",
                MethodReplacement.DO_NOTHING,
            )
        } catch (e: Throwable) {
            printLog("hook error registerGmsRestrictObserver:${e.message}")
        }
        try {
            XposedHelpers.findAndHookMethod(
                "com.android.server.hans.scene.OplusBgSceneManager",
                classLoader,
                "updateGmsRestrict",
                MethodReplacement.DO_NOTHING,
            )
        } catch (e: Throwable) {
            printLog("hook error updateGmsRestrict:${e.message}")
        }
        try {
            XposedHelpers.findAndHookMethod(
                "com.android.server.am.OplusAppStartupManager\$OplusStartupStrategy",
                classLoader,
                "isGoogleRestricInfoOn",
                Int::class.javaPrimitiveType!!,
                MethodReplacement.returnConstant(false),
            )
        } catch (e: Throwable) {
            printLog("hook error isGoogleRestricInfoOn:${e.message}")
        }
    }

    private fun startHookOplusProxyBroadcast() {
        val oplusProxyBroadcastClass = XposedHelpers.findClass("com.android.server.am.OplusProxyBroadcast", classLoader)
        val resultEnum = XposedHelpers.findClass("com.android.server.am.OplusProxyBroadcast\$RESULT", classLoader)
        val notIncludeValue = XposedHelpers.getStaticObjectField(resultEnum, "NOT_INCLUDE")

        XposedUtils.findAndHookMethod(
            oplusProxyBroadcastClass,
            "shouldProxy",
            8,
            object : MethodHook() {
                override fun beforeHookedMethod(param: HookParam) {
                    val callingPkg = param.args[3] as? String
                    val pkgName = param.args[5] as? String
                    val action = param.args[6] as? String
                    if (isFCMAction(action) && targetIsAllow(pkgName)) {
                        printLog("shouldProxy: bypass pkg=$pkgName, caller=$callingPkg, action=$action")
                        param.result = notIncludeValue
                    }
                }
            },
        )
    }

    private fun startHookOplusProxyWakeLock() {
        val oplusWakelockClass = XposedHelpers.findClass("com.android.server.power.OplusProxyWakeLock", classLoader)
        XposedUtils.findAndHookConstructorAnyParam(
            oplusWakelockClass,
            object : MethodHook() {
                override fun afterHookedMethod(param: HookParam) {
                    if (param.hasThrowable) return
                    if (oplusProxyWakeLock != null) {
                        printLog("warn: OplusProxyWakeLock constructed multiple times!")
                        return
                    }
                    oplusProxyWakeLock = param.thisObject
                }
            },
        )
    }

    companion object {
        @Volatile
        private var oplusProxyWakeLock: Any? = null

        @Volatile
        private var useFourParams = false

        @Volatile
        private var signatureDetected = false

        private fun getTargetUidFromPackageName(packageName: String?): Int {
            val ctx = context ?: return -1
            if (packageName == null) return -1
            return try {
                ctx.packageManager.getPackageUid(packageName, 0)
            } catch (_: PackageManager.NameNotFoundException) {
                printLog("error: Package not found: $packageName")
                -1
            }
        }

        fun unfreeze(target: String?) {
            val wakelock = oplusProxyWakeLock ?: return
            val uid = getTargetUidFromPackageName(target)
            if (uid < 0) return

            val ws = WorkSource()
            val tag = "FCMXX"

            if (!signatureDetected) {
                try {
                    XposedHelpers.callMethod(wakelock, "unfreezeIfNeed", uid, ws, tag, "FCMFix")
                    useFourParams = true
                    signatureDetected = true
                } catch (_: Throwable) {
                    try {
                        XposedHelpers.callMethod(wakelock, "unfreezeIfNeed", uid, ws, tag)
                        useFourParams = false
                        signatureDetected = true
                    } catch (_: Throwable) {
                    }
                }
            } else {
                try {
                    if (useFourParams) {
                        XposedHelpers.callMethod(wakelock, "unfreezeIfNeed", uid, ws, tag, "FCMFix")
                    } else {
                        XposedHelpers.callMethod(wakelock, "unfreezeIfNeed", uid, ws, tag)
                    }
                    printLog("unfreeze $target, uid=$uid")
                } catch (_: Throwable) {
                }
            }
        }
    }
}
