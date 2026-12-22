package com.kooritea.fcmfix.libxposed

import android.content.SharedPreferences
import android.util.Log
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Constructor
import java.lang.reflect.Executable
import java.lang.reflect.Field
import java.lang.reflect.Member
import java.lang.reflect.Method

abstract class MethodHook {
    class HookParam(
        val method: Member,
        val thisObject: Any?,
        val args: Array<Any?>,
    ) {
        var result: Any? = null
            set(value) {
                field = value
                throwable = null
                returnEarly = true
            }

        var throwable: Throwable? = null
            set(value) {
                field = value
                returnEarly = true
            }

        val hasThrowable: Boolean
            get() = throwable != null

        internal var returnEarly: Boolean = false
            private set

        internal fun resetReturnEarly() {
            returnEarly = false
        }
    }

    class Unhook(private val handle: XposedInterface.HookHandle) {
        fun unhook() {
            handle.unhook()
        }
    }

    open fun beforeHookedMethod(param: HookParam) {}

    open fun afterHookedMethod(param: HookParam) {}
}

abstract class MethodReplacement : MethodHook() {
    override fun beforeHookedMethod(param: HookParam) {
        param.result = replaceHookedMethod(param)
    }

    protected abstract fun replaceHookedMethod(param: HookParam): Any?

    companion object {
        val DO_NOTHING: MethodReplacement = returnConstant(null)

        fun returnConstant(constant: Any?): MethodReplacement = object : MethodReplacement() {
            override fun replaceHookedMethod(param: HookParam): Any? = constant
        }
    }
}

object XposedBridge {
    @Volatile
    private var xposedInterface: XposedInterface? = null

    fun init(xposed: XposedInterface) {
        xposedInterface = xposed
    }

    fun log(text: String) {
        val iface = xposedInterface
        if (iface != null) {
            try {
                iface.log(Log.INFO, "fcmfix", text)
                return
            } catch (_: Throwable) {
                // Fall back to android.util.Log if framework logging fails.
            }
        }
        Log.i("fcmfix", text)
    }

    fun getRemotePreferences(group: String): SharedPreferences =
        requireInterface().getRemotePreferences(group)

    fun hookMethod(member: Member, callback: MethodHook): MethodHook.Unhook {
        val iface = requireInterface()
        val executable = member as? Executable
            ?: throw IllegalArgumentException("Only Method/Constructor can be hooked")

        val handle = iface.hook(executable).intercept { chain ->
            val param = MethodHook.HookParam(
                method = chain.executable,
                thisObject = chain.thisObject,
                args = chain.args.toTypedArray(),
            )
            callback.beforeHookedMethod(param)

            if (!param.returnEarly) {
                try {
                    param.result = chain.proceed(param.args)
                } catch (t: Throwable) {
                    param.throwable = t
                }
                param.resetReturnEarly()
            }

            callback.afterHookedMethod(param)

            param.throwable?.let { throw it }
            param.result
        }
        return MethodHook.Unhook(handle)
    }

    private fun requireInterface(): XposedInterface =
        xposedInterface ?: throw IllegalStateException("XposedBridge not initialized")
}

object XposedHelpers {
    class ClassNotFoundError(className: String, cause: Throwable) : Error(className, cause)

    fun findClass(className: String, classLoader: ClassLoader): Class<*> = try {
        Class.forName(className, false, classLoader)
    } catch (e: ClassNotFoundException) {
        throw ClassNotFoundError(className, e)
    }

    fun findClassIfExists(className: String, classLoader: ClassLoader): Class<*>? = try {
        Class.forName(className, false, classLoader)
    } catch (_: ClassNotFoundException) {
        null
    }

    fun findMethodExact(clazz: Class<*>, methodName: String, vararg parameterTypes: Class<*>): Method = try {
        clazz.getDeclaredMethod(methodName, *parameterTypes).apply { isAccessible = true }
    } catch (_: NoSuchMethodException) {
        throw NoSuchMethodError("${clazz.name}#$methodName")
    }

    fun findConstructorExact(clazz: Class<*>, vararg parameterTypes: Class<*>): Constructor<*> = try {
        clazz.getDeclaredConstructor(*parameterTypes).apply { isAccessible = true }
    } catch (_: NoSuchMethodException) {
        throw NoSuchMethodError("${clazz.name}#<init>")
    }

    fun findAndHookMethod(
        className: String,
        classLoader: ClassLoader,
        methodName: String,
        vararg parameterTypesAndCallback: Any,
    ): MethodHook.Unhook = findAndHookMethod(findClass(className, classLoader), methodName, *parameterTypesAndCallback)

    fun findAndHookMethod(
        clazz: Class<*>,
        methodName: String,
        vararg parameterTypesAndCallback: Any,
    ): MethodHook.Unhook {
        val (paramTypes, callback) = parseHookArgs(parameterTypesAndCallback)
        return XposedBridge.hookMethod(findMethodExact(clazz, methodName, *paramTypes), callback)
    }

    fun findAndHookConstructor(
        clazz: Class<*>,
        vararg parameterTypesAndCallback: Any,
    ): MethodHook.Unhook {
        val (paramTypes, callback) = parseHookArgs(parameterTypesAndCallback)
        return XposedBridge.hookMethod(findConstructorExact(clazz, *paramTypes), callback)
    }

    fun getObjectField(obj: Any, fieldName: String): Any? =
        findField(obj.javaClass, fieldName).get(obj)

    fun setObjectField(obj: Any, fieldName: String, value: Any?) {
        findField(obj.javaClass, fieldName).set(obj, value)
    }

    fun getStaticObjectField(clazz: Class<*>, fieldName: String): Any? =
        findField(clazz, fieldName).get(null)

    fun setStaticBooleanField(clazz: Class<*>, fieldName: String, value: Boolean) {
        findField(clazz, fieldName).setBoolean(null, value)
    }

    fun callMethod(obj: Any, methodName: String, vararg args: Any?): Any? {
        val method = findBestMethod(obj.javaClass, methodName, args)
        return method.invoke(obj, *args)
    }

    fun callStaticMethod(clazz: Class<*>, methodName: String, vararg args: Any?): Any? {
        val method = findBestMethod(clazz, methodName, args)
        return method.invoke(null, *args)
    }

    private fun parseHookArgs(args: Array<out Any>): Pair<Array<Class<*>>, MethodHook> {
        val callback = args.lastOrNull() as? MethodHook
            ?: throw IllegalArgumentException("Last argument must be MethodHook")
        val types = Array<Class<*>>(args.size - 1) { index ->
            args[index] as? Class<*>
                ?: throw IllegalArgumentException("Parameter type must be Class at index $index")
        }
        return types to callback
    }

    private fun findField(clazz: Class<*>, fieldName: String): Field {
        var current: Class<*>? = clazz
        while (current != null) {
            try {
                return current.getDeclaredField(fieldName).apply { isAccessible = true }
            } catch (_: NoSuchFieldException) {
                current = current.superclass
            }
        }
        throw NoSuchFieldError("${clazz.name}#$fieldName")
    }

    private fun findBestMethod(clazz: Class<*>, methodName: String, args: Array<out Any?>): Method {
        var best: Method? = null
        var bestScore = -1
        for (m in clazz.declaredMethods) {
            if (m.name != methodName) continue
            val pts = m.parameterTypes
            if (pts.size != args.size) continue
            var score = 0
            var ok = true
            for (i in pts.indices) {
                val arg = args[i] ?: continue
                val boxed = boxPrimitive(pts[i])
                if (!boxed.isAssignableFrom(arg.javaClass)) {
                    ok = false
                    break
                }
                if (boxed == arg.javaClass) score++
            }
            if (ok && score >= bestScore) {
                best = m
                bestScore = score
            }
        }
        return best?.apply { isAccessible = true } ?: throw NoSuchMethodError("${clazz.name}#$methodName")
    }

    private fun boxPrimitive(cls: Class<*>): Class<*> = when (cls) {
        Int::class.javaPrimitiveType -> Int::class.javaObjectType
        Long::class.javaPrimitiveType -> Long::class.javaObjectType
        Boolean::class.javaPrimitiveType -> Boolean::class.javaObjectType
        Float::class.javaPrimitiveType -> Float::class.javaObjectType
        Double::class.javaPrimitiveType -> Double::class.javaObjectType
        Byte::class.javaPrimitiveType -> Byte::class.javaObjectType
        Short::class.javaPrimitiveType -> Short::class.javaObjectType
        Char::class.javaPrimitiveType -> Char::class.javaObjectType
        else -> cls
    }
}
