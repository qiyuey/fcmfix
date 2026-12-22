package com.kooritea.fcmfix

import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import com.kooritea.fcmfix.ui.AppEntry
import com.kooritea.fcmfix.ui.FcmFixScreen
import com.kooritea.fcmfix.ui.FcmFixUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private var loadingApps by mutableStateOf(true)
    private var apps by mutableStateOf<List<AppEntry>>(emptyList())
    private var localError by mutableStateOf<String?>(null)
    private var refreshJob: Job? = null

    private val fcmApp: FcmFixApp
        get() = application as FcmFixApp

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        refreshApps()

        setContent {
            val serviceSnapshot by fcmApp.serviceState.collectAsState()
            LaunchedEffect(serviceSnapshot.configLoaded) {
                if (serviceSnapshot.configLoaded) {
                    refreshApps()
                }
            }
            val uiState = FcmFixUiState(
                loadingApps = loadingApps,
                apps = apps,
                config = serviceSnapshot.config,
                configLoaded = serviceSnapshot.configLoaded,
                xposedStatus = serviceSnapshot.xposedStatus,
                errorMessage = localError ?: serviceSnapshot.errorMessage,
            )
            FcmFixScreen(
                state = uiState,
                onToggleApp = ::toggleApp,
                onSelectAllFcmApps = ::selectAllFcmApps,
                onToggleDisableAutoClean = { enabled ->
                    fcmApp.mutateConfig { it.copy(disableAutoCleanNotification = enabled) }
                },
                onOpenDiagnostics = ::openFcmDiagnostics,
                onRefreshApps = ::refreshApps,
                onRetryLoadConfig = { fcmApp.retryLoadConfig() },
                onDismissError = {
                    localError = null
                    fcmApp.dismissError()
                },
            )
        }
    }

    private fun refreshApps() {
        refreshJob?.cancel()
        refreshJob = lifecycleScope.launch {
            loadingApps = true
            val result = withContext(Dispatchers.IO) {
                fcmApp.repository.loadInstalledApps(fcmApp.serviceState.value.config.allowList)
            }
            loadingApps = false
            result.onSuccess { list ->
                apps = list
            }.onFailure { err ->
                localError = "读取应用列表失败：${err.message}"
            }
        }
    }

    private fun toggleApp(packageName: String, allow: Boolean) {
        fcmApp.mutateConfig { current ->
            val next = current.allowList.toMutableSet()
            if (allow) next.add(packageName) else next.remove(packageName)
            current.copy(allowList = next)
        }
    }

    private fun selectAllFcmApps() {
        val fcmPackages = apps.asSequence().filter { it.includeFcm }.map { it.packageName }.toList()
        if (fcmPackages.isEmpty()) return
        fcmApp.mutateConfig { current ->
            current.copy(allowList = current.allowList + fcmPackages)
        }
    }

    private fun openFcmDiagnostics() {
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                setPackage("com.google.android.gms")
                component = ComponentName(
                    "com.google.android.gms",
                    "com.google.android.gms.gcm.GcmDiagnostics",
                )
            }
            startActivity(intent)
        }.onFailure { error ->
            localError = "无法打开 FCM Diagnostics：${error.message}"
        }
    }
}
