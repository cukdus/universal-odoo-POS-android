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
                        json.has("version") -> json.optOdooString("version").ifEmpty { null }
                        json.has("server_version") -> json.optOdooString("server_version").ifEmpty { null }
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

    /**
     * Generic execute_kw call for any model method (read or write).
     * [args] is the positional argument list; [kwargs] the keyword
     * arguments. Returns whatever the method returns (usually a
     * JSONObject, JSONArray, number, or boolean).
     */
    fun executeKw(
        db: String,
        uid: Int,
        password: String,
        model: String,
        method: String,
        args: JSONArray = JSONArray(),
        kwargs: JSONObject = JSONObject()
    ): Any? {
        val callArgs = JSONArray().apply {
            put(db)
            put(uid)
            put(password)
            put(model)
            put(method)
            put(args)
            put(kwargs)
        }
        return call(service = "object", method = "execute_kw", args = callArgs)
    }

    /**
     * Creates/updates POS orders the way the Odoo 19 web POS does:
     * `pos.order.sync_from_ui([orderDict, ...])`. The server runs
     * `_process_order` -> `action_pos_order_paid()` +
     * `_create_order_picking()`, so stock moves and accounting are
     * created exactly like a web POS sale. Returns the raw
     * read_pos_data result (a JSONObject with a "pos.order" list).
     */
    fun syncOrders(
        db: String,
        uid: Int,
        password: String,
        orders: JSONArray
    ): JSONObject {
        val result = executeKw(
            db, uid, password,
            "pos.order", "sync_from_ui",
            JSONArray().put(orders)
        )
        return result as? JSONObject ?: JSONObject()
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
                val message = err?.optJSONObject("data")?.optOdooString("message")
                    ?: err?.optOdooString("message")
                    ?: "Terjadi kesalahan di server Odoo"
                throw OdooException(message)
            }
            return if (json.has("result")) json.get("result") else null
        }
    }
}

/** Builds an Odoo domain: odooDomain(Triple("sale_ok", "=", true)). */
fun odooDomain(vararg conditions: Triple<String, String, Any>): JSONArray {
    val domain = JSONArray()
    for ((field, operator, value) in conditions) {
        domain.put(JSONArray().apply {
            put(field)
            put(operator)
            put(value)
        })
    }
    return domain
}
