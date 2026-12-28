package com.kooritea.fcmfix

import com.kooritea.fcmfix.libxposed.XposedBridge
import com.kooritea.fcmfix.xposed.AutoStartFix
import com.kooritea.fcmfix.xposed.BroadcastFix
import com.kooritea.fcmfix.xposed.HyperOsGreezeFix
import com.kooritea.fcmfix.xposed.KeepNotification
import com.kooritea.fcmfix.xposed.MiuiLocalNotificationFix
import com.kooritea.fcmfix.xposed.OplusProxyFix
import com.kooritea.fcmfix.xposed.PowerkeeperFix
import com.kooritea.fcmfix.xposed.XposedModule
import io.github.libxposed.api.XposedModuleInterface

class XposedMain : io.github.libxposed.api.XposedModule() {

    override fun onSystemServerStarting(param: XposedModuleInterface.SystemServerStartingParam) {
        XposedBridge.init(this)
        XposedModule.setSelfPackageName("android")

        val classLoader = param.classLoader
        XposedBridge.log("[fcmfix] start hook BroadcastFix")
        BroadcastFix(classLoader)

        XposedBridge.log("[fcmfix] start hook MiuiLocalNotificationFix")
        MiuiLocalNotificationFix(classLoader)

        XposedBridge.log("[fcmfix] start hook AutoStartFix")
        AutoStartFix(classLoader)

        XposedBridge.log("[fcmfix] start hook KeepNotification")
        KeepNotification(classLoader)

        XposedBridge.log("[fcmfix] start hook OplusProxyFix")
        OplusProxyFix(classLoader)

        XposedBridge.log("[fcmfix] start hook HyperOsGreezeFix")
        HyperOsGreezeFix(classLoader)
    }

    override fun onPackageReady(param: XposedModuleInterface.PackageReadyParam) {
        XposedBridge.init(this)

        if (param.packageName == "com.miui.powerkeeper" && param.isFirstPackage) {
            XposedModule.setSelfPackageName("com.miui.powerkeeper")
            XposedBridge.log("[fcmfix] start hook com.miui.powerkeeper")
            PowerkeeperFix(param.classLoader)
        }
    }
}
