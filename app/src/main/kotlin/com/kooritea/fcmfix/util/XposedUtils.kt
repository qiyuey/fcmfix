package com.kooritea.fcmfix.util

import com.kooritea.fcmfix.libxposed.MethodHook
import com.kooritea.fcmfix.libxposed.XposedBridge
import com.kooritea.fcmfix.libxposed.XposedHelpers
import java.lang.reflect.Constructor
import java.lang.reflect.Method

object XposedUtils {
    fun findAndHookConstructorAnyParam(
        clazz: Class<*>,
        callback: MethodHook,
        vararg parameterTypes: Class<*>,
    ): MethodHook.Unhook {
        var bestMatch: Constructor<*>? = null
        var matchCount = -1
        for (constructor in clazz.declaredConstructors) {
            val pts = constructor.parameterTypes
            val count = (0 until minOf(pts.size, parameterTypes.size)).count { parameterTypes[it] == pts[it] }
            if (count >= matchCount) {
                matchCount = count
                bestMatch = constructor
            }
        }
        val target = bestMatch ?: throw NoSuchMethodError(clazz.name)
        return XposedBridge.hookMethod(XposedHelpers.findConstructorExact(clazz, *target.parameterTypes), callback)
    }

    fun tryFindMethodMostParam(classLoader: ClassLoader, className: String, methodName: String): Method? {
        val clazz = XposedHelpers.findClassIfExists(className, classLoader) ?: return null
        return tryFindMethodMostParam(clazz, methodName)
    }

    fun tryFindMethodMostParam(clazz: Class<*>, methodName: String): Method? =
        clazz.declaredMethods
            .asSequence()
            .filter { it.name == methodName }
            .maxByOrNull { it.parameterTypes.size }

    fun findAndHookMethodAnyParam(
        clazz: Class<*>,
        methodName: String,
        callback: MethodHook,
        vararg parameterTypes: Class<*>,
    ): MethodHook.Unhook {
        var bestMatch: Method? = null
        var matchCount = -1
        for (method in clazz.declaredMethods) {
            if (method.name != methodName) continue
            val pts = method.parameterTypes
            val count = (0 until minOf(pts.size, parameterTypes.size)).count { parameterTypes[it] == pts[it] }
            if (count >= matchCount) {
                matchCount = count
                bestMatch = method
            }
        }
        val target = bestMatch ?: throw NoSuchMethodError("${clazz.name}#$methodName")
        return XposedBridge.hookMethod(XposedHelpers.findMethodExact(clazz, methodName, *target.parameterTypes), callback)
    }

    fun tryFindAndHookMethod(
        clazz: Class<*>,
        methodName: String,
        parameterCount: Int,
        callback: MethodHook,
    ): MethodHook.Unhook? = try {
        findAndHookMethod(clazz, methodName, parameterCount, callback)
    } catch (_: NoSuchMethodError) {
        null
    }

    fun findAndHookMethod(
        clazz: Class<*>,
        methodName: String,
        parameterCount: Int,
        callback: MethodHook,
    ): MethodHook.Unhook {
        val method = findMethod(clazz, methodName, parameterCount)
            ?: throw NoSuchMethodError("${clazz.name}#$methodName")
        return XposedBridge.hookMethod(XposedHelpers.findMethodExact(clazz, methodName, *method.parameterTypes), callback)
    }

    fun findMethod(clazz: Class<*>, methodName: String, parameterCount: Int): Method? =
        clazz.declaredMethods.lastOrNull { it.name == methodName && it.parameterTypes.size == parameterCount }
}
