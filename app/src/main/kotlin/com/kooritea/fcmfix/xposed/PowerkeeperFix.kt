package com.kooritea.fcmfix.xposed

import android.content.Context
import com.kooritea.fcmfix.libxposed.MethodHook
import com.kooritea.fcmfix.libxposed.XposedHelpers
import com.kooritea.fcmfix.util.XposedUtils

class PowerkeeperFix(classLoader: ClassLoader) : XposedModule(classLoader) {

    init {
        hookMilletConfig()
        hookSimpleSettingsGmsControl()
        hookMilletPolicy()
    }

    private fun hookMilletConfig() {
        try {
            val milletConfig = XposedHelpers.findClassIfExists("com.miui.powerkeeper.millet.MilletConfig", classLoader)
            if (milletConfig == null) {
                printLog("PowerkeeperFix: MilletConfig not present on this ROM, skipping")
                return
            }
            XposedHelpers.setStaticBooleanField(milletConfig, "isGlobal", true)
            printLog("Set com.miui.powerkeeper.millet.MilletConfig.isGlobal to true")
        } catch (e: Throwable) {
            printLog("PowerkeeperFix: MilletConfig hook skipped: ${e.message}")
        }
    }

    private fun hookSimpleSettingsGmsControl() {
        try {
            val misc = XposedHelpers.findClassIfExists("com.miui.powerkeeper.provider.SimpleSettings\$Misc", classLoader)
            if (misc == null) {
                printLog("PowerkeeperFix: SimpleSettings\$Misc not present on this ROM, skipping")
                return
            }
            val gmsControlHook = object : MethodHook() {
                override fun afterHookedMethod(param: HookParam) {
                    if (param.hasThrowable) return
                    if (param.args.getOrNull(1) == "gms_control") {
                        printLog("PowerKeeper: bypassed gms_control limitation", true)
                        param.result = false
                    }
                }
            }
            when {
                XposedUtils.tryFindAndHookMethod(misc, "getBooleanForUser", 4, gmsControlHook) != null ->
                    printLog("PowerkeeperFix: hooked SimpleSettings\$Misc.getBooleanForUser(4)")
                XposedUtils.tryFindAndHookMethod(misc, "getBoolean", 3, gmsControlHook) != null ->
                    printLog("PowerkeeperFix: hooked SimpleSettings\$Misc.getBoolean(3)")
                else ->
                    printLog("PowerkeeperFix: SimpleSettings\$Misc.getBoolean* not found")
            }
        } catch (e: Throwable) {
            printLog("PowerkeeperFix: SimpleSettings\$Misc hook failed: ${e.message}")
        }
    }

    private fun hookMilletPolicy() {
        try {
            val milletPolicy = XposedHelpers.findClassIfExists("com.miui.powerkeeper.millet.MilletPolicy", classLoader)
            if (milletPolicy == null) {
                printLog("PowerkeeperFix: MilletPolicy not present on this ROM, skipping")
                return
            }
            val methodHook = object : MethodHook() {
                override fun afterHookedMethod(param: HookParam) {
                    val instance = param.thisObject
                    if (param.hasThrowable || instance == null) return
                    for (field in milletPolicy.declaredFields) {
                        when (field.name) {
                            "mSystemBlackList" -> mutateStringListField(instance, field.name, false, "com.google.android.gms")
                            "whiteApps" -> mutateStringListField(instance, field.name, false, "com.google.android.gms", "com.google.android.ext.services")
                            "mDataWhiteList" -> mutateStringListField(instance, field.name, true, "com.google.android.gms")
                        }
                    }
                }
            }
            XposedHelpers.findAndHookConstructor(milletPolicy, Context::class.java, methodHook)
            printLog("PowerkeeperFix: hooked MilletPolicy(Context)")
        } catch (e: Throwable) {
            printLog("PowerkeeperFix: MilletPolicy hook skipped: ${e.message}")
        }
    }

    private fun mutateStringListField(target: Any, fieldName: String, add: Boolean, vararg packages: String) {
        try {
            val list = XposedHelpers.getObjectField(target, fieldName) as? List<*> ?: return
            val copy = ArrayList<Any?>(list)
            var changed = false
            for (pkg in packages) {
                if (add) {
                    if (pkg !in copy) {
                        copy.add(pkg)
                        changed = true
                    }
                } else if (copy.remove(pkg)) {
                    changed = true
                }
            }
            if (changed) {
                XposedHelpers.setObjectField(target, fieldName, copy)
                printLog("PowerkeeperFix: updated MilletPolicy.$fieldName")
            }
        } catch (e: Throwable) {
            printLog("PowerkeeperFix: failed to update MilletPolicy.$fieldName: ${e.message}")
        }
    }
}
