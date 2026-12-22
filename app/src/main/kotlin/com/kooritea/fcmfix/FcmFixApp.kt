package com.kooritea.fcmfix

import android.app.Application
import android.util.Log
import com.kooritea.fcmfix.ui.FcmConfigState
import com.kooritea.fcmfix.ui.FcmFixRepository
import com.kooritea.fcmfix.ui.XposedStatus
import io.github.libxposed.service.XposedService
import io.github.libxposed.service.XposedServiceHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong

data class ServiceSnapshot(
    val xposedStatus: XposedStatus = XposedStatus(),
    val configLoaded: Boolean = false,
    val config: FcmConfigState = FcmConfigState(),
    val confirmedConfig: FcmConfigState = FcmConfigState(),
    val errorMessage: String? = null,
)

class FcmFixApp : Application() {
    private sealed interface ConfigCommand {
        data class Load(val service: XposedService, val revision: Long) : ConfigCommand
        data class Write(val config: FcmConfigState, val revision: Long) : ConfigCommand
    }

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val commandChannel = Channel<ConfigCommand>(Channel.UNLIMITED)
    private val latestRevision = AtomicLong(0L)

    @Volatile
    private var currentService: XposedService? = null

    lateinit var repository: FcmFixRepository
        private set

    private val _serviceState = MutableStateFlow(ServiceSnapshot())
    val serviceState: StateFlow<ServiceSnapshot> = _serviceState.asStateFlow()

    override fun onCreate() {
        super.onCreate()
        repository = FcmFixRepository(applicationContext)
        startConfigActor()
        try {
            XposedServiceHelper.registerListener(object : XposedServiceHelper.OnServiceListener {
                override fun onServiceBind(service: XposedService) {
                    currentService = service
                    val rev = latestRevision.incrementAndGet()
                    val status = XposedStatus(
                        connected = true,
                        frameworkName = service.frameworkName,
                        frameworkVersion = service.frameworkVersion,
                        apiVersion = service.apiVersion,
                    )
                    _serviceState.update {
                        it.copy(xposedStatus = status, configLoaded = false, errorMessage = null)
                    }
                    commandChannel.trySend(ConfigCommand.Load(service, rev))
                }

                override fun onServiceDied(service: XposedService) {
                    if (currentService === service) {
                        currentService = null
                        latestRevision.incrementAndGet()
                        _serviceState.update {
                            it.copy(xposedStatus = XposedStatus(connected = false), configLoaded = false)
                        }
                    }
                }
            })
        } catch (t: Throwable) {
            Log.e("FcmFixApp", "registerListener failed: ${t.message}")
        }
    }

    private fun startConfigActor() {
        appScope.launch {
            for (cmd in commandChannel) {
                when (cmd) {
                    is ConfigCommand.Load -> handleLoad(cmd)
                    is ConfigCommand.Write -> handleWrite(cmd)
                }
            }
        }
    }

    private fun handleLoad(cmd: ConfigCommand.Load) {
        if (currentService !== cmd.service || cmd.revision < latestRevision.get()) {
            return
        }
        val loaded = repository.readRemoteConfig(cmd.service)
        if (currentService !== cmd.service || cmd.revision < latestRevision.get()) {
            return
        }
        if (loaded != null) {
            _serviceState.update {
                it.copy(
                    configLoaded = true,
                    config = loaded,
                    confirmedConfig = loaded,
                    errorMessage = null,
                )
            }
        } else {
            _serviceState.update {
                it.copy(
                    configLoaded = false,
                    errorMessage = "读取远程配置失败，请重试",
                )
            }
        }
    }

    private fun handleWrite(cmd: ConfigCommand.Write) {
        // Coalesce superseded writes so an older snapshot can never overwrite a newer one.
        if (cmd.revision < latestRevision.get()) {
            return
        }
        val service = currentService
        val result = repository.writeRemoteConfig(service, cmd.config)
        result.onSuccess {
            _serviceState.update { snapshot ->
                snapshot.copy(confirmedConfig = cmd.config)
            }
        }.onFailure { error ->
            _serviceState.update { snapshot ->
                if (latestRevision.get() == cmd.revision) {
                    snapshot.copy(
                        config = snapshot.confirmedConfig,
                        errorMessage = error.message ?: "写入配置失败",
                    )
                } else {
                    snapshot.copy(errorMessage = error.message ?: "写入配置失败")
                }
            }
        }
    }

    fun retryLoadConfig() {
        val service = currentService ?: return
        val rev = latestRevision.incrementAndGet()
        commandChannel.trySend(ConfigCommand.Load(service, rev))
    }

    fun mutateConfig(transform: (FcmConfigState) -> FcmConfigState) {
        val current = _serviceState.value
        if (!current.xposedStatus.connected || !current.configLoaded) {
            return
        }
        val next = transform(current.config)
        val rev = latestRevision.incrementAndGet()
        _serviceState.update { it.copy(config = next, errorMessage = null) }
        commandChannel.trySend(ConfigCommand.Write(next, rev))
    }

    fun dismissError() {
        _serviceState.update { it.copy(errorMessage = null) }
    }
}
