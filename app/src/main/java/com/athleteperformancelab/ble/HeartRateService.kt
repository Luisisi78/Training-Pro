package com.athleteperformancelab.ble

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.bluetooth.*
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Binder
import android.os.Build
import android.os.IBinder\nimport android.os.Handler\nimport android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.athleteperformancelab.data.AplDatabase
import com.athleteperformancelab.data.HeartRateSampleEntity
import kotlinx.coroutines.*
import java.util.UUID

class HeartRateService : Service() {
    companion object {
        const val ACTION_START = "apl.action.START"
        const val ACTION_STOP = "apl.action.STOP"
        const val EXTRA_ADDRESS = "device_address"
        const val EXTRA_SESSION_ID = "session_id"
        private const val CHANNEL_ID = "apl_training"
        private const val NOTIFICATION_ID = 41
        private val HR_SERVICE = UUID.fromString("0000180d-0000-1000-8000-00805f9b34fb")
        private val HR_MEASUREMENT = UUID.fromString("00002a37-0000-1000-8000-00805f9b34fb")
        private val CCCD = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
    }

    private val binder = LocalBinder()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var gatt: BluetoothGatt? = null
    private var sessionId: Long = -1
    private var targetAddress: String? = null\n    private var reconnectAttempts = 0\n    private val mainHandler = Handler(Looper.getMainLooper())\n    private val reconnectRunnable = Runnable { targetAddress?.let { if (sessionId > 0) connect(it) } }

    inner class LocalBinder : Binder() {
        fun service() = this@HeartRateService
    }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                sessionId = intent.getLongExtra(EXTRA_SESSION_ID, -1)
                val address = intent.getStringExtra(EXTRA_ADDRESS)
                targetAddress = address
                reconnectAttempts = 0
                startForeground(NOTIFICATION_ID, notification("Conectando banda cardíaca"))
                if (address != null) connect(address)
            }
            ACTION_STOP -> {
                sessionId = -1
                targetAddress = null
                mainHandler.removeCallbacks(reconnectRunnable)
                disconnect()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    private fun connect(address: String) {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT)
            != PackageManager.PERMISSION_GRANTED) return
        try {
            disconnect()
            val manager = getSystemService(BLUETOOTH_SERVICE) as BluetoothManager
            val device = manager.adapter.getRemoteDevice(address)
            gatt = if (Build.VERSION.SDK_INT >= 23) {
                device.connectGatt(this, false, callback, BluetoothDevice.TRANSPORT_LE)
            } else device.connectGatt(this, false, callback)
        } catch (_: Exception) { }
    }

    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS && newState == BluetoothProfile.STATE_CONNECTED) {
                if (Build.VERSION.SDK_INT >= 31 &&
                    ContextCompat.checkSelfPermission(this@HeartRateService, Manifest.permission.BLUETOOTH_CONNECT)
                    != PackageManager.PERMISSION_GRANTED) return
                g.discoverServices()
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED || status != BluetoothGatt.GATT_SUCCESS) {
                g.close()
                if (gatt === g) gatt = null
                scheduleReconnect("Conexión BLE interrumpida")
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) return
            val characteristic = g.getService(HR_SERVICE)?.getCharacteristic(HR_MEASUREMENT)
            if (characteristic == null) {
                updateNotification("La banda no expone Heart Rate Service")
                disconnect()
                return
            }
            try {
                g.setCharacteristicNotification(characteristic, true)
                val descriptor = characteristic.getDescriptor(CCCD) ?: return
                if (Build.VERSION.SDK_INT >= 33) {
                    g.writeDescriptor(descriptor, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
                } else {
                    @Suppress("DEPRECATION")
                    descriptor.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                    @Suppress("DEPRECATION")
                    g.writeDescriptor(descriptor)
                }
            } catch (_: SecurityException) { }
        }

        override fun onDescriptorWrite(
            g: BluetoothGatt,
            descriptor: BluetoothGattDescriptor,
            status: Int
        ) {
            if (status == BluetoothGatt.GATT_SUCCESS) {
                updateNotification("Banda conectada · capturando")
            } else {
                scheduleReconnect("No se pudo activar la notificación cardíaca")
            }
        }

        override fun onCharacteristicChanged(
            g: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray
        ) {
            if (characteristic.uuid == HR_MEASUREMENT) persist(value)
        }

        @Suppress("DEPRECATION")
        override fun onCharacteristicChanged(g: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
            if (characteristic.uuid == HR_MEASUREMENT) characteristic.value?.let { persist(it) }
        }
    }

    private fun persist(bytes: ByteArray) {
        val packet = HeartRatePacketDecoder.decode(bytes) ?: return
        val now = System.currentTimeMillis()
        val elapsed = android.os.SystemClock.elapsedRealtimeNanos()
        reconnectAttempts = 0
        scope.launch {
            if (sessionId > 0) {
                AplDatabase.get(this@HeartRateService).trainingDao().insertSample(
                    HeartRateSampleEntity(
                        sessionId = sessionId,
                        timestampEpochMs = now,
                        elapsedRealtimeNanos = elapsed,
                        heartRateBpm = packet.bpm,
                        rrMilliseconds = packet.rrMilliseconds.takeIf { it.isNotEmpty() }?.joinToString(",")
                    )
                )
            }
        }

    }

    private fun scheduleReconnect(reason: String) {
        if (sessionId <= 0 || targetAddress == null) return
        reconnectAttempts++
        val delayMs = (1000L * (1 shl reconnectAttempts.coerceAtMost(5))).coerceAtMost(30_000L)
        updateNotification("$reason · reintento ${reconnectAttempts.coerceAtMost(99)}")
        mainHandler.removeCallbacks(reconnectRunnable)
        mainHandler.postDelayed(reconnectRunnable, delayMs)
    }

    private fun updateNotification(text: String) {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIFICATION_ID, notification(text))
    }

    private fun notification(text: String): Notification {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL_ID, "Entrenamiento", NotificationManager.IMPORTANCE_LOW))
        }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle("Athlete Performance Lab")
            .setContentText(text)
            .setOngoing(true)
            .build()
    }

    private fun disconnect() {
        try { gatt?.disconnect(); gatt?.close() } catch (_: Exception) { }
        gatt = null
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(reconnectRunnable)
        disconnect()
        scope.cancel()
        super.onDestroy()
    }
}
