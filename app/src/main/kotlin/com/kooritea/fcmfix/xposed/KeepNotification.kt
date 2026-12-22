package com.kooritea.fcmfix.xposed

import android.os.Build
import android.service.notification.NotificationListenerService
import com.kooritea.fcmfix.libxposed.MethodHook
import com.kooritea.fcmfix.libxposed.XposedBridge
import com.kooritea.fcmfix.libxposed.XposedHelpers

class KeepNotification(classLoader: ClassLoader) : XposedModule(classLoader) {

    init {
        try {
            startHook()
        } catch (_: Throwable) {
            printLog("No Such Method com.android.server.notification.NotificationManagerService.cancelAllNotificationsInt")
        }
    }

    private fun startHook() {
        val clazz = XposedHelpers.findClass("com.android.server.notification.NotificationManagerService", classLoader)
        val targetMethod = clazz.declaredMethods
            .asSequence()
            .filter { it.name == "cancelAllNotificationsInt" }
            .maxByOrNull { it.parameterTypes.size }
            ?: throw NoSuchMethodError()

        val paramTypes = targetMethod.parameterTypes
        val pkgArgsIndex = 2
        val reasonArgsIndex = when {
            Build.VERSION.SDK_INT >= 35 -> 7
            Build.VERSION.SDK_INT == 34 -> if (paramTypes.size == 8) 7 else 8
            else -> 8
        }
        if (pkgArgsIndex !in paramTypes.indices ||
            reasonArgsIndex !in paramTypes.indices ||
            paramTypes[pkgArgsIndex] != String::class.java ||
            paramTypes[reasonArgsIndex] != Int::class.javaPrimitiveType
        ) {
            throw NoSuchMethodError()
        }

        XposedBridge.hookMethod(
            targetMethod,
            object : MethodHook() {
                override fun beforeHookedMethod(param: HookParam) {
                    if (!isBootComplete || param.args.size <= maxOf(pkgArgsIndex, reasonArgsIndex)) return
                    val pkg = param.args[pkgArgsIndex] as? String ?: return
                    val reason = param.args[reasonArgsIndex] as? Int ?: return
                    if (getBooleanConfig("disableAutoCleanNotification", false) && targetIsAllow(pkg)) {
                        if (reason == NotificationListenerService.REASON_PACKAGE_CHANGED || reason == 10020 || reason == 10021) {
                            param.result = null
                        }
                    }
                }
            },
        )
    }
}
