package com.kooritea.fcmfix.xposed

import android.annotation.SuppressLint
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.UserManager
import android.util.Log
import com.kooritea.fcmfix.libxposed.MethodHook
import com.kooritea.fcmfix.libxposed.XposedBridge
import com.kooritea.fcmfix.libxposed.XposedHelpers
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

abstract class XposedModule protected constructor(protected val classLoader: ClassLoader) {

    data class ConfigSnapshot(
        val allowList: Set<String> = emptySet(),
        val disableAutoCleanNotification: Boolean = false,
        val loaded: Boolean = false,
    )

    init {
        instances.add(this)
        if (instances.size == 1) {
            initContext(classLoader)
        } else {
            val ctx = context
            if (ctx != null && isUserUnlocked(ctx)) {
                try {
                    onCanReadConfig()
                } catch (e: Throwable) {
                    printLog(e.message.toString())
                }
            }
        }
    }

    protected open fun onCanReadConfig() {}

    protected fun targetIsAllow(packageName: String?): Boolean {
        if (packageName.isNullOrEmpty()) return false
        val snapshot = configSnapshot
        if (!snapshot.loaded) {
            checkUserDeviceUnlockAndUpdateConfig()
        }
        if (packageName == "com.kooritea.fcmfix") return true
        return packageName in snapshot.allowList
    }

    protected fun getBooleanConfig(key: String, defaultValue: Boolean): Boolean {
        val snapshot = configSnapshot
        if (!snapshot.loaded) {
            checkUserDeviceUnlockAndUpdateConfig()
        }
        if (!snapshot.loaded) return defaultValue
        return when (key) {
            "disableAutoCleanNotification" -> snapshot.disableAutoCleanNotification
            else -> defaultValue
        }
    }

    protected fun checkUserDeviceUnlockAndUpdateConfig() {
        val ctx = context
        if (ctx != null && isUserUnlocked(ctx)) {
            try {
                onUpdateConfig()
            } catch (e: Throwable) {
                printLog("更新配置文件失败: ${e.message}")
            }
        }
    }

    protected fun isFCMAction(action: String?): Boolean =
        action != null && (
            action.endsWith(".android.c2dm.intent.RECEIVE") ||
                action == "com.google.firebase.MESSAGING_EVENT" ||
                action == "com.google.firebase.INSTANCE_ID_EVENT"
            )

    protected fun isFCMIntent(intent: Intent?): Boolean =
        intent != null && isFCMAction(intent.action)

    companion object {
        private const val TAG = "FcmFix"

        @Volatile
        private var selfPackageName: String = "UNKNOWN"

        @Volatile
        private var configSnapshot: ConfigSnapshot = ConfigSnapshot()

        @SuppressLint("StaticFieldLeak")
        @Volatile
        @JvmStatic
        protected var context: Context? = null

        private val instances = CopyOnWriteArrayList<XposedModule>()
        private val isInitReceiver = AtomicBoolean(false)

        @Volatile
        var isBootComplete: Boolean = false
            private set

        private val reloadScheduled = AtomicBoolean(false)
        private val configExecutor = Executors.newSingleThreadExecutor { r ->
            Thread(r, "FcmFix-ConfigLoader").apply { isDaemon = true }
        }

        fun setSelfPackageName(packageName: String) {
            selfPackageName = packageName
        }

        fun getSelfPackageName(): String = selfPackageName

        fun extractTargetPackage(intent: Intent?): String? {
            if (intent == null) return null
            return intent.component?.packageName ?: intent.`package`
        }

        @JvmOverloads
        fun printLog(text: String?, isDiagnosticsLog: Boolean = false) {
            val safeText = text.orEmpty()
            Log.d(TAG, safeText)
            val ctx = context
            if (isDiagnosticsLog && ctx != null) {
                val log = Intent("com.kooritea.fcmfix.log").apply {
                    `package` = "com.google.android.gms"
                    putExtra("text", "[$selfPackageName]$safeText")
                }
                try {
                    ctx.sendBroadcast(log)
                    return
                } catch (_: Throwable) {
                    // Fall back to XposedBridge.log below.
                }
            }
            XposedBridge.log("[fcmfix] [$selfPackageName]$safeText")
        }

        private fun isUserUnlocked(ctx: Context): Boolean {
            val userManager = ctx.getSystemService(UserManager::class.java)
            return userManager != null && userManager.isUserUnlocked
        }

        private fun initContext(classLoader: ClassLoader) {
            XposedHelpers.findAndHookMethod(
                "android.content.ContextWrapper",
                classLoader,
                "attachBaseContext",
                Context::class.java,
                object : MethodHook() {
                    override fun afterHookedMethod(param: HookParam) {
                        if (param.hasThrowable) return
                        if (context == null && param.thisObject is Context) {
                            val ctx = param.thisObject
                            context = ctx
                            if (isUserUnlocked(ctx)) {
                                callAllOnCanReadConfig()
                            } else {
                                registerExportedReceiver(ctx, unlockBroadcastReceiver, IntentFilter(Intent.ACTION_USER_UNLOCKED))
                            }
                        }
                    }
                },
            )
        }

        @SuppressLint("UnspecifiedRegisterReceiverFlag")
        private fun registerExportedReceiver(ctx: Context, receiver: BroadcastReceiver, filter: IntentFilter) {
            if (Build.VERSION.SDK_INT >= 34) {
                ctx.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                ctx.registerReceiver(receiver, filter)
            }
        }

        private fun callAllOnCanReadConfig() {
            initReceiver()
            onUpdateConfig()
            if (selfPackageName == "android") {
                Thread({
                    try {
                        Thread.sleep(60_000)
                        isBootComplete = true
                        printLog("Boot Complete")
                    } catch (e: Throwable) {
                        printLog(e.message)
                    }
                }, "FcmFix-BootWait").apply { isDaemon = true }.start()
            } else {
                isBootComplete = true
            }
            for (instance in instances) {
                try {
                    instance.onCanReadConfig()
                } catch (e: Throwable) {
                    printLog(e.message)
                }
            }
        }

        private val unlockBroadcastReceiver = object : BroadcastReceiver() {
            override fun onReceive(receiverCtx: Context?, intent: Intent?) {
                if (intent?.action == Intent.ACTION_USER_UNLOCKED) {
                    context?.let {
                        try {
                            it.unregisterReceiver(this)
                        } catch (_: Throwable) {
                        }
                    }
                    callAllOnCanReadConfig()
                }
            }
        }

        private fun onUpdateConfig() {
            if (!reloadScheduled.compareAndSet(false, true)) return
            configExecutor.execute {
                reloadScheduled.set(false)
                try {
                    val remotePreferences = XposedBridge.getRemotePreferences("config")
                    val loadedAllow = remotePreferences.getStringSet("allowList", emptySet())?.toSet().orEmpty()
                    val next = ConfigSnapshot(
                        allowList = loadedAllow,
                        disableAutoCleanNotification = remotePreferences.getBoolean("disableAutoCleanNotification", false),
                        loaded = true,
                    )
                    configSnapshot = next
                    if (selfPackageName == "android") {
                        printLog("[Modern Xposed API]onUpdateConfig allowList size: ${next.allowList.size}")
                    }
                } catch (e: Throwable) {
                    printLog("通过现代Xposed API读取配置失败: ${e.message}")
                }
            }
        }

        private fun onUninstallFcmfix() {
            val ctx = context ?: return
            val notificationManager = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            notificationManager.getNotificationChannel("fcmfix")?.let { channel ->
                notificationManager.deleteNotificationChannel(channel.id)
            }
        }

        private fun initReceiver() {
            val ctx = context ?: return
            if (!isInitReceiver.compareAndSet(false, true)) return

            registerExportedReceiver(
                ctx,
                object : BroadcastReceiver() {
                    override fun onReceive(receiverCtx: Context?, intent: Intent?) {
                        if (intent?.action == "com.kooritea.fcmfix.update.config") {
                            onUpdateConfig()
                        }
                    }
                },
                IntentFilter("com.kooritea.fcmfix.update.config"),
            )

            val uninstallFilter = IntentFilter(Intent.ACTION_PACKAGE_REMOVED).apply { addDataScheme("package") }
            registerExportedReceiver(
                ctx,
                object : BroadcastReceiver() {
                    override fun onReceive(receiverCtx: Context?, intent: Intent?) {
                        if (intent?.action != Intent.ACTION_PACKAGE_REMOVED) return
                        if (intent.data?.schemeSpecificPart != "com.kooritea.fcmfix") return
                        if (intent.extras?.getBoolean(Intent.EXTRA_REPLACING, false) == true) return
                        onUninstallFcmfix()
                        if (selfPackageName == "android") {
                            printLog("Fcmfix已卸载，重启后停止生效。")
                        }
                    }
                },
                uninstallFilter,
            )
        }
    }
}
