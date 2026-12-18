package com.athleteperformancelab.devices.huawei

import android.content.Context
import android.content.pm.PackageManager

data class HuaweiAvailability(
    val huaweiHealthInstalled: Boolean,
    val hmsCoreInstalled: Boolean,
    val reason: String?
)

object HuaweiAvailabilityChecker {
    private const val PKG_HUAWEI_HEALTH = "com.huawei.health"
    private const val PKG_HMS_CORE = "com.huawei.hwid"

    fun check(context: Context): HuaweiAvailability {
        val pm = context.packageManager
        val health = isInstalled(pm, PKG_HUAWEI_HEALTH)
        val hms = isInstalled(pm, PKG_HMS_CORE)
        val reason = when {
            !hms -> "HMS Core (com.huawei.hwid) no instalado. Health Kit no disponible."
            !health -> "Huawei Health no instalado."
            else -> null
        }
        return HuaweiAvailability(health, hms, reason)
    }

    private fun isInstalled(pm: PackageManager, pkg: String): Boolean =
        try { pm.getPackageInfo(pkg, 0); true } catch (_: Exception) { false }
}
