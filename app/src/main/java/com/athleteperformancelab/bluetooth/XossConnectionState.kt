package com.athleteperformancelab.bluetooth

sealed class XossConnectionState {
    object Idle : XossConnectionState()
    object Scanning : XossConnectionState()
    object Connecting : XossConnectionState()
    object Connected : XossConnectionState()
    data class Disconnected(val reason: String) : XossConnectionState()
    data class Error(val message: String) : XossConnectionState()
}
