package com.kooritea.fcmfix.ui

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.util.Log
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import io.github.libxposed.service.XposedService
import java.text.Collator
import java.util.Locale

data class FcmConfigState(
    val allowList: Set<String> = emptySet(),
    val disableAutoCleanNotification: Boolean = false,
    val includeIceBoxDisableApp: Boolean = false,
    val noResponseNotification: Boolean = false,
)

data class AppEntry(
    val name: String,
    val packageName: String,
    val includeFcm: Boolean,
    val icon: ImageBitmap?,
)

data class XposedStatus(
    val connected: Boolean = false,
    val frameworkName: String = "",
    val frameworkVersion: String = "",
    val apiVersion: Int = 0,
)

enum class AppFilterMode {
    ALL,
    FCM,
    ENABLED,
}

object FcmAppFilter {
    private val fcmReceivers = setOf(
        "com.google.firebase.iid.FirebaseInstanceIdReceiver",
    )
    private const val C2DM_SEND_PERMISSION = "com.google.android.c2dm.permission.SEND"

    fun hasFcmReceiver(receiverNames: Iterable<String>, receiverPermissions: Iterable<String?> = emptyList()): Boolean =
        receiverNames.any { it in fcmReceivers } || receiverPermissions.any { it == C2DM_SEND_PERMISSION }

    fun filterAndSort(
        apps: List<AppEntry>,
        allowList: Set<String>,
        query: String,
        filterMode: AppFilterMode,
        locale: Locale = Locale.getDefault(),
    ): List<AppEntry> {
        val trimmed = query.trim().lowercase(locale)
        val collator = Collator.getInstance(locale)
        return apps
            .asSequence()
            .filter {
                when (filterMode) {
                    AppFilterMode.ALL -> true
                    AppFilterMode.FCM -> it.includeFcm
                    AppFilterMode.ENABLED -> it.packageName in allowList
                }
            }
            .filter {
                trimmed.isEmpty() ||
                    it.name.lowercase(locale).contains(trimmed) ||
                    it.packageName.lowercase(locale).contains(trimmed)
            }
            .sortedWith(
                compareByDescending<AppEntry> { it.packageName in allowList }
                    .thenByDescending { it.includeFcm }
                    .thenComparator { a, b -> collator.compare(a.name, b.name) }
                    .thenBy { it.packageName }
            )
            .toList()
    }
}

class FcmFixRepository(private val appContext: Context) {

    fun readRemoteConfig(service: XposedService?): FcmConfigState? = runCatching {
        val pref = getRemotePreferencesOrNull(service) ?: return@runCatching null
        val loadedAllow = pref.getStringSet("allowList", emptySet())?.toSet().orEmpty()
        FcmConfigState(
            allowList = loadedAllow,
            disableAutoCleanNotification = pref.getBoolean("disableAutoCleanNotification", false),
            includeIceBoxDisableApp = pref.getBoolean("includeIceBoxDisableApp", false),
            noResponseNotification = pref.getBoolean("noResponseNotification", false),
        )
    }.onFailure { t ->
        Log.e("FcmFixRepository", "readRemoteConfig failed: ${t.message}")
    }.getOrNull()

    fun writeRemoteConfig(service: XposedService?, state: FcmConfigState): Result<Unit> = runCatching {
        val pref = getRemotePreferencesOrNull(service)
            ?: throw IllegalStateException("XposedService 未连接，请在 LSPosed 中启用模块后重启")
        val saved = pref.edit()
            .putBoolean("init", true)
            .putStringSet("allowList", HashSet(state.allowList))
            .putBoolean("disableAutoCleanNotification", state.disableAutoCleanNotification)
            .putBoolean("includeIceBoxDisableApp", state.includeIceBoxDisableApp)
            .putBoolean("noResponseNotification", state.noResponseNotification)
            .commit()
        if (!saved) {
            throw IllegalStateException("远程配置写入失败")
        }
        appContext.sendBroadcast(Intent("com.kooritea.fcmfix.update.config"))
    }

    fun loadInstalledApps(existingAllowList: Set<String> = emptySet()): Result<List<AppEntry>> = runCatching {
        val pm = appContext.packageManager
        val flags = PackageManager.GET_RECEIVERS or
            PackageManager.MATCH_DISABLED_COMPONENTS or
            PackageManager.MATCH_UNINSTALLED_PACKAGES
        val packages = pm.getInstalledPackages(flags)
        val result = ArrayList<AppEntry>(packages.size)
        for (pkg in packages) {
            val receivers = pkg.receivers
            if (receivers == null && pkg.packageName !in existingAllowList) {
                continue
            }
            val appInfo = pkg.applicationInfo ?: continue
            val includeFcm = receivers != null && FcmAppFilter.hasFcmReceiver(
                receiverNames = receivers.mapNotNull { it.name },
                receiverPermissions = receivers.map { it.permission },
            )
            val label = runCatching { appInfo.loadLabel(pm).toString() }.getOrDefault(pkg.packageName)
            val icon = runCatching { appInfo.loadIcon(pm).toBoundedImageBitmap(96) }.getOrNull()
            result.add(
                AppEntry(
                    name = label,
                    packageName = pkg.packageName,
                    includeFcm = includeFcm,
                    icon = icon,
                )
            )
        }
        result
    }

    private fun getRemotePreferencesOrNull(service: XposedService?): SharedPreferences? {
        if (service == null) return null
        return try {
            service.getRemotePreferences("config")
        } catch (t: Throwable) {
            Log.e("FcmFixRepository", "getRemotePreferences failed: ${t.message}")
            null
        }
    }

    private fun Drawable.toBoundedImageBitmap(maxPx: Int): ImageBitmap {
        if (this is BitmapDrawable && bitmap != null && !bitmap.isRecycled
            && bitmap.width <= maxPx && bitmap.height <= maxPx
        ) {
            return bitmap.asImageBitmap()
        }
        val width = intrinsicWidth.takeIf { it > 0 }?.coerceAtMost(maxPx) ?: maxPx
        val height = intrinsicHeight.takeIf { it > 0 }?.coerceAtMost(maxPx) ?: maxPx
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        setBounds(0, 0, canvas.width, canvas.height)
        draw(canvas)
        return bmp.asImageBitmap()
    }
}
