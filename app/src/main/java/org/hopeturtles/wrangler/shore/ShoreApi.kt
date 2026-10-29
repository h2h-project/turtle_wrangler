package org.hopeturtles.wrangler.shore

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.hopeturtles.wrangler.ble.LatLon
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

// hopeturtles.org app API v2 (spec: ../turtleOS/docs/wrangler/03_v2_plan.md,
// Phase D). Read-only shore data: what turtles reported over WiFi, never a
// live Bluetooth reading. Field names are the turtle data dictionary's; a
// value with no data is absent in the JSON and null here.

data class ShoreUser(val buwanaId: Long, val firstName: String?, val emoji: String?, val admin: Boolean)

data class ShoreSession(val token: String, val expiresAt: Long, val user: ShoreUser)

/** A row of "My turtles". [at] is the last known fix; [lastReportAt] when the server last heard from it. */
data class ShoreTurtle(
    val id: Long, val name: String, val missionName: String?, val lastReportAt: Long?,
    val at: LatLon?, val machineState: String?, val battPct: Double?,
)

/** The newest reading the turtle sent. [values] / [flags] are as it sent them (`ina_current_ma`: negative = charging). */
data class ShoreReading(
    val recordedAt: Long?, val receivedAt: Long?, val at: LatLon?, val machineState: String?,
    val values: Map<String, Double>, val journeyId: Long?,
)

data class ShoreFix(val recordedAt: Long?, val at: LatLon)

data class ShoreDetail(
    val id: Long, val name: String,
    val missionName: String?, val mission: LatLon?,
    val setDestination: LatLon?, val setDeparture: LatLon?, val setArrival: LatLon?,
    val reading: ShoreReading?, val lastFix: ShoreFix?,
) {
    /** Where the turtle is, as far as the server knows. */
    val position: LatLon? get() = reading?.at ?: lastFix?.at
}

data class ShorePoint(val t: Long, val p: LatLon, val journeyId: Long?)

/** The server said no ([code] is its error code), or it couldn't be reached ([code] "offline"). */
class ShoreError(val code: String, val http: Int = 0) : IOException(code) {
    /** Log in again: the app token is gone or expired. */
    val loggedOut: Boolean get() = http == 401

    /** The one place shore error wording lives. */
    val text: String get() = when (code) {
        "offline" -> "Couldn't reach hopeturtles.org. Check this phone's internet connection."
        "missing_token", "invalid_token" -> "Your login has expired. Please log in again."
        "bad_id_token" -> "hopeturtles.org didn't accept the Buwana login. Please try again."
        "not_configured" -> "hopeturtles.org isn't set up for Wrangler logins yet."
        "turtle_not_found" -> "That turtle isn't one of yours, or it no longer exists."
        "rate_limited" -> "Too many logins from this network. Wait a few minutes and try again."
        else -> "hopeturtles.org had a problem ($code). Please try again later."
    }
}

object ShoreJson {
    private fun JSONObject.str(k: String): String? = if (has(k) && !isNull(k)) optString(k).ifEmpty { null } else null
    private fun JSONObject.long(k: String): Long? = if (has(k) && !isNull(k)) optLong(k) else null
    private fun JSONObject.dbl(k: String): Double? = if (has(k) && !isNull(k)) optDouble(k).takeIf { it.isFinite() } else null

    private fun JSONObject.latLon(): LatLon? {
        val lat = dbl("lat") ?: return null
        val lon = dbl("lon") ?: return null
        return LatLon(lat, lon)
    }

    /** A `[lat, lon]` pair. */
    private fun JSONObject.pair(k: String): LatLon? {
        val a = optJSONArray(k) ?: return null
        if (a.length() < 2) return null
        val lat = a.optDouble(0)
        val lon = a.optDouble(1)
        return if (lat.isFinite() && lon.isFinite()) LatLon(lat, lon) else null
    }

    private fun JSONArray.objects(): List<JSONObject> = (0 until length()).mapNotNull { optJSONObject(it) }

    fun user(o: JSONObject) = ShoreUser(
        buwanaId = o.optLong("buwana_id"), firstName = o.str("first_name"),
        emoji = o.str("earthling_emoji"), admin = o.optBoolean("admin"),
    )

    fun session(o: JSONObject) = ShoreSession(
        token = o.getString("token"), expiresAt = o.optLong("expires_at"), user = user(o.getJSONObject("user")),
    )

    fun turtles(o: JSONObject): List<ShoreTurtle> = (o.optJSONArray("turtles") ?: JSONArray()).objects().map {
        ShoreTurtle(
            id = it.optLong("turtle_id"), name = it.str("name") ?: "Turtle #${it.optLong("turtle_id")}",
            missionName = it.str("mission_name"), lastReportAt = it.long("last_report_at"),
            at = it.latLon(), machineState = it.str("machine_state"), battPct = it.dbl("ina_batt_pct"),
        )
    }

    fun detail(o: JSONObject): ShoreDetail {
        val t = o.getJSONObject("turtle")
        val mission = t.optJSONObject("mission")
        val r = o.optJSONObject("reading")
        val fix = o.optJSONObject("last_fix")
        return ShoreDetail(
            id = t.optLong("turtle_id"), name = t.str("name") ?: "Turtle #${t.optLong("turtle_id")}",
            missionName = mission?.str("name"), mission = mission?.latLon(),
            setDestination = t.pair("set_destination"), setDeparture = t.pair("set_departure"),
            setArrival = t.pair("set_arrival"),
            reading = r?.let { reading(it) },
            lastFix = fix?.latLon()?.let { ShoreFix(fix.long("recorded_at"), it) },
        )
    }

    private fun reading(o: JSONObject): ShoreReading {
        val values = o.optJSONObject("values")
        val flags = o.optJSONObject("flags")
        return ShoreReading(
            recordedAt = o.long("recorded_at"), receivedAt = o.long("received_at"), at = o.latLon(),
            machineState = o.str("machine_state"),
            values = values?.keys()?.asSequence()?.mapNotNull { k -> values.dbl(k)?.let { k to it } }?.toMap().orEmpty(),
            journeyId = flags?.long("journey_id")?.takeIf { it > 0 },
        )
    }

    fun track(o: JSONObject): List<ShorePoint> = (o.optJSONArray("points") ?: JSONArray()).objects().mapNotNull { p ->
        val at = p.latLon() ?: return@mapNotNull null
        ShorePoint(p.optLong("recorded_at"), at, p.long("journey_id")?.takeIf { it > 0 })
    }
}

/** HTTP for [Server.API_BASE]. Every call throws [ShoreError] on failure. */
class ShoreApi(private val token: () -> String?) {

    suspend fun login(idToken: String): ShoreSession =
        ShoreJson.session(call("POST", "/session", JSONObject().put("id_token", idToken)))

    suspend fun logout() { call("DELETE", "/session") }

    suspend fun turtles(): List<ShoreTurtle> = ShoreJson.turtles(call("GET", "/turtles"))

    suspend fun latest(id: Long): ShoreDetail = ShoreJson.detail(call("GET", "/turtles/$id/latest"))

    suspend fun track(id: Long, hours: Int): List<ShorePoint> =
        ShoreJson.track(call("GET", "/turtles/$id/track?hours=$hours"))

    private suspend fun call(method: String, path: String, body: JSONObject? = null): JSONObject =
        withContext(Dispatchers.IO) {
            val c = URL(Server.API_BASE + path).openConnection() as HttpURLConnection
            try {
                c.requestMethod = method
                c.connectTimeout = 15_000
                c.readTimeout = 20_000
                c.setRequestProperty("Accept", "application/json")
                token()?.let { c.setRequestProperty("Authorization", "Bearer $it") }
                if (body != null) {
                    c.doOutput = true
                    c.setRequestProperty("Content-Type", "application/json")
                    c.outputStream.use { it.write(body.toString().toByteArray()) }
                }
                val status = c.responseCode
                val text = (if (status < 400) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() }
                val json = text?.let { runCatching { JSONObject(it) }.getOrNull() }
                when {
                    status == 429 -> throw ShoreError("rate_limited", status)
                    json == null -> throw ShoreError("http_$status", status)
                    !json.optBoolean("ok") -> throw ShoreError(json.optString("error", "http_$status"), status)
                    else -> json
                }
            } catch (e: ShoreError) {
                throw e
            } catch (e: IOException) {
                throw ShoreError("offline")
            } finally {
                c.disconnect()
            }
        }
}
