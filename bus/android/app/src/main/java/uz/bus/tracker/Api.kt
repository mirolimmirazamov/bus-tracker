package uz.bus.tracker

import android.content.Context
import android.content.SharedPreferences
import org.json.*
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.Instant

/**
 * Supabase bilan aloqa (Auth + REST + Edge Function). Interfeys (call) avvalgi backend yo'llarini saqlab qoladi,
 * shuning uchun ekranlar o'zgarmaydi.
 */
object Api {
    var token = ""; var role = ""; var uid = ""; var bus = ""
    private var refreshTok = ""; private var exp = 0L
    private var prefs: SharedPreferences? = null

    fun init(ctx: Context) {
        val p = ctx.applicationContext.getSharedPreferences("bus", Context.MODE_PRIVATE); prefs = p
        token = p.getString("token", "") ?: ""; role = p.getString("role", "") ?: ""
        uid = p.getString("uid", "") ?: ""; bus = p.getString("bus", "") ?: ""
        refreshTok = p.getString("refresh", "") ?: ""; exp = p.getLong("exp", 0)
    }
    fun save() {
        prefs?.edit()?.putString("token", token)?.putString("role", role)?.putString("uid", uid)
            ?.putString("bus", bus)?.putString("refresh", refreshTok)?.putLong("exp", exp)?.apply()
    }
    fun logout() { token = ""; role = ""; uid = ""; bus = ""; refreshTok = ""; exp = 0; save() }

    // ---------- past darajadagi HTTP ----------
    private fun http(method: String, url: String, body: String? = null, auth: Boolean = true, extra: Map<String, String> = emptyMap()): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.requestMethod = method; c.connectTimeout = 10000; c.readTimeout = 10000
        c.setRequestProperty("apikey", Config.SUPABASE_KEY)
        if (auth && token.isNotEmpty()) c.setRequestProperty("Authorization", "Bearer $token")
        c.setRequestProperty("Content-Type", "application/json")
        extra.forEach { (k, v) -> c.setRequestProperty(k, v) }
        if (body != null) { c.doOutput = true; c.outputStream.use { it.write(body.toByteArray()) } }
        val code = c.responseCode
        val txt = (if (code < 400) c.inputStream else c.errorStream)?.bufferedReader()?.readText() ?: ""
        if (code >= 400) throw Exception(err(txt, code))
        return txt
    }
    private fun err(txt: String, code: Int): String {
        val m = runCatching {
            JSONObject(txt).let { it.optString("msg").ifEmpty { it.optString("message") }.ifEmpty { it.optString("error_description") }.ifEmpty { it.optString("error") } }
        }.getOrDefault("")
        return when {
            m.contains("Invalid login", true) -> "Login yoki parol xato"
            m.contains("already registered", true) -> "Bu login band"
            m.contains("not confirmed", true) -> "Supabase'da Authentication → Email → Confirm email ni o'chiring"
            m.isNotEmpty() -> m
            else -> "Xato $code"
        }
    }
    private fun rest(p: String) = Config.SUPABASE_URL + "/rest/v1/" + p
    private fun since(sec: Long) = URLEncoder.encode(Instant.now().minusSeconds(sec).toString(), "UTF-8")
    private fun mail(u: String) = u.lowercase() + "@bus-tracker.app"
    private val min = mapOf("Prefer" to "return=minimal")
    private val upsert = mapOf("Prefer" to "resolution=merge-duplicates,return=minimal")

    private fun setSession(r: JSONObject) {
        token = r.getString("access_token"); refreshTok = r.getString("refresh_token")
        exp = System.currentTimeMillis() / 1000 + r.optLong("expires_in", 3600)
        uid = r.getJSONObject("user").getString("id")
    }
    @Synchronized private fun ensureFresh() {
        if (token.isEmpty() || System.currentTimeMillis() / 1000 < exp - 60) return
        val r = JSONObject(http("POST", Config.SUPABASE_URL + "/auth/v1/token?grant_type=refresh_token",
            JSONObject().put("refresh_token", refreshTok).toString(), auth = false))
        setSession(r); save()
    }

    // ---------- kirish / ro'yxatdan o'tish ----------
    fun signIn(user: String, pass: String, register: Boolean): String {
        if (Config.SUPABASE_URL.contains("YOUR-PROJECT")) throw Exception("Config.kt ga Supabase URL va kalitni yozing")
        if (!Regex("^[A-Za-z0-9._-]{3,30}$").matches(user)) throw Exception("Login 3+ belgi: lotin harflari, raqam, . _ -")
        if (pass.length < 6) throw Exception("Parol kamida 6 belgi bo'lsin")
        val cred = JSONObject().put("email", mail(user)).put("password", pass)
        if (register) http("POST", Config.SUPABASE_URL + "/auth/v1/signup",
            JSONObject(cred.toString()).put("data", JSONObject().put("username", user.lowercase())).toString(), auth = false)
        setSession(JSONObject(http("POST", Config.SUPABASE_URL + "/auth/v1/token?grant_type=password", cred.toString(), auth = false)))
        val pr = JSONArray(http("GET", rest("profiles?select=role,bus_number&id=eq.$uid")))
        if (pr.length() == 0) throw Exception("Profil topilmadi")
        role = pr.getJSONObject(0).getString("role"); bus = pr.getJSONObject(0).optString("bus_number", "")
        save(); return role
    }

    // ---------- telefon raqamini SMS OTP bilan tasdiqlash ----------
    fun sendPhoneOtp(rawPhone: String) {
        val digits = rawPhone.filter { it.isDigit() }
        val phone = when {
            rawPhone.trim().startsWith("+") -> "+" + digits
            digits.startsWith("998") -> "+$digits"
            digits.length == 9 -> "+998$digits"
            else -> throw Exception("Telefon raqamni +998 XX XXX XX XX formatida kiriting")
        }
        if (!Regex("^\\+[1-9][0-9]{7,14}$").matches(phone)) throw Exception("Telefon raqam noto'g'ri")
        http("PUT", Config.SUPABASE_URL + "/auth/v1/user",
            JSONObject().put("phone", phone).toString(), auth = true)
    }

    fun verifyPhoneOtp(rawPhone: String, code: String): String {
        val digits = rawPhone.filter { it.isDigit() }
        val phone = when {
            rawPhone.trim().startsWith("+") -> "+" + digits
            digits.startsWith("998") -> "+$digits"
            digits.length == 9 -> "+998$digits"
            else -> throw Exception("Telefon raqam noto'g'ri")
        }
        if (!Regex("^[0-9]{6}$").matches(code.trim())) throw Exception("SMS kod 6 ta raqamdan iborat bo'lishi kerak")
        val verified = JSONObject(http("POST", Config.SUPABASE_URL + "/auth/v1/verify",
            JSONObject().put("phone", phone).put("token", code.trim()).put("type", "phone_change").toString(), auth = false))
        if (verified.has("access_token")) {
            token = verified.getString("access_token")
            if (verified.has("refresh_token")) refreshTok = verified.getString("refresh_token")
            exp = System.currentTimeMillis() / 1000 + verified.optLong("expires_in", 3600)
        }
        val pr = JSONArray(http("GET", rest("profiles?select=role,bus_number&id=eq.$uid")))
        if (pr.length() == 0) throw Exception("Profil topilmadi")
        role = pr.getJSONObject(0).getString("role")
        bus = pr.getJSONObject(0).optString("bus_number", "")
        save()
        return role
    }

    // ---------- ilova so'rovlari ----------
    fun call(method: String, path: String, body: JSONObject? = null): Any {
        ensureFresh()
        val p = path.substringBefore("?"); val q = path.substringAfter("?", "")
        val rid = Regex("route_id=(\\d+)").find(q)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        val rf = if (rid > 0) "&route_id=eq.$rid" else ""
        val ok = JSONObject().put("ok", true)
        return when {
            method == "GET" && p == "/routes" -> JSONArray(http("GET", rest("routes?select=id,name,stops&order=id")))
            method == "GET" && p == "/buses" -> JSONArray(http("GET", rest("bus_positions?select=*&updated_at=gte.${since(60)}$rf")))
            method == "POST" && p == "/driver/location" -> {
                val b = body!!
                val o = JSONObject().put("driver_id", uid).put("bus_number", bus).put("route_id", b.getInt("route_id"))
                    .put("lat", b.getDouble("lat")).put("lon", b.getDouble("lon"))
                    .put("speed", Math.round(b.getDouble("speed") * 3.6).toInt()).put("heading", b.getDouble("heading"))
                    .put("updated_at", Instant.now().toString())
                http("POST", rest("bus_positions?on_conflict=driver_id"), JSONArray().put(o).toString(), extra = upsert); ok
            }
            method == "POST" && p == "/driver/stop" -> { http("DELETE", rest("bus_positions?driver_id=eq.$uid"), extra = min); ok }
            method == "POST" && p == "/passenger/wait" -> {
                val b = body!!
                val o = JSONObject().put("passenger_id", uid).put("route_id", b.getInt("route_id"))
                    .put("lat", b.getDouble("lat")).put("lon", b.getDouble("lon")).put("updated_at", Instant.now().toString())
                http("POST", rest("waiting?on_conflict=passenger_id"), JSONArray().put(o).toString(), extra = upsert); ok
            }
            method == "DELETE" && p == "/passenger/wait" -> { http("DELETE", rest("waiting?passenger_id=eq.$uid"), extra = min); ok }
            method == "GET" && p == "/waiting" -> JSONArray(http("GET", rest("waiting?select=route_id,lat,lon&updated_at=gte.${since(900)}$rf")))
            method == "POST" && p == "/driver/request" -> {
                val b = body!!
                val o = JSONObject().put("user_id", uid).put("bus_number", b.getString("bus_number"))
                http("POST", rest("driver_requests"), JSONArray().put(o).toString(), extra = min)
                ok
            }
            method == "GET" && p == "/admin/driver-requests" -> fn(JSONObject().put("action", "list_driver_requests"))
            method == "POST" && p.startsWith("/admin/driver-requests/") && p.endsWith("/approve") ->
                fn(JSONObject().put("action", "approve_driver_request").put("id", p.substringAfter("/admin/driver-requests/").substringBefore("/")))
            method == "GET" && p == "/admin/users" -> JSONArray(http("GET", rest("profiles?select=id,username,role,bus_number&order=created_at")))
            method == "POST" && p == "/admin/drivers" -> fn(JSONObject(body.toString()).put("action", "create_driver"))
            method == "DELETE" && p.startsWith("/admin/users/") -> fn(JSONObject().put("action", "delete_user").put("id", p.substringAfterLast("/")))
            method == "POST" && p == "/admin/routes" -> { http("POST", rest("routes"), body.toString(), extra = min); ok }
            method == "DELETE" && p.startsWith("/admin/routes/") -> { http("DELETE", rest("routes?id=eq.${p.substringAfterLast("/")}"), extra = min); ok }
            else -> throw Exception("Noma'lum so'rov: $p")
        }
    }
    private fun fn(b: JSONObject): Any = JSONObject(http("POST", Config.SUPABASE_URL + "/functions/v1/admin-users", b.toString()))

    /** Butun dunyo bo'ylab joy qidirish (OpenStreetMap Nominatim). */
    fun geocode(q: String): Pair<Double, Double>? {
        val c = URL("https://nominatim.openstreetmap.org/search?format=json&limit=1&q=" + URLEncoder.encode(q, "UTF-8")).openConnection() as HttpURLConnection
        c.setRequestProperty("User-Agent", "BusTracker/1.0 (uz.bus.tracker)"); c.connectTimeout = 8000; c.readTimeout = 8000
        val a = JSONArray(c.inputStream.bufferedReader().readText())
        return if (a.length() == 0) null else a.getJSONObject(0).let { it.getDouble("lat") to it.getDouble("lon") }
    }
}

fun JSONArray.list() = (0 until length()).map { getJSONObject(it) }
