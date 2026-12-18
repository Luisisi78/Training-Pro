package com.athleteperformancelab.devices.huawei

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

sealed class HuaweiSyncState {
    object Unavailable : HuaweiSyncState()
    object Idle : HuaweiSyncState()
    object Authorizing : HuaweiSyncState()
    data class Authorized(val grantedTypes: List<String>) : HuaweiSyncState()
    data class Syncing(val progress: String) : HuaweiSyncState()
    data class Error(val message: String) : HuaweiSyncState()
}

interface HuaweiHealthRepository {
    val state: StateFlow<HuaweiSyncState>
    suspend fun requestAuthorization(): Result<List<String>>
    suspend fun syncHistory(daysBack: Int): Result<Int>
    fun availability(): HuaweiAvailability
}

class HuaweiHealthRepositoryImpl(
    private val context: Context
) : HuaweiHealthRepository {

    private val _state = MutableStateFlow<HuaweiSyncState>(HuaweiSyncState.Unavailable)
    override val state: StateFlow<HuaweiSyncState> = _state

    override fun availability(): HuaweiAvailability =
        HuaweiAvailabilityChecker.check(context)

    override suspend fun requestAuthorization(): Result<List<String>> {
        val avail = availability()
        if (avail.reason != null) {
            _state.value = HuaweiSyncState.Unavailable
            return Result.failure(IllegalStateException(avail.reason))
        }
        // La autorización real requiere integrar el SDK de HMS Health Kit
        // y registrar la app en el Developer Console de Huawei.
        // Mientras tanto, informamos explícitamente al usuario.
        val msg = "Huawei Health Kit requiere registro de app en Huawei Developer Console " +
            "y dependencia 'com.huawei.hms:health-kit'. Esta build no incluye el SDK. " +
            "Usa la importación FIT/CSV como alternativa."
        _state.value = HuaweiSyncState.Error(msg)
        return Result.failure(NotImplementedError(msg))
    }

    override suspend fun syncHistory(daysBack: Int): Result<Int> {
        _state.value = HuaweiSyncState.Error(
            "Sincronización Huawei no disponible en esta build. Usa importación FIT/CSV."
        )
        return Result.failure(NotImplementedError("Huawei Health Kit SDK no integrado"))
    }
}
