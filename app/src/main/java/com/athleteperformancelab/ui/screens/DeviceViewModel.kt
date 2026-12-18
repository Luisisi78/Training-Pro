package com.athleteperformancelab.ui.screens

import androidx.lifecycle.ViewModel
import com.athleteperformancelab.bluetooth.XossHeartRateManager
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class DeviceViewModel @Inject constructor(
    private val xoss: XossHeartRateManager
) : ViewModel() {
    val xossState = xoss.state
    val rrSupported = xoss.rrSupported

    fun scan() = xoss.startScan()
    fun disconnect() = xoss.disconnect()
}
