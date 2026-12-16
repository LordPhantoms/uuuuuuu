package com.agon.app.data

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

private val Context.prefs by preferencesDataStore("reddesk")
data class LocalState(val onboarded: Boolean, val installId: String, val publicId: String, val credential: String, val server: String, val saved: List<String>, val history: List<String>)
class RedDeskStore(private val context: Context) {
    private val onboard = booleanPreferencesKey("onboard")
    private val install = stringPreferencesKey("install")
    private val public = stringPreferencesKey("public")
    private val token = stringPreferencesKey("token")
    private val server = stringPreferencesKey("server")
    private val devices = stringPreferencesKey("devices")
    private val history = stringPreferencesKey("history")
    suspend fun load(): LocalState {
        var p = context.prefs.data.first()
        if (p[install] == null) { context.prefs.edit { it[install] = UUID.randomUUID().toString() }; p = context.prefs.data.first() }
        return LocalState(p[onboard] ?: false, p[install]!!, p[public] ?: "", p[token] ?: "", p[server] ?: "", p[devices]?.split(",")?.filter { it.isNotBlank() } ?: emptyList(), p[history]?.split("|")?.filter { it.isNotBlank() } ?: emptyList())
    }
    suspend fun completeOnboarding() { context.prefs.edit { it[onboard] = true } }
    suspend fun saveRegistration(id: String, credential: String) { context.prefs.edit { it[public] = id; it[token] = credential } }
    suspend fun setServer(url: String) { context.prefs.edit { it[server] = url; it.remove(public); it.remove(token) } }
    suspend fun saveDevices(ids: List<String>) { context.prefs.edit { it[devices] = ids.joinToString(",") } }
    suspend fun saveHistory(records: List<String>) { context.prefs.edit { it[history] = records.take(100).joinToString("|") } }
}
data class RemoteRequest(val id: String, val source: String, val target: String, val status: String)
class RemoteApi(private val base: String) {
    private val json = Json { ignoreUnknownKeys = true }
    private suspend fun call(path: String, method: String = "GET", body: JsonObject? = null, credential: String = ""): JsonObject = withContext(Dispatchers.IO) {
        require(base.startsWith("http://") || base.startsWith("https://")) { "Configure a valid server URL" }
        val conn = URL(base.trimEnd('/') + path).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = method; conn.connectTimeout = 6000; conn.readTimeout = 6000
            conn.setRequestProperty("Accept", "application/json")
            if (credential.isNotEmpty()) conn.setRequestProperty("Authorization", "Bearer $credential")
            if (body != null) { conn.doOutput = true; conn.setRequestProperty("Content-Type", "application/json"); conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) } }
            val stream = if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
            val response = stream?.bufferedReader()?.use { it.readText() } ?: "{}"
            if (conn.responseCode !in 200..299) throw IllegalStateException(runCatching { json.parseToJsonElement(response).jsonObject["error"]?.jsonPrimitive?.content }.getOrNull() ?: "Server error ${conn.responseCode}")
            json.parseToJsonElement(response).jsonObject
        } finally { conn.disconnect() }
    }
    suspend fun register(installation: String): Pair<String, String> {
        val result = call("/v1/devices", "POST", buildJsonObject { put("installationId", installation) })
        return result.getValue("id").jsonPrimitive.content to result.getValue("token").jsonPrimitive.content
    }
    suspend fun status(id: String, token: String): Pair<List<RemoteRequest>, Boolean> {
        val result = call("/v1/devices/$id/status", credential = token)
        val requests = result["requests"]?.jsonArray?.map { val r = it.jsonObject; RemoteRequest(r.getValue("id").jsonPrimitive.content, r.getValue("source").jsonPrimitive.content, r.getValue("target").jsonPrimitive.content, r.getValue("status").jsonPrimitive.content) } ?: emptyList()
        return requests to true
    }
    suspend fun request(id: String, token: String, target: String): RemoteRequest {
        val r = call("/v1/requests", "POST", buildJsonObject { put("target", target) }, token)
        return RemoteRequest(r.getValue("id").jsonPrimitive.content, id, target, "pending")
    }
    suspend fun decide(requestId: String, id: String, token: String, approve: Boolean) { call("/v1/requests/$requestId/decision", "POST", buildJsonObject { put("approve", approve) }, token) }
    suspend fun disconnect(requestId: String, id: String, token: String) { call("/v1/requests/$requestId/disconnect", "POST", buildJsonObject { }, token) }
}
