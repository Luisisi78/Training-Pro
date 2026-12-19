package com.athleteperformancelab.ble

import android.Manifest
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

class HuaweiException(message: String) : Exception(message)

/** Identidades persistidas por MAC para autenticar contra el reloj. */
data class HuaweiIdentity(
    val mac: String,
    val authKey: ByteArray,
    val fakeAndroidId: String,
    val fakeMac: String,
    val clientSerial: String,
    val firstConnection: Boolean
) {
    override fun equals(other: Any?): Boolean =
        other is HuaweiIdentity && mac == other.mac && authKey.contentEquals(other.authKey)
    override fun hashCode(): Int = 31 * mac.hashCode() + authKey.contentHashCode()
}

/**
 * Cliente BLE local del Huawei Watch Fit (clean-room): conexión GATT propia a
 * la MAC elegida, suscripción FE02 antes de escribir FE01, cola secuencial de
 * una operación, request/response por svc/cmd con timeout, máquina de
 * autenticación completa (HiChain / HiChainLite / normal) y descarga de
 * FitnessData + Workout descifrando los paquetes con la clave de sesión.
 *
 * Sin bonding BLE. Las identidades se guardan en SharedPreferences por MAC;
 * la clave de sesión solo vive en memoria durante la sincronización.
 */
class HuaweiClient(
    private val context: Context,
    private val onLog: (String) -> Unit
) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val random = SecureRandom()
    private val busy = AtomicBoolean(false)

    // Estado de la sesión GATT en curso (una sola operación cada vez).
    @Volatile private var gatt: BluetoothGatt? = null
    @Volatile private var writeChar: BluetoothGattCharacteristic? = null
    @Volatile private var negotiatedMtu: Int = 23
    @Volatile private var disconnected: Boolean = false
    private val reassembler = HuaweiReassembler()
    @Volatile private var pendingResponse: CompletableDeferred<List<HuaweiTlv>>? = null
    @Volatile private var pendingService: Int = -1
    @Volatile private var pendingCommand: Int = -1
    @Volatile private var pendingWrite: CompletableDeferred<Int>? = null
    @Volatile private var connectDeferred: CompletableDeferred<Unit>? = null
    @Volatile private var servicesDeferred: CompletableDeferred<Unit>? = null
    @Volatile private var mtuDeferred: CompletableDeferred<Int>? = null
    @Volatile private var descriptorDeferred: CompletableDeferred<Int>? = null

    // Estado criptográfico de la sesión (solo memoria).
    @Volatile private var secretKey: ByteArray? = null
    @Volatile private var gcmPackets: Boolean = false
    @Volatile private var ivGenerator: HuaweiIvGenerator? = null
    @Volatile private var sliceSize: Int = HuaweiFrames.DEFAULT_SLICE_SIZE

    private fun log(message: String) {
        try { onLog(message) } catch (_: Exception) { }
    }

    // ------------------------------------------------------------ identidad

    private fun keyPrefix(mac: String): String = mac.replace(":", "").uppercase(Locale.US) + "_"

    fun identity(mac: String): HuaweiIdentity {
        val prefix = keyPrefix(mac)
        val editor = prefs.edit()
        var authKey = prefs.getString(prefix + "authkey", null)
            ?.let { runCatching { it.hexToBytes() }.getOrNull() }
            ?.takeIf { it.size in 16..64 }
        if (authKey == null) {
            authKey = ByteArray(16).also { random.nextBytes(it) }
            editor.putString(prefix + "authkey", authKey.toHexLower())
        }
        var fakeAndroidId = prefs.getString(prefix + "fake_android_id", null)
            ?.takeIf { it.length == 32 && it.all { c -> c.isDigit() || c in 'a'..'f' } }
        if (fakeAndroidId == null) {
            fakeAndroidId = ByteArray(16).also { random.nextBytes(it) }.toHexLower()
            editor.putString(prefix + "fake_android_id", fakeAndroidId)
        }
        var fakeMac = prefs.getString(prefix + "fake_mac", null)
            ?.takeIf { MAC_REGEX.matches(it) }
        if (fakeMac == null) {
            val tail = ByteArray(3).also { random.nextBytes(it) }
            fakeMac = "FF:FF:FF:" + tail.joinToString(":") { "%02X".format(it.toInt() and 0xFF) }
            editor.putString(prefix + "fake_mac", fakeMac)
        }
        editor.apply()
        return HuaweiIdentity(
            mac = mac,
            authKey = authKey,
            fakeAndroidId = fakeAndroidId,
            fakeMac = fakeMac,
            clientSerial = fakeMac.replace(":", "").takeLast(6),
            firstConnection = prefs.getBoolean(prefix + "first_connection", true)
        )
    }

    private fun saveAuthKey(mac: String, authKey: ByteArray) {
        prefs.edit().putString(keyPrefix(mac) + "authkey", authKey.toHexLower()).apply()
    }

    private fun setFirstConnection(mac: String, value: Boolean) {
        prefs.edit().putBoolean(keyPrefix(mac) + "first_connection", value).apply()
    }

    /** Botón re-emparejar: la próxima sincronización repetirá la primera conexión. */
    fun resetFirstConnection(mac: String) = setFirstConnection(mac, true)

    fun accountId(): String = prefs.getString("account_id", "") ?: ""

    fun saveAccountId(accountId: String) {
        prefs.edit().putString("account_id", accountId.trim()).apply()
    }

    fun lastSummary(): String? = prefs.getString("last_summary", null)

    private fun saveSummary(summary: String) {
        prefs.edit()
            .putString("last_summary", summary)
            .putLong("last_summary_at", System.currentTimeMillis())
            .apply()
        try {
            val dir = File(appContext.filesDir, "huawei").apply { mkdirs() }
            File(dir, "last-summary.txt").writeText(summary)
        } catch (e: Exception) {
            log("No se pudo guardar el resumen en archivo: ${e.message}")
        }
    }

    // ------------------------------------------------------------- conexión

    /**
     * Conecta, autentica y sincroniza. Devuelve el resumen en texto (también
     * guardado en SharedPreferences y files/huawei/last-summary.txt).
     * Lanza [HuaweiException] con mensaje claro en español si algo falla.
     */
    suspend fun sync(mac: String, accountId: String?, forceFirstConnection: Boolean): String {
        if (!busy.compareAndSet(false, true)) {
            throw HuaweiException("Ya hay una sincronización Huawei en curso; espera a que termine.")
        }
        try {
            return withContext(Dispatchers.IO) { syncInternal(mac, accountId, forceFirstConnection) }
        } finally {
            cleanup()
            busy.set(false)
        }
    }

    private suspend fun syncInternal(mac: String, accountId: String?, forceFirstConnection: Boolean): String {
        if (!MAC_REGEX.matches(mac)) throw HuaweiException("MAC no válida: $mac")
        if (Build.VERSION.SDK_INT >= 31 &&
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.BLUETOOTH_CONNECT) !=
            PackageManager.PERMISSION_GRANTED
        ) throw HuaweiException("Falta el permiso BLUETOOTH_CONNECT; concédelo e inténtalo de nuevo.")

        var identity = identity(mac)
        if (forceFirstConnection && !identity.firstConnection) {
            setFirstConnection(mac, true)
            identity = identity.copy(firstConnection = true)
            log("Re-emparejar activado: se repetirá la primera conexión (confirma en el reloj si lo pide).")
        }
        log("Conectando con $mac (primera conexión: ${if (identity.firstConnection) "sí" else "no"})…")
        connect(mac)

        // LinkParams 01/01 sin cifrar.
        val linkTlvs = request(0x01, 0x01,
            encodeTlvEmpty(0x01) + encodeTlvEmpty(0x02) + encodeTlvEmpty(0x03) + encodeTlvEmpty(0x04),
            encrypted = false)
        val link = parseLinkParams(linkTlvs)
            ?: throw HuaweiException("Respuesta LinkParams incompleta (falta tag 05 con authVersion/nonce).")
        sliceSize = link.sliceSize
        gcmPackets = link.encryptMethod == 1 || link.deviceSupportType == 4
        log("LinkParams: authVersion=${link.authVersion}, sliceSize=${link.sliceSize}, " +
            "deviceSupportType=${link.deviceSupportType}, authAlgo=${link.authAlgo}, " +
            "bondState=${link.bondState}, encryptMethod=${link.encryptMethod}, MTU=$negotiatedMtu.")
        if (effectiveSliceSize() < sliceSize) {
            log("MTU pequeña: fragmentos limitados a ${effectiveSliceSize()} bytes.")
        }

        // SecurityNegotiation 01/33 si el tipo de soporte es 1..4.
        var authMode = 2
        var authType: Int? = null
        val supportType = link.deviceSupportType
        if (supportType != null && supportType in 1..4) {
            authMode = if (supportType == 4) 4 else 2
            var req = encodeTlvByte(0x01, authMode) + encodeTlvByte(0x02, 1) +
                encodeTlvAscii(0x05, identity.fakeAndroidId) +
                encodeTlvByte(0x03, 1) + encodeTlvByte(0x04, 0)
            if (authMode == 4) {
                req += encodeTlvEmpty(0x06) + encodeTlvAscii(0x07, Build.MODEL ?: "Android")
            }
            if (link.encryptMethod == 1) req += encodeTlvByte(0x0D, 1)
            val resp = request(0x01, 0x33, req, encrypted = false)
            authType = parseAuthType(resp)
            log("SecurityNegotiation: authMode=$authMode, authType=$authType (0x${authType.toString(16)}).")
        } else {
            log("deviceSupportType=$supportType fuera de 1..4: ruta normal sin SecurityNegotiation.")
        }

        val path = decideAuthPath(supportType, authType)
        log("Ruta de autenticación: $path.")
        when (path) {
            HuaweiAuthPath.HICHAIN -> secretKey = hiChainAuth(identity, link)
            HuaweiAuthPath.HICHAIN_LITE -> liteOrNormalAuth(true, identity, link, authMode)
            HuaweiAuthPath.NORMAL -> liteOrNormalAuth(false, identity, link, authMode)
        }
        setFirstConnection(mac, false)
        log("Autenticado. Descargando datos cifrados…")

        // Cuenta Huawei opcional post-auth (solo si el usuario la introdujo).
        val account = accountId?.trim().orEmpty()
        if (account.isNotEmpty()) {
            saveAccountId(account)
            try {
                request(0x1A, 0x01, encodeTlvAscii(0x01, account), encrypted = true,
                    timeoutMs = 5_000, tolerateTimeout = true)
                request(0x1A, 0x05, encodeTlvAscii(0x01, account) + encodeTlvByte(0x03, 1),
                    encrypted = true, timeoutMs = 5_000, tolerateTimeout = true)
                log("ID de cuenta Huawei enviado (1A/01 y 1A/05).")
            } catch (e: Exception) {
                log("Aviso: no se pudo enviar el ID de cuenta (${e.message}); sigo con los datos.")
            }
        }

        val summary = collectData(mac, path, link)
        saveSummary(summary)
        log("Sincronización terminada.")
        return summary
    }

    private fun effectiveSliceSize(): Int =
        minOf(sliceSize, maxOf(20, negotiatedMtu - 3))

    private suspend fun connect(mac: String) {
        val manager = appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            ?: throw HuaweiException("Bluetooth no disponible en este teléfono.")
        val adapter = manager.adapter
        if (adapter == null || !adapter.isEnabled) {
            throw HuaweiException("Bluetooth apagado; actívalo y reintenta.")
        }
        val device = try {
            adapter.getRemoteDevice(mac)
        } catch (e: Exception) {
            throw HuaweiException("No se pudo obtener el dispositivo $mac: ${e.message}")
        }
        disconnected = false
        reassembler.reset()
        val connected = CompletableDeferred<Unit>()
        connectDeferred = connected
        val g = try {
            device.connectGatt(appContext, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
        } catch (e: SecurityException) {
            throw HuaweiException("Sin permiso Bluetooth para conectar: ${e.message}")
        }
        gatt = g ?: throw HuaweiException("Android no pudo iniciar la conexión GATT.")
        if (withTimeoutOrNull(20_000) { connected.await() } == null) {
            throw HuaweiException(
                "No se pudo conectar con el reloj en 20 s. Acércalo, despierta su pantalla, " +
                    "detén el sniffing si está activo y cierra Huawei Health si retiene la conexión."
            )
        }
        log("Conectado. Descubriendo servicios…")
        val discovered = CompletableDeferred<Unit>()
        servicesDeferred = discovered
        if (!g.discoverServices()) throw HuaweiException("Android rechazó descubrir servicios GATT.")
        if (withTimeoutOrNull(15_000) { discovered.await() } == null) {
            throw HuaweiException("Timeout descubriendo servicios GATT.")
        }
        val service = g.getService(SERVICE_UUID)
            ?: throw HuaweiException("El dispositivo no expone el servicio Huawei FE86; ¿es el Watch Fit?")
        val fe01 = service.getCharacteristic(WRITE_UUID)
            ?: throw HuaweiException("Falta la característica de escritura FE01.")
        val fe02 = service.getCharacteristic(NOTIFY_UUID)
            ?: throw HuaweiException("Falta la característica de notificación FE02.")
        writeChar = fe01

        // MTU amplia para que quepan los fragmentos sliceSize.
        val mtuWait = CompletableDeferred<Int>()
        mtuDeferred = mtuWait
        if (g.requestMtu(517)) {
            withTimeoutOrNull(5_000) { mtuWait.await() }
        }
        log("MTU negociada: $negotiatedMtu.")

        // Suscribir FE02 antes de escribir FE01.
        if (!g.setCharacteristicNotification(fe02, true)) {
            throw HuaweiException("No se pudo activar la notificación local de FE02.")
        }
        val cccd = fe02.getDescriptor(CCCD_UUID)
            ?: throw HuaweiException("FE02 sin descriptor CCCD (0x2902).")
        val descriptorWait = CompletableDeferred<Int>()
        descriptorDeferred = descriptorWait
        val writeStatus = writeDescriptor(g, cccd, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
        if (writeStatus != BluetoothGatt.GATT_SUCCESS) {
            throw HuaweiException("Android rechazó suscribir FE02 (estado $writeStatus).")
        }
        val descriptorResult = withTimeoutOrNull(10_000) { descriptorWait.await() }
            ?: throw HuaweiException("Timeout suscribiendo FE02.")
        if (descriptorResult != BluetoothGatt.GATT_SUCCESS) {
            throw HuaweiException("Suscripción FE02 falló (estado GATT $descriptorResult).")
        }
        log("Suscrito a FE02; listo para escribir en FE01.")
    }

    @Suppress("DEPRECATION")
    private fun writeDescriptor(g: BluetoothGatt, descriptor: BluetoothGattDescriptor, value: ByteArray): Int {
        return if (Build.VERSION.SDK_INT >= 33) {
            g.writeDescriptor(descriptor, value)
        } else {
            descriptor.value = value
            if (g.writeDescriptor(descriptor)) BluetoothGatt.GATT_SUCCESS else -1
        }
    }

    private fun cleanup() {
        pendingResponse = null
        pendingWrite = null
        secretKey = null
        ivGenerator = null
        try { gatt?.disconnect() } catch (_: Exception) { }
        try { gatt?.close() } catch (_: Exception) { }
        gatt = null
        writeChar = null
    }

    // ------------------------------------------------------- GATT callbacks

    private val gattCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            when (newState) {
                BluetoothProfile.STATE_CONNECTED -> connectDeferred?.complete(Unit)
                BluetoothProfile.STATE_DISCONNECTED -> {
                    disconnected = true
                    val error = HuaweiException(
                        "Conexión BLE perdida (estado GATT $status). Si Huawei Health estaba " +
                            "conectado, puede haber recuperado el reloj; cierra Health y reintenta."
                    )
                    connectDeferred?.completeExceptionally(error)
                    servicesDeferred?.completeExceptionally(error)
                    pendingResponse?.completeExceptionally(error)
                    pendingWrite?.completeExceptionally(error)
                    descriptorDeferred?.completeExceptionally(error)
                }
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS) servicesDeferred?.complete(Unit)
            else servicesDeferred?.completeExceptionally(
                HuaweiException("Descubrimiento de servicios falló (estado GATT $status).")
            )
        }

        override fun onMtuChanged(g: BluetoothGatt, mtu: Int, status: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS) negotiatedMtu = mtu
            mtuDeferred?.complete(negotiatedMtu)
        }

        override fun onDescriptorWrite(g: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
            descriptorDeferred?.complete(status)
        }

        override fun onCharacteristicWrite(g: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) {
            pendingWrite?.complete(status)
        }

        override fun onCharacteristicChanged(
            g: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray
        ) {
            handleNotification(value.copyOf())
        }

        @Deprecated("Deprecated in Java")
        override fun onCharacteristicChanged(g: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
            @Suppress("DEPRECATION")
            characteristic.value?.copyOf()?.let { handleNotification(it) }
        }
    }

    private fun handleNotification(bytes: ByteArray) {
        val frame = reassembler.feed(bytes)
        if (frame.slice == 1 || frame.slice == 2) {
            log("RX fragmento slice=${frame.slice} (${bytes.size}B), reensamblando…")
            return
        }
        if (frame.error != null) {
            log("RX trama no válida: ${frame.error}")
            return
        }
        val svc = frame.serviceId ?: -1
        val cmd = frame.commandId ?: -1
        var tlvs = frame.tlvs
        if (frame.encrypted) {
            val key = secretKey
            if (key == null) {
                log("RX %02X/%02X cifrado sin clave de sesión; ignorado.".format(svc, cmd))
                return
            }
            try {
                val plain = HuaweiCrypto.decryptPacketTlvs(tlvs, key, gcmPackets)
                    ?: throw HuaweiException("bloque 7C/7D/7E incompleto")
                tlvs = HuaweiPacketDecoder.parseTlvs(plain)
                    ?: throw HuaweiException("TLV descifrado no parseable")
            } catch (e: Exception) {
                log("RX %02X/%02X no se pudo descifrar: ${e.message}".format(svc, cmd))
                if (svc == pendingService && cmd == pendingCommand) {
                    pendingResponse?.completeExceptionally(
                        HuaweiException(
                            "No se pudo descifrar la respuesta %02X/%02X (${e.message}). " +
                                "La clave de sesión puede no ser la que espera el reloj: posible " +
                                "vínculo con Huawei Health. No desvincules sin sincronizar Health " +
                                "antes; prueba con tu ID de cuenta Huawei o re-empareja.".format(svc, cmd)
                        )
                    )
                }
                return
            }
        }
        log("RX %02X/%02X tags=[%s]".format(svc, cmd,
            tlvs.joinToString(",") { "%02X:%dB".format(it.tag, it.value.size) }))
        val pending = pendingResponse
        if (pending != null && svc == pendingService && cmd == pendingCommand) {
            pendingResponse = null
            pending.complete(tlvs)
        } else {
            log("RX %02X/%02X sin petición pendiente; ignorado.".format(svc, cmd))
        }
    }

    // ---------------------------------------------------- request / response

    /**
     * Una operación cada vez: registra la espera por svc/cmd, escribe los
     * fragmentos en FE01 aguardando cada ack y espera la respuesta.
     * Devuelve lista vacía solo si [tolerateTimeout] y vence el timeout.
     */
    private suspend fun request(
        serviceId: Int,
        commandId: Int,
        tlvBytes: ByteArray,
        encrypted: Boolean,
        timeoutMs: Long = 10_000,
        tolerateTimeout: Boolean = false
    ): List<HuaweiTlv> {
        if (disconnected) throw HuaweiException("Conexión BLE perdida antes de enviar %02X/%02X.".format(serviceId, commandId))
        val payload = if (encrypted) {
            val key = secretKey ?: throw HuaweiException("Petición cifrada sin clave de sesión.")
            val ivGen = ivGenerator ?: throw HuaweiException("Petición cifrada sin generador de IV.")
            HuaweiCrypto.encryptPacketTlvs(tlvBytes, key, ivGen.next(), gcmPackets)
        } else tlvBytes
        val frames = HuaweiFrames.encode(serviceId, commandId, payload, effectiveSliceSize())
        val deferred = CompletableDeferred<List<HuaweiTlv>>()
        pendingService = serviceId
        pendingCommand = commandId
        pendingResponse = deferred
        try {
            log("TX %02X/%02X %s (%d fragmento(s))".format(
                serviceId, commandId, if (encrypted) "cifrado" else "en claro", frames.size))
            for (frame in frames) writeFrame(frame)
            val result = withTimeoutOrNull(timeoutMs) { deferred.await() }
            if (result == null) {
                if (tolerateTimeout) {
                    log("Sin respuesta a %02X/%02X en ${timeoutMs} ms; continúo.".format(serviceId, commandId))
                    return emptyList()
                }
                throw HuaweiException(
                    "Timeout esperando respuesta %02X/%02X (${timeoutMs / 1000} s). ".format(serviceId, commandId) +
                        if (serviceId == 0x01 && commandId == 0x28)
                            "Si el reloj pide confirmar el emparejamiento, acepta en su pantalla y reintenta."
                        else "Acércate al reloj y reintenta; si persiste, posible vínculo con Huawei Health."
                )
            }
            return result
        } finally {
            if (pendingResponse === deferred) pendingResponse = null
        }
    }

    @Suppress("DEPRECATION")
    private suspend fun writeFrame(frame: ByteArray) {
        val g = gatt ?: throw HuaweiException("Sin conexión GATT al escribir.")
        val characteristic = writeChar ?: throw HuaweiException("Sin característica FE01 al escribir.")
        val writeType = if (characteristic.properties and BluetoothGattCharacteristic.PROPERTY_WRITE != 0) {
            BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        } else {
            BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
        }
        val ack = CompletableDeferred<Int>()
        pendingWrite = ack
        try {
            val status = if (Build.VERSION.SDK_INT >= 33) {
                g.writeCharacteristic(characteristic, frame, writeType)
            } else {
                characteristic.value = frame
                characteristic.writeType = writeType
                if (g.writeCharacteristic(characteristic)) BluetoothGatt.GATT_SUCCESS else -1
            }
            if (status != BluetoothGatt.GATT_SUCCESS) {
                throw HuaweiException("Android rechazó escribir en FE01 (estado $status).")
            }
            val result = withTimeoutOrNull(5_000) { ack.await() }
            if (result == null) {
                if (writeType == BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE) return
                throw HuaweiException("Timeout esperando confirmación de escritura FE01.")
            }
            if (result != BluetoothGatt.GATT_SUCCESS) {
                throw HuaweiException("Escritura FE01 falló (estado GATT $result).")
            }
        } finally {
            if (pendingWrite === ack) pendingWrite = null
        }
    }

    // --------------------------------------------------------- autenticación

    private fun authRejected(detail: String): HuaweiException = HuaweiException(
        "El reloj rechazó la autenticación ($detail). Posible vínculo con Huawei Health: " +
            "no desvincules el reloj sin sincronizar Huawei Health antes (perderías datos sin subir); " +
            "prueba introduciendo tu ID de cuenta Huawei, o marca re-emparejar asumiendo que puede " +
            "romper el vínculo con Health."
    )

    /** PinCode 01/2C sin cifrar. Devuelve el PIN descifrado (sin loguearlo). */
    private suspend fun requestPinCode(link: HuaweiLinkParams): ByteArray {
        val resp = request(0x01, 0x2C, encodeTlvEmpty(0x01), encrypted = false)
        val ciphertext = resp.tag(0x01)?.value
            ?: throw authRejected("PinCode sin ciphertext")
        val iv = resp.tag(0x02)?.value
            ?: throw authRejected("PinCode sin IV")
        val pin = try {
            HuaweiCrypto.decryptPin(ciphertext, iv, link.authVersion, link.encryptMethod)
        } catch (e: Exception) {
            throw authRejected("PIN no descifrable: ${e.message}")
        }
        log("PIN recibido y descifrado (${pin.size} bytes).")
        return pin.dropLastWhile { it == 0.toByte() }.toByteArray()
    }

    /** HiChainLite y ruta normal: secretKey = authkey, Auth 01/13 + BondParams + Bond. */
    private suspend fun liteOrNormalAuth(
        lite: Boolean,
        identity: HuaweiIdentity,
        link: HuaweiLinkParams,
        authMode: Int
    ) {
        val pin = if (lite && link.authVersion != 2) requestPinCode(link) else null
        if (identity.authKey.size != 16) {
            throw authRejected("la authkey guardada mide ${identity.authKey.size} bytes y esta ruta espera 16")
        }
        val secret = identity.authKey
        val clientNonce = ByteArray(16).also { random.nextBytes(it) }
        val digest = HuaweiCrypto.authDigest(
            lite, link.authVersion, link.authAlgo, secret, pin,
            link.serverNonce, clientNonce, HuaweiCrypto.challengeMessage(link.authVersion)
        )
        val challenge = digest.copyOfRange(0, 32)
        val firstKey = digest.copyOfRange(32, 48)
        var req = encodeTlv(0x01, challenge) +
            encodeTlv(0x02, byteArrayOf((link.authVersion ushr 8).toByte(), link.authVersion.toByte()) + clientNonce)
        if (authMode == 2) req += encodeTlvByte(0x03, link.authAlgo)
        val resp = request(0x01, 0x13, req, encrypted = false)
        val expected = HuaweiCrypto.authDigest(
            lite, link.authVersion, link.authAlgo, secret, pin,
            link.serverNonce, clientNonce, HuaweiCrypto.responseMessage()
        ).copyOfRange(0, 32)
        val received = resp.tag(0x01)?.value
            ?: throw authRejected("Auth 01/13 sin respuesta")
        if (!received.contentEquals(expected)) {
            throw authRejected("la respuesta del reloj no coincide con el digest esperado")
        }
        log("Auth 01/13 verificado (${if (lite) "HiChainLite" else "normal"}).")

        // BondParams 01/0F: semilla del contador IV en tag 09.
        val bondParamsReq = encodeTlvEmpty(0x01) +
            encodeTlvAscii(0x03, identity.clientSerial) +
            encodeTlvByte(0x04, 2) +
            encodeTlvEmpty(0x05) +
            encodeTlvAscii(0x07, identity.fakeMac) +
            encodeTlvEmpty(0x09)
        val bondParams = request(0x01, 0x0F, bondParamsReq, encrypted = false)
        val seed = bondParams.intValue(0x09) ?: 0L
        val ivGen = HuaweiIvGenerator(link.deviceSupportType, seed, random)
        log("BondParams: contador IV semilla=$seed.")

        // Bond 01/0E: secretKey cifrada con la clave de bonding.
        val iv = ivGen.next()
        val bondingKey = if (lite) firstKey
            else HuaweiCrypto.bondingKeyFromMac(identity.mac, link.authVersion)
        // AES-encrypt(secretKey) con clave de bonding e IV.
        val encryptedKey = HuaweiCrypto.aesEncrypt(
            bondingKey, iv, secret, gcm = link.encryptMethod == 1
        )
        val bondReq = encodeTlvEmpty(0x01) +
            encodeTlvByte(0x03, 0) +
            encodeTlvAscii(0x05, identity.clientSerial) +
            encodeTlv(0x06, encryptedKey) +
            encodeTlv(0x07, iv)
        // Sin parseo de respuesta: autenticado (se tolera que no responda).
        request(0x01, 0x0E, bondReq, encrypted = false, timeoutMs = 5_000, tolerateTimeout = true)
        secretKey = secret
        ivGenerator = ivGen
        log("Bond enviado; clave de sesión lista.")
    }

    /** HiChain completo: op1 auth solo en primera conexión, op2 bind siempre. */
    private suspend fun hiChainAuth(identity: HuaweiIdentity, link: HuaweiLinkParams): ByteArray {
        var authKey = identity.authKey
        if (identity.firstConnection) {
            log("Primera conexión HiChain: pediré PIN y el reloj puede pedir confirmación (30 s).")
            val pin = requestPinCode(link)
            val pinKey = HuaweiCrypto.sha256(pin.toHexLower().toByteArray(Charsets.US_ASCII))
            val authToken = hiChainOperation(HuaweiHiChain.OP_AUTH, pinKey, identity)
            saveAuthKey(identity.mac, authToken)
            authKey = authToken
            log("authToken HiChain guardado como authkey (${authToken.size} bytes).")
        } else {
            log("HiChain bind con la authkey guardada (sin op1).")
        }
        val sessionSecret = hiChainOperation(HuaweiHiChain.OP_BIND, authKey, identity)
        ivGenerator = HuaweiIvGenerator(link.deviceSupportType, 0L, random)
        log("HiChain bind completado; clave de sesión de ${sessionSecret.size} bytes en memoria.")
        return sessionSecret
    }

    /**
     * Una operación HiChain (auth o bind) en 4 pasos; devuelve el authToken
     * (op1) o la clave de sesión de paquetes (op2, solo memoria).
     */
    private suspend fun hiChainOperation(
        operation: Int,
        pskKey: ByteArray,
        identity: HuaweiIdentity
    ): ByteArray {
        val timeoutMs = if (operation == HuaweiHiChain.OP_AUTH) 30_000L else 10_000L
        val randSelf = ByteArray(16).also { random.nextBytes(it) }
        val seed = ByteArray(32).also { random.nextBytes(it) }
        val authIdSelf = identity.fakeAndroidId.toByteArray(Charsets.US_ASCII)

        suspend fun sendStep(baseMessage: Int, fields: List<Pair<String, String>>): List<HuaweiTlv> {
            val requestIdMs = System.currentTimeMillis()
            val json = HuaweiHiChain.envelope(operation, baseMessage, requestIdMs, identity.fakeAndroidId, fields)
            val tlv = encodeTlvAscii(0x01, json) +
                encodeTlvByte(0x02, operation) +
                encodeTlvInt(0x03, requestIdMs, 8)
            return request(0x01, 0x28, tlv, encrypted = false, timeoutMs = timeoutMs)
        }

        fun jsonOf(tlvs: List<HuaweiTlv>, step: Int): String {
            val type = tlvs.intValue(0x04)?.toInt()
            val raw = tlvs.tag(0x01)?.value
                ?: throw authRejected("HiChain paso $step sin tag 01")
            if (type != null && type != 0) {
                throw authRejected("HiChain paso $step con tipo $type inesperado")
            }
            val json = raw.toString(Charsets.UTF_8)
            val error = HuaweiHiChain.errorCode(json)
            if (error != 0L) throw authRejected("HiChain paso $step errorCode=$error")
            return json
        }

        fun hexField(json: String, key: String, step: Int): ByteArray {
            val value = HuaweiHiChain.stringField(json, key)
                ?: throw authRejected("HiChain paso $step sin campo $key")
            return try {
                value.hexToBytes()
            } catch (e: Exception) {
                throw authRejected("HiChain paso $step campo $key no es hex válido")
            }
        }

        // Paso 1.
        val step1Fields = mutableListOf(
            "isoSalt" to HuaweiHiChain.jsonString(randSelf.toHexLower()),
            "peerAuthId" to HuaweiHiChain.jsonString(authIdSelf.toHexLower()),
            "operationCode" to operation.toString(),
            "seed" to HuaweiHiChain.jsonString(seed.toHexLower()),
            "peerUserType" to "0"
        )
        if (operation == HuaweiHiChain.OP_BIND) {
            step1Fields += "pkgName" to HuaweiHiChain.jsonString("com.huawei.devicegroupmanage")
            step1Fields += "serviceType" to HuaweiHiChain.jsonString(HuaweiHiChain.GROUP_ID)
            step1Fields += "keyLength" to "32"
        }
        val step1Json = jsonOf(sendStep(1, step1Fields), 1)
        val randPeer = hexField(step1Json, "isoSalt", 1)
        val peerAuthIdHex = HuaweiHiChain.stringField(step1Json, "peerAuthId")
            ?: throw authRejected("HiChain paso 1 sin peerAuthId")
        val authIdPeer = try {
            peerAuthIdHex.hexToBytes()
        } catch (e: Exception) {
            throw authRejected("HiChain paso 1 peerAuthId no es hex válido")
        }
        val token = hexField(step1Json, "token", 1)
        val psk = HuaweiCrypto.hmacSha256(pskKey, seed)
        val expectedToken = HuaweiCrypto.hmacSha256(psk, randPeer + randSelf + authIdSelf + authIdPeer)
        if (!token.contentEquals(expectedToken)) {
            throw authRejected("HiChain token del reloj no verifica")
        }
        log("HiChain op$operation paso 1 verificado.")

        // Paso 2.
        val token2 = HuaweiCrypto.hmacSha256(psk, randSelf + randPeer + authIdPeer + authIdSelf)
        val step2Json = jsonOf(
            sendStep(2, listOf(
                "peerAuthId" to HuaweiHiChain.jsonString(authIdSelf.toHexLower()),
                "token" to HuaweiHiChain.jsonString(token2.toHexLower())
            )), 2
        )
        val returnCodeMac = hexField(step2Json, "returnCodeMac", 2)
        val expectedMac = HuaweiCrypto.hmacSha256(psk, ByteArray(4))
        if (!returnCodeMac.contentEquals(expectedMac)) {
            throw authRejected("HiChain returnCodeMac no verifica")
        }
        val sessionKey = HuaweiCrypto.hkdfSha256(
            psk, randSelf + randPeer,
            "hichain_iso_session_key".toByteArray(Charsets.US_ASCII), 32
        )
        log("HiChain op$operation paso 2 verificado; clave de sesión HiChain derivada.")

        // Paso 3 (solo op1): intercambio del authToken.
        var authToken: ByteArray? = null
        if (operation == HuaweiHiChain.OP_AUTH) {
            val challenge = ByteArray(16).also { random.nextBytes(it) }
            val nonce = ByteArray(12).also { random.nextBytes(it) }
            val encData = HuaweiCrypto.aesEncrypt(
                sessionKey, nonce, challenge, gcm = true,
                aad = "hichain_iso_exchange".toByteArray(Charsets.US_ASCII)
            )
            val step3Json = jsonOf(
                sendStep(3, listOf(
                    "nonce" to HuaweiHiChain.jsonString(nonce.toHexLower()),
                    "encData" to HuaweiHiChain.jsonString(encData.toHexLower())
                )), 3
            )
            val respNonce = hexField(step3Json, "nonce", 3)
            val encAuthToken = hexField(step3Json, "encAuthToken", 3)
            authToken = try {
                HuaweiCrypto.aesDecrypt(sessionKey, respNonce, encAuthToken, gcm = true, aad = challenge)
            } catch (e: Exception) {
                throw authRejected("HiChain authToken no descifrable: ${e.message}")
            }
            log("HiChain paso 3: authToken recibido.")
        }

        // Paso 4: resultado cifrado; respuesta tipo != 0.
        val nonce4 = ByteArray(12).also { random.nextBytes(it) }
        val encResult = HuaweiCrypto.aesEncrypt(
            sessionKey, nonce4, ByteArray(4), gcm = true,
            aad = "hichain_iso_result".toByteArray(Charsets.US_ASCII)
        )
        val step4BaseMessage = if (operation == HuaweiHiChain.OP_AUTH) 4 else 3
        val step4Resp = sendStep(step4BaseMessage, listOf(
            "nonce" to HuaweiHiChain.jsonString(nonce4.toHexLower()),
            "encResult" to HuaweiHiChain.jsonString(encResult.toHexLower()),
            "operationCode" to operation.toString()
        ))
        val step4Type = step4Resp.intValue(0x04)?.toInt()
        if (step4Type == 0) {
            val json = step4Resp.tag(0x01)?.value?.toString(Charsets.UTF_8).orEmpty()
            val error = HuaweiHiChain.errorCode(json)
            if (error != 0L) throw authRejected("HiChain paso 4 errorCode=$error")
            log("HiChain op$operation paso 4 respondió tipo 0 sin error; continúo.")
        } else {
            log("HiChain op$operation paso 4 confirmado (tipo $step4Type).")
        }

        return if (operation == HuaweiHiChain.OP_AUTH) {
            authToken ?: throw authRejected("HiChain sin authToken tras el paso 3")
        } else {
            HuaweiCrypto.hkdfSha256(
                sessionKey, randSelf + randPeer,
                "hichain_return_key".toByteArray(Charsets.US_ASCII), 32
            )
        }
    }

    // -------------------------------------------------------------- datos

    private suspend fun collectData(mac: String, path: HuaweiAuthPath, link: HuaweiLinkParams): String {
        val nowSec = System.currentTimeMillis() / 1000
        val lines = mutableListOf<String>()
        lines += "Huawei Watch Fit $mac · sincronización local ${formatDateTime(nowSec)}"
        lines += "Autenticación: $path (authVersion=${link.authVersion}, " +
            "deviceSupportType=${link.deviceSupportType}, encryptMethod=${link.encryptMethod})"

        // Fitness totales 07/03.
        try {
            val totals = parseFitnessTotals(
                request(0x07, 0x03, encodeTlvEmpty(0x01), encrypted = true)
            )
            lines += "Fitness totales: ${totals.steps} pasos · ${totals.kcal} kcal · ${totals.distanceMeters} m"
            log(lines.last())
        } catch (e: Exception) {
            lines += "Fitness totales: no se pudo leer (${e.message})"
            log(lines.last())
        }

        // Fitness muestras 7 días: conteo 07/0A + páginas 07/0B.
        try {
            val start = nowSec - 7L * 24 * 3600
            val countResp = request(0x07, 0x0A,
                encodeTlvContainer(0x81, ByteArray(0)) +
                    encodeTlvInt(0x03, start, 4) + encodeTlvInt(0x04, nowSec, 4),
                encrypted = true)
            val pages = parseFitnessPageCount(countResp)
            log("Fitness muestras: $pages página(s) en 7 días.")
            val samples = mutableListOf<HuaweiFitnessSample>()
            val pagesToRead = minOf(pages, MAX_FITNESS_PAGES)
            for (page in 0 until pagesToRead) {
                val resp = request(0x07, 0x0B,
                    encodeTlvContainer(0x81, encodeTlvInt(0x02, page.toLong(), 2)),
                    encrypted = true)
                samples += parseFitnessSamples(resp)
            }
            if (pages > pagesToRead) {
                lines += "Fitness muestras: leídas $pagesToRead de $pages páginas (tope de seguridad)."
            }
            val heartRates = samples.mapNotNull { it.heartRateBpm }.filter { it in 20..240 }
            val spo2 = samples.mapNotNull { it.spo2Percent }.filter { it in 50..100 }
            lines += "Fitness muestras 7 días: ${samples.size} muestras" +
                if (heartRates.isNotEmpty()) {
                    " · FC media ${heartRates.average().toInt()} ppm (mín ${heartRates.min()}, máx ${heartRates.max()}, n=${heartRates.size})"
                } else " · sin FC en las muestras"
            if (spo2.isNotEmpty()) lines += "SpO2 en muestras: media ${spo2.average().toInt()}% (n=${spo2.size})"
            samples.maxByOrNull { it.timestampEpochSec }?.let { last ->
                lines += "Última muestra fitness: ${formatDateTime(last.timestampEpochSec)}" +
                    (last.heartRateBpm?.let { " · FC $it ppm" } ?: "") +
                    (last.stepsPerMin?.let { " · $it pasos/min" } ?: "")
            }
            log(lines.last())
        } catch (e: Exception) {
            lines += "Fitness muestras: no se pudieron leer (${e.message})"
            log(lines.last())
        }

        // Workout: capacidad, lista 30 días, totales/muestras/ritmo por entreno.
        var newSteps = false
        try {
            newSteps = parseWorkoutNewSteps(
                request(0x17, 0x15, encodeTlvEmpty(0x01), encrypted = true)
            )
            log("Workout capacidad: newSteps=$newSteps.")
        } catch (e: Exception) {
            log("Workout capacidad no leída (${e.message}); sigo sin newSteps.")
        }
        try {
            val start = nowSec - 30L * 24 * 3600
            val listResp = request(0x17, 0x07,
                encodeTlvContainer(0x81, encodeTlvInt(0x03, start, 4) + encodeTlvInt(0x04, nowSec, 4)),
                encrypted = true)
            val entries = parseWorkoutList(listResp)
                .sortedByDescending { it.number }
                .take(MAX_WORKOUTS)
            lines += "Entrenamientos últimos 30 días: ${entries.size} (tope $MAX_WORKOUTS)"
            log(lines.last())
            for (entry in entries) {
                lines += workoutSummary(entry, newSteps)
            }
        } catch (e: Exception) {
            lines += "Workout: no se pudo leer la lista (${e.message})"
            log(lines.last())
        }

        lines += "GPS: pendiente la descarga del archivo .bin del workout (parser ya implementado); " +
            "esta sincronización no trae track GPS."
        lines += "FC en vivo por BLE: no garantizada; los datos son las muestras guardadas en el reloj."
        return lines.joinToString("\n")
    }

    private suspend fun workoutSummary(entry: HuaweiWorkoutListEntry, newSteps: Boolean): String {
        val parts = mutableListOf<String>()
        try {
            val totals = parseWorkoutTotals(
                request(0x17, 0x08,
                    encodeTlvContainer(0x81, encodeTlvInt(0x02, entry.number.toLong(), 2)),
                    encrypted = true)
            )
            if (totals != null) {
                parts += "Entreno #${entry.number}" +
                    (totals.startEpochSec?.let { " ${formatDateTime(it)}" } ?: "") +
                    (totals.type?.let { " tipo $it" + if (it == 1) " (correr)" else "" } ?: "")
                val metrics = listOfNotNull(
                    totals.distanceMeters?.let { "$it m" },
                    totals.steps?.let { "$it pasos" },
                    totals.kcal?.let { "$it kcal" },
                    (totals.durationSec ?: totals.totalTimeSec)?.let { "${it / 60} min ${it % 60} s" },
                    if (totals.heartRateMin != null && totals.heartRateMax != null)
                        "FC ${totals.heartRateMin}-${totals.heartRateMax} ppm" else null,
                    totals.elevationGainM?.let { "desnivel +${"%.1f".format(Locale.US, it)} m" },
                    totals.vo2Max?.takeIf { it > 0 }?.let { "VO2máx ${"%.1f".format(Locale.US, it)}" },
                    totals.aerobicEffect?.takeIf { it > 0 }?.let { "efecto aeróbico ${"%.1f".format(Locale.US, it)}" }
                )
                if (metrics.isNotEmpty()) parts += metrics.joinToString(" · ")
            } else {
                parts += "Entreno #${entry.number}: totales no parseables"
            }
        } catch (e: Exception) {
            parts += "Entreno #${entry.number}: totales no leídos (${e.message})"
        }

        // Muestras 17/0A por páginas hasta página vacía o tope.
        try {
            val samples = mutableListOf<HuaweiWorkoutSample>()
            var page = 0
            var previousFirstTs: Long? = null
            while (page < MAX_WORKOUT_PAGES && (entry.dataCount == 0 || page < entry.dataCount)) {
                var req = encodeTlvInt(0x02, entry.number.toLong(), 2) +
                    encodeTlvInt(0x03, page.toLong(), 2)
                if (newSteps) req += encodeTlvByte(0x06, 1)
                req += encodeTlvEmpty(0x07)
                val pageSamples = parseWorkoutSamples(
                    request(0x17, 0x0A, encodeTlvContainer(0x81, req), encrypted = true)
                )
                if (pageSamples.isEmpty()) break
                if (pageSamples.first().timestampEpochSec == previousFirstTs) break
                previousFirstTs = pageSamples.first().timestampEpochSec
                samples += pageSamples
                page++
            }
            val heartRates = samples.mapNotNull { it.heartRateBpm }.filter { it in 20..240 }
            val cadences = samples.mapNotNull { it.cadence }.filter { it > 0 }
            val strides = samples.mapNotNull { it.strideCm }.filter { it > 0 }
            val contacts = samples.mapNotNull { it.groundContactMs }.filter { it > 0 }
            val spo2 = samples.mapNotNull { it.spo2Percent }.filter { it in 50..100 }
            val speeds = samples.mapNotNull { it.speedMps }.filter { it > 0 }
            val detail = listOfNotNull(
                "${samples.size} muestras",
                if (heartRates.isNotEmpty())
                    "FC media ${heartRates.average().toInt()} / máx ${heartRates.max()} ppm" else null,
                if (cadences.isNotEmpty()) "cadencia media ${cadences.average().toInt()}" else null,
                if (strides.isNotEmpty()) "zancada media ${strides.average().toInt()} cm" else null,
                if (contacts.isNotEmpty()) "contacto medio ${contacts.average().toInt()} ms" else null,
                if (speeds.isNotEmpty()) "velocidad media ${"%.2f".format(Locale.US, speeds.average())} m/s" else null,
                if (spo2.isNotEmpty()) "SpO2 media ${spo2.average().toInt()}%" else null
            )
            parts += detail.joinToString(" · ")
        } catch (e: Exception) {
            parts += "muestras no leídas (${e.message})"
        }

        // Ritmo 17/0C por páginas.
        try {
            val pacePoints = mutableListOf<HuaweiPacePoint>()
            var page = 0
            while (page < MAX_PACE_PAGES && (entry.paceCount == 0 || page < entry.paceCount)) {
                val req = encodeTlvInt(0x02, entry.number.toLong(), 2) +
                    encodeTlvInt(0x08, page.toLong(), 2)
                val points = parseWorkoutPace(
                    request(0x17, 0x0C, encodeTlvContainer(0x81, req), encrypted = true)
                )
                if (points.isEmpty()) break
                pacePoints += points
                page++
            }
            val paces = pacePoints.mapNotNull { it.paceSecPerKm }.filter { it in 60..3600 }
            if (paces.isNotEmpty()) {
                val avg = paces.average().toInt()
                parts += "ritmo medio ${avg / 60}:${"%02d".format(avg % 60)} min/km (${paces.size} puntos)"
            }
        } catch (e: Exception) {
            parts += "ritmo no leído (${e.message})"
        }

        val text = parts.joinToString("\n  ")
        log(text)
        return text
    }

    private fun formatDateTime(epochSec: Long): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(epochSec * 1000))

    companion object {
        private const val PREFS_NAME = "huawei_client"
        private const val MAX_FITNESS_PAGES = 200
        private const val MAX_WORKOUTS = 20
        private const val MAX_WORKOUT_PAGES = 100
        private const val MAX_PACE_PAGES = 50
        private val MAC_REGEX = Regex("^([0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}$")
        private val SERVICE_UUID: UUID = UUID.fromString("0000fe86-0000-1000-8000-00805f9b34fb")
        private val WRITE_UUID: UUID = UUID.fromString("0000fe01-0000-1000-8000-00805f9b34fb")
        private val NOTIFY_UUID: UUID = UUID.fromString("0000fe02-0000-1000-8000-00805f9b34fb")
        private val CCCD_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
    }
}
