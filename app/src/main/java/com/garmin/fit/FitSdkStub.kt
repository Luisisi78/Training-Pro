package com.garmin.fit

import java.io.InputStream
import java.util.Date

/**
 * STUB temporal del Garmin FIT SDK: el proyecto original requiere el JAR
 * oficial `app/libs/fit.jar` (developer.garmin.com), que no se puede
 * distribuir como texto en este repositorio.
 *
 * Este stub permite compilar sin el JAR; al importar un FIT, [MesgBroadcaster.run]
 * lanza [IllegalStateException] y FitImporter lo reporta como error, sin
 * inventar datos. Para usar el SDK real: coloca `fit.jar` en `app/libs/`,
 * añade `implementation(files("libs/fit.jar"))` en app/build.gradle.kts y
 * ELIMINA este archivo (si no, habrá clases duplicadas).
 */
class Fit private constructor()

class DateTime(val timestamp: Long, val date: Date)

class RecordMesg {
    val timestamp: DateTime? = null
    val heartRate: Short? = null
    val speed: Float? = null
    val distance: Float? = null
    val cadence: Short? = null
    val altitude: Float? = null
    val positionLat: Int? = null
    val positionLong: Int? = null
    val temperature: Byte? = null
    val calories: Int? = null
}

class Decode {
    companion object {
        @JvmStatic
        fun checkIntegrity(input: InputStream): Boolean = false
    }
}

class MesgBroadcaster(@Suppress("UNUSED_PARAMETER") decode: Decode) {
    open class Listener {
        open fun onRecordMesg(mesg: RecordMesg) {}
    }

    fun addListener(@Suppress("UNUSED_PARAMETER") listener: Listener) {}

    fun run(@Suppress("UNUSED_PARAMETER") input: InputStream) {
        throw IllegalStateException(
            "Garmin FIT SDK (app/libs/fit.jar) no incluido en esta build; " +
                "importación FIT no disponible. Ver FitSdkStub.kt"
        )
    }
}
