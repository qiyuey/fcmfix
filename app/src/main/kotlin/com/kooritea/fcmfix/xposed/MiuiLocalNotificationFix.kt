package com.kooritea.fcmfix.xposed

import com.kooritea.fcmfix.libxposed.MethodHook
import com.kooritea.fcmfix.libxposed.XposedBridge
import com.kooritea.fcmfix.libxposed.XposedHelpers
import java.lang.reflect.Method

class MiuiLocalNotificationFix(classLoader: ClassLoader) : XposedModule(classLoader) {

    init {
        startHook()
    }

    private fun startHook() {
        try {
            var targetMethod: Method? = null
            for (className in CANDIDATE_CLASSES) {
                val clazz = XposedHelpers.findClassIfExists(className, classLoader) ?: continue
                targetMethod = clazz.declaredMethods.firstOrNull { method ->
                    (method.name == "isAllowLocalNotification" || method.name == "isDeniedLocalNotification") &&
                        (method.returnType == Boolean::class.javaPrimitiveType || method.returnType == Boolean::class.javaObjectType) &&
                        method.parameterTypes.size > 3 &&
                        method.parameterTypes[3] == String::class.java
                }
                if (targetMethod != null) break
            }
            if (targetMethod != null) {
                val allowResult = targetMethod.name == "isAllowLocalNotification"
                XposedBridge.hookMethod(
                    targetMethod,
                    object : MethodHook() {
                        override fun afterHookedMethod(param: HookParam) {
                            if (param.hasThrowable) return
                            val pkg = param.args.getOrNull(3) as? String ?: return
                            if (targetIsAllow(pkg)) {
                                param.result = allowResult
                            }
                        }
                    },
                )
                printLog("MiuiLocalNotificationFix: hooked ${targetMethod.declaringClass.name}.${targetMethod.name}")
            } else {
                printLog("MiuiLocalNotificationFix: no compatible local notification hook found, skipping")
            }
        } catch (e: Throwable) {
            printLog("MiuiLocalNotificationFix hook error: ${e.message}")
        }
    }

    companion object {
        private val CANDIDATE_CLASSES = listOf(
            "com.android.server.notification.NotificationManagerServiceInjector",
            "com.android.server.notification.NotificationManagerServiceImpl",
        )
    }
}
