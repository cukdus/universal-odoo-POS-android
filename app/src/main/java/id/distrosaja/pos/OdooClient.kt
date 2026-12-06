package id.distrosaja.pos

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Minimal Odoo JSON-RPC client (standard /jsonrpc endpoint).
 *
 * Used for the first-run slice only: connection test, login
 * (authenticate) and read-only search_read calls (companies and POS
 * configs). No Odoo record is ever created or modified here.
 *
 * Auth for "object" calls is the user's password, sent per call as
 * Odoo's JSON-RPC protocol requires (execute_kw args are
 * [db, uid, password, model, method, args, kwargs]).
 */
class OdooClient(baseUrl: String) {

    private val base = baseUrl.trimEnd('/')
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    data class ConnectionInfo(val reachable: Boolean, val odooVersion: String?)

    /** Thrown when the server answers but reports an Odoo-side error. */
    class OdooException(message: String) : IOException(message)

    /**
     * GET {base}/web/version — a public endpoint. Returns the Odoo
     * version string (e.g. "19.0-20260817") when the URL is an Odoo
     * server, null when the server answers but is not Odoo.
     */
    fun testConnection(): ConnectionInfo {
        val request = Request.Builder().url("$base/web/version").get().build()
        return try {
            http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return ConnectionInfo(true, null)
                val body = response.body?.string().orEmpty()
                val version = try {
                    val json = JSONObject(body)
                    when {
                        json.has("version") -> json.optString("version").ifEmpty { null }
                        json.has("server_version") -> json.optString("server_version").ifEmpty { null }
                        else -> null
                    }
                } catch (_: Exception) {
                    null
                }
                ConnectionInfo(true, version)
            }
        } catch (_: IOException) {
            ConnectionInfo(false, null)
        }
    }

    /**
     * Authenticate against the "common" service. Returns the user id
     * on success, null when the credentials are wrong.
     */
    fun authenticate(db: String, login: String, password: String): Int? {
        val result = call(
            service = "common",
            method = "authenticate",
            args = JSONArray().apply {
                put(db)
                put(login)
                put(password)
                put(JSONObject())
            }
        )
        return when {
            result == JSONObject.NULL -> null
            result is Number -> result.toInt()
            else -> null
        }
    }

    /**
     * Read-only search_read via the "object" service (execute_kw).
     * Returns the raw JSONArray of records.
     */
    fun searchRead(
        db: String,
        uid: Int,
        password: String,
        model: String,
        fields: List<String>,
        domain: JSONArray = JSONArray(),
        limit: Int = 100
    ): JSONArray {
        val kwargs = JSONObject().apply {
            put("fields", JSONArray(fields))
            put("limit", limit)
        }
        val args = JSONArray().apply {
            put(db)
            put(uid)
            put(password)
            put(model)
            put("search_read")
            put(JSONArray().put(domain))
            put(kwargs)
        }
        val result = call(service = "object", method = "execute_kw", args = args)
        return result as? JSONArray ?: JSONArray()
    }

    private fun call(service: String, method: String, args: JSONArray): Any? {
        val payload = JSONObject().apply {
            put("jsonrpc", "2.0")
            put("method", "call")
            put("params", JSONObject().apply {
                put("service", service)
                put("method", method)
                put("args", args)
            })
            put("id", 1)
        }
        val body = payload.toString()
            .toRequestBody("application/json; charset=utf-8".toMediaType())
        val request = Request.Builder().url("$base/jsonrpc").post(body).build()
        http.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw OdooException("Server menjawab HTTP ${response.code}")
            }
            val json = JSONObject(text)
            if (json.has("error")) {
                val err = json.optJSONObject("error")
                val message = err?.optJSONObject("data")?.optString("message")
                    ?: err?.optString("message")
                    ?: "Terjadi kesalahan di server Odoo"
                throw OdooException(message)
            }
            return if (json.has("result")) json.get("result") else null
        }
    }
}
