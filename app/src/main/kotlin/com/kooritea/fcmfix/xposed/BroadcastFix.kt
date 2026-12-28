package com.kooritea.fcmfix.xposed

import android.content.Intent
import android.os.Build
import com.kooritea.fcmfix.libxposed.MethodHook
import com.kooritea.fcmfix.libxposed.XposedBridge
import com.kooritea.fcmfix.util.XposedUtils
import java.lang.reflect.Method

class BroadcastFix(classLoader: ClassLoader) : XposedModule(classLoader) {

    init {
        try {
            startHookBroadcastIntentLocked()
        } catch (e: Throwable) {
            printLog("hook error broadcastIntentLocked:${e.message}")
        }
    }

    private fun startHookBroadcastIntentLocked() {
        var targetMethod: Method? = null
        var intentArgsIndex = -1
        var appOpArgsIndex = -1

        if (Build.VERSION.SDK_INT >= 35) {
            targetMethod = XposedUtils.tryFindMethodMostParam(
                classLoader,
                "com.android.server.am.BroadcastController",
                "broadcastIntentLocked",
            )
            if (targetMethod != null) {
                intentArgsIndex = findIntentIndex(targetMethod.parameterTypes, 3)
                appOpArgsIndex = findAppOpIndex(targetMethod, 13)
            }
        }
        if (targetMethod == null) {
            targetMethod = XposedUtils.tryFindMethodMostParam(
                classLoader,
                "com.android.server.am.ActivityManagerService",
                "broadcastIntentLocked",
            )
            if (targetMethod != null) {
                val types = targetMethod.parameterTypes
                val preferredIntent = if (Build.VERSION.SDK_INT == Build.VERSION_CODES.Q) 2 else 3
                val preferredAppOp = when (Build.VERSION.SDK_INT) {
                    Build.VERSION_CODES.Q -> 9
                    Build.VERSION_CODES.R -> 10
                    31, 32 -> if (types.size > 12 && types[12] == Int::class.javaPrimitiveType) 12 else 11
                    33 -> 12
                    else -> if (types.size > 13 && types[13] == Int::class.javaPrimitiveType) 13 else 12
                }
                intentArgsIndex = findIntentIndex(types, preferredIntent)
                appOpArgsIndex = findAppOpIndex(targetMethod, preferredAppOp)
            }
        }

        val method = targetMethod
        if (method != null &&
            intentArgsIndex in method.parameterTypes.indices &&
            appOpArgsIndex in method.parameterTypes.indices &&
            method.parameterTypes[intentArgsIndex] == Intent::class.java &&
            method.parameterTypes[appOpArgsIndex] == Int::class.javaPrimitiveType
        ) {
            createBroadcastIntentLockedHooker(intentArgsIndex, appOpArgsIndex, method)
        } else {
            printLog("broadcastIntentLocked hook 位置查找失败，fcmfix将不会工作。")
        }
    }

    private fun createBroadcastIntentLockedHooker(intentArgsIndex: Int, appOpArgsIndex: Int, method: Method) {
        printLog("Android API: ${Build.VERSION.SDK_INT}")
        printLog("appOp_args_index: $appOpArgsIndex")
        printLog("intent_args_index: $intentArgsIndex")
        printLog("hook target: ${method.declaringClass.name}")

        XposedBridge.hookMethod(
            method,
            object : MethodHook() {
                override fun beforeHookedMethod(param: HookParam) {
                    if (!isBootComplete || param.args.size <= maxOf(intentArgsIndex, appOpArgsIndex)) return
                    val intent = param.args[intentArgsIndex] as? Intent ?: return
                    if ((intent.flags and Intent.FLAG_INCLUDE_STOPPED_PACKAGES) == 0 && isFCMIntent(intent)) {
                        val target = extractTargetPackage(intent)
                        if (targetIsAllow(target)) {
                            val rawAppOp = param.args[appOpArgsIndex]
                            if (rawAppOp is Int && rawAppOp == -1) {
                                param.args[appOpArgsIndex] = 11
                            }
                            intent.addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES)
                            printLog("Send Forced Start Broadcast: $target", true)
                            OplusProxyFix.unfreeze(target)
                            HyperOsGreezeFix.unfreeze(target)
                        }
                    }
                }
            },
        )
    }

    companion object {
        internal fun findIntentIndex(types: Array<Class<*>>, preferredIndex: Int): Int {
            if (preferredIndex in types.indices && types[preferredIndex] == Intent::class.java) {
                return preferredIndex
            }
            return types.indexOfFirst { it == Intent::class.java }
        }

        internal fun findAppOpIndex(method: Method, preferredIndex: Int): Int {
            val parameters = method.parameters
            parameters.indexOfFirst { it.name == "appOp" && it.type == Int::class.javaPrimitiveType }
                .takeIf { it >= 0 }
                ?.let { return it }
            if (preferredIndex in parameters.indices && parameters[preferredIndex].type == Int::class.javaPrimitiveType) {
                return preferredIndex
            }
            return -1
        }
    }
}
