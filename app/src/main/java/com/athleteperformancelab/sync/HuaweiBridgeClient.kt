package com.athleteperformancelab.sync

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object HuaweiBridgeClient {
    private fun request(url: String, apiKey: String): String {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.requestMethod = "GET"
        connection.connectTimeout = 15_000
        connection.readTimeout = 30_000
        connection.setRequestProperty("X-APL-API-Key", apiKey)
        connection.setRequestProperty("Accept", "application/json")
        return try {
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (status !in 200..299) error("Huawei bridge HTTP $status: $body")
            body
        } finally {
            connection.disconnect()
        }
    }

    fun status(baseUrl: String, apiKey: String): String =
        request("${baseUrl.trimEnd('/')}/api/huawei/status", apiKey)

    fun activities(baseUrl: String, apiKey: String, startEpochMs: Long, endEpochMs: Long): String {
        require(startEpochMs < endEpochMs)
        require(endEpochMs - startEpochMs <= 31L * 24 * 60 * 60 * 1000)
        val url = "${baseUrl.trimEnd('/')}/api/huawei/activities?startTime=$startEpochMs&endTime=$endEpochMs"
        return request(url, apiKey)
    }

    fun countActivityRecords(json: String): Int {
        val root = JSONObject(json)
        val payload = root.optJSONObject("payload") ?: root
        val records = payload.optJSONArray("activityRecord")
        return records?.length() ?: 0
    }

    fun healthAppPrivacy(json: String): String {
        val root = JSONObject(json)
        return when (root.optString("huaweiHealthAppPrivacy", "")) {
            "1" -> "Huawei Health autorizó compartir datos."
            "2" -> "Huawei Health todavía no autorizó compartir datos."
            "3" -> "Huawei indica que no se requiere autorización de Huawei Health."
            else -> "Estado de privacidad no informado."
        }
    }
}
