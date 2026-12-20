    package uz.bus.tracker

import android.Manifest
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.location.LocationManager
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.*
import org.json.*
import org.osmdroid.config.Configuration
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.tileprovider.tilesource.OnlineTileSourceBase
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.util.MapTileIndex
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import java.io.File
import kotlin.math.ceil
import kotlin.math.max

// Sputnik (tepadan ko'rinish): Esri World Imagery. Ishlab chiqarishda Esri shartlarini tekshiring.
val SAT = object : OnlineTileSourceBase("EsriSat", 0, 19, 256, ".jpg",
    arrayOf("https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/")) {
    override fun getTileURLString(p: Long) =
        baseUrl + MapTileIndex.getZoom(p) + "/" + MapTileIndex.getY(p) + "/" + MapTileIndex.getX(p)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT))
        Api.init(this)
        Configuration.getInstance().apply {
            userAgentValue = packageName
            osmdroidBasePath = File(cacheDir, "osm"); osmdroidTileCache = File(cacheDir, "osm/tiles")
        }
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(primary = Accent, onPrimary = Color.White, surface = Color(0xFFF7FAFF), onSurface = Color(0xFF10234B))) { App() }
        }
    }
}

suspend fun <T> io(f: () -> T) = withContext(Dispatchers.IO) { f() }
suspend fun loadRoutes() = io { (Api.call("GET", "/routes") as JSONArray).list() }

// ---------------- Liquid Glass komponentlari ----------------
val Accent = Color(0xFF1769F5)
val Soft = Color(0xFF526581)

@Composable fun Glass(modifier: Modifier = Modifier, radius: Dp = 26.dp, content: @Composable BoxScope.() -> Unit) {
    val shape = RoundedCornerShape(radius)
    Box(
        modifier
            .shadow(14.dp, shape, ambientColor = Color.Black, spotColor = Color.Black)
            .background(Color(0xF2FFFFFF), shape)
            .background(Brush.linearGradient(listOf(Color(0xFFFFFFFF), Color(0xFFF2F7FF), Color(0xFFE8F1FF))), shape)
            .border(1.dp, Brush.linearGradient(listOf(Color(0xFFB8CCED), Color(0xFFE4EDFA), Color(0xFFB8CCED))), shape),
        content = content)
}

@Composable fun Backdrop(content: @Composable BoxScope.() -> Unit) {
    Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFFEAF3FF), Color(0xFFD8E9FF), Color(0xFFF7FAFF))))) {
        Box(Modifier.size(340.dp).offset(120.dp, (-60).dp).background(Brush.radialGradient(listOf(Color(0x665EEAD4), Color.Transparent)), CircleShape))
        Box(Modifier.size(320.dp).align(Alignment.BottomStart).offset((-90).dp, 80.dp).background(Brush.radialGradient(listOf(Color(0x5565A4FF), Color.Transparent)), CircleShape))
        content()
    }
}

@Composable fun GBtn(icon: ImageVector, desc: String, on: Boolean = false, onClick: () -> Unit) {
    Glass(Modifier.size(52.dp).clickable(onClick = onClick), 26.dp) {
        Icon(icon, desc, tint = if (on) Accent else Color(0xFF17315F), modifier = Modifier.align(Alignment.Center).size(24.dp))
    }
}

@Composable fun GChip(text: String, icon: ImageVector? = null, on: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    Glass(Modifier.clickable(enabled = enabled, onClick = onClick), 22.dp) {
        Row(Modifier.background(if (on) Color(0x331769F5) else Color.Transparent).padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) { Icon(icon, null, tint = if (on) Accent else Color(0xFF17315F), modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)) }
            Text(text, color = if (on) Accent else Color(0xFF17315F), fontWeight = if (on) FontWeight.Bold else FontWeight.Medium)
        }
    }
}

@Composable fun GField(v: String, onV: (String) -> Unit, label: String, icon: ImageVector, pass: Boolean = false, lines: Int = 1) {
    OutlinedTextField(v, onV, modifier = Modifier.fillMaxWidth(), singleLine = lines == 1, minLines = lines,
        label = { Text(label) }, leadingIcon = { Icon(icon, null) },
        visualTransformation = if (pass) PasswordVisualTransformation() else VisualTransformation.None,
        shape = RoundedCornerShape(18.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = Color(0xFF10234B), unfocusedTextColor = Color(0xFF10234B),
            focusedBorderColor = Accent, unfocusedBorderColor = Color(0xFFB7C9E5),
            focusedLabelColor = Accent, unfocusedLabelColor = Color(0xFF526581),
            focusedLeadingIconColor = Accent, unfocusedLeadingIconColor = Color(0xFF526581), cursorColor = Accent))
}

@Composable fun GAction(text: String, icon: ImageVector? = null, danger: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    Button(onClick, Modifier.fillMaxWidth().height(54.dp), enabled = enabled, shape = RoundedCornerShape(27.dp),
        colors = ButtonDefaults.buttonColors(containerColor = if (danger) Color(0xFFF87171) else Accent, contentColor = Color.White)) {
        if (icon != null) { Icon(icon, null); Spacer(Modifier.width(8.dp)) }
        Text(text, fontWeight = FontWeight.Bold, fontSize = 16.sp)
    }
}

// ---------------- Xarita yordamchilari ----------------
fun pill(ctx: Context, text: String, color: Int): Drawable {
    val p = Paint(Paint.ANTI_ALIAS_FLAG); p.textSize = 36f; p.isFakeBoldText = true
    val w = (p.measureText(text) + 52).toInt(); val h = 68
    val bmp = Bitmap.createBitmap(w, h + 20, Bitmap.Config.ARGB_8888); val c = Canvas(bmp)
    p.color = android.graphics.Color.WHITE; c.drawRoundRect(-3f, -3f, w + 3f, h + 3f, 38f, 38f, p)
    p.color = color; c.drawRoundRect(4f, 4f, w - 4f, h - 4f, 32f, 32f, p)
    val tri = Path(); tri.moveTo(w / 2f - 14, h - 6f); tri.lineTo(w / 2f + 14, h - 6f); tri.lineTo(w / 2f, h + 18f); tri.close(); c.drawPath(tri, p)
    p.color = android.graphics.Color.WHITE; c.drawText(text, 26f, 48f, p)
    return BitmapDrawable(ctx.resources, bmp)
}

fun newMap(ctx: Context) = MapView(ctx).apply {
    setMultiTouchControls(true); minZoomLevel = 3.0; maxZoomLevel = 19.0   // butun dunyo, tepadan ko'rinish
    zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
    isTilesScaledToDpi = false // ko'cha xaritasi tiniqroq ko'rinadi
    setTileSource(TileSourceFactory.MAPNIK); controller.setZoom(13.0)
    val hasLocation = ctx.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
        ctx.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
    val last = if (hasLocation) runCatching {
        val lm = ctx.getSystemService(LocationManager::class.java)
        lm.getLastKnownLocation(LocationManager.GPS_PROVIDER) ?: lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
    }.getOrNull() else null
    controller.setCenter(last?.let { GeoPoint(it.latitude, it.longitude) } ?: GeoPoint(0.0, 0.0))
}

fun addRoute(map: MapView, ctx: Context, route: JSONObject?) {
    val st = route?.getJSONArray("stops")?.list() ?: return
    map.overlays.add(Polyline().apply {
        setPoints(st.map { GeoPoint(it.getDouble("lat"), it.getDouble("lon")) })
        outlinePaint.color = android.graphics.Color.parseColor("#5EEAD4"); outlinePaint.strokeWidth = 12f
    })
    st.forEachIndexed { i, s ->
        map.overlays.add(Marker(map).apply {
            position = GeoPoint(s.getDouble("lat"), s.getDouble("lon")); title = s.getString("name") + if (s.optString("time").isNotBlank()) " · " + s.optString("time") else ""
            icon = pill(ctx, "${i + 1}", 0xFF0F766E.toInt())
        })
    }
}

fun postWait(route: Int, p: GeoPoint) {
    Thread { runCatching { Api.call("POST", "/passenger/wait", JSONObject()
        .put("route_id", route).put("lat", p.latitude).put("lon", p.longitude)) } }.start()
}

// ---------------- Ilova ----------------
@Composable fun App() {
    val ctx = LocalContext.current
    var role by remember { mutableStateOf<String?>(if (Api.token.isNotEmpty() && Api.role.isNotEmpty()) Api.role else null) }
    val out = { ctx.stopService(Intent(ctx, LocationService::class.java)); Api.logout(); role = null }
    when (role) {
        null -> Login { role = it }
        "admin" -> Admin(out)
        "driver" -> Driver(out)
        else -> Passenger(out)
    }
}

@Composable fun Login(onOk: (String) -> Unit) {
    val sc = rememberCoroutineScope()
    var u by remember { mutableStateOf("") }; var p by remember { mutableStateOf("") }
    var reg by remember { mutableStateOf(false) }; var driverReg by remember { mutableStateOf(false) }
    var busNumber by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var otp by remember { mutableStateOf("") }
    var verifyStep by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    Backdrop {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.Center) {
            Glass(Modifier.size(64.dp), 20.dp) { Icon(Icons.Rounded.DirectionsBus, null, tint = Accent, modifier = Modifier.align(Alignment.Center).size(34.dp)) }
            Spacer(Modifier.height(16.dp))
            Text("BusTracker", color = Color(0xFF10234B), fontSize = 32.sp, fontWeight = FontWeight.ExtraBold)
            Text("Avtobus harakati nazorati", color = Soft, fontSize = 15.sp)
            Spacer(Modifier.height(8.dp))
            Text("Avtobusingiz qayerdaligini real vaqtda kuzating", color = Color(0xFF10234B), fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(20.dp))
            Glass(Modifier.fillMaxWidth(), 30.dp) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GChip("Kirish", Icons.Rounded.Login, on = !reg) { reg = false; msg = "" }
                        GChip("Ro'yxatdan o'tish", Icons.Rounded.PersonAdd, on = reg) { reg = true; msg = "" }
                    }
                    if (reg) {
                        Text("Kim sifatida ro'yxatdan o'tasiz?", color = Color(0xFF10234B), fontWeight = FontWeight.Bold)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            GChip("Yo'lovchi", Icons.Rounded.People, on = !driverReg) { driverReg = false; msg = "" }
                            GChip("Haydovchi", Icons.Rounded.DirectionsBus, on = driverReg) { driverReg = true; msg = "" }
                        }
                    }
                    if (!verifyStep) {
                        GField(u, { u = it }, "Login", Icons.Rounded.Person)
                        GField(p, { p = it }, "Parol", Icons.Rounded.Lock, pass = true)
                        if (reg) GField(phone, { phone = it }, "Telefon raqam (+998)", Icons.Rounded.Phone)
                        if (reg && driverReg) GField(busNumber, { busNumber = it }, "Avtobus raqami", Icons.Rounded.DirectionsBus)
                        if (msg.isNotEmpty()) Text(msg, color = if (msg.contains("SMS yuborildi", true)) Accent else Color(0xFFFCA5A5))
                        GAction(
                            if (!reg) "Kirish" else if (driverReg) "Haydovchi arizasini boshlash" else "Ro'yxatdan o'tish",
                            enabled = !busy
                        ) {
                            sc.launch {
                                busy = true
                                runCatching {
                                    io {
                                        if (!reg) {
                                            Api.signIn(u.trim(), p, false)
                                        } else {
                                            if (phone.isBlank()) throw Exception("Telefon raqamni kiriting")
                                            if (driverReg && busNumber.isBlank()) throw Exception("Avtobus raqamini kiriting")
                                            Api.signIn(u.trim(), p, true)
                                            Api.sendPhoneOtp(phone)
                                            "otp_sent"
                                        }
                                    }
                                }.onSuccess { result ->
                                    if (result == "otp_sent") {
                                        verifyStep = true
                                        msg = "SMS yuborildi. 6 xonali tasdiqlash kodini kiriting."
                                    } else onOk(result)
                                }.onFailure { msg = it.message ?: "Xato" }
                                busy = false
                            }
                        }
                    } else {
                        Text("Telefon raqamingizga SMS kod yuborildi", color = Color.White, fontWeight = FontWeight.SemiBold)
                        Text(phone, color = Accent)
                        GField(otp, { otp = it.filter(Char::isDigit).take(6) }, "SMS tasdiqlash kodi", Icons.Rounded.Sms)
                        if (msg.isNotEmpty()) Text(msg, color = if (msg.contains("yuborildi", true)) Accent else Color(0xFFFCA5A5))
                        GAction("Kodni tasdiqlash", enabled = !busy) {
                            sc.launch {
                                busy = true
                                runCatching {
                                    io {
                                        val role = Api.verifyPhoneOtp(phone, otp)
                                        if (driverReg) {
                                            Api.call("POST", "/driver/request", JSONObject().put("bus_number", busNumber.trim()))
                                            Api.logout()
                                            "pending"
                                        } else role
                                    }
                                }.onSuccess { result ->
                                    if (result == "pending") {
                                        verifyStep = false; reg = false; driverReg = false
                                        busNumber = ""; phone = ""; p = ""; otp = ""
                                        msg = "Telefon tasdiqlandi. Haydovchilik arizasi admin tasdig'iga yuborildi."
                                    } else onOk(result)
                                }.onFailure { msg = it.message ?: "Kod noto'g'ri yoki muddati o'tgan" }
                                busy = false
                            }
                        }
                        Text("SMS kelmadimi? 60 soniyadan keyin qayta yuboring.", color = Soft, fontSize = 12.sp)
                        Text("Raqamni o'zgartirish", color = Accent, modifier = Modifier.clickable {
                            verifyStep = false; otp = ""; msg = ""; Api.logout()
                        }.padding(vertical = 6.dp))
                    }
                }
            }
        }
    }
}

@Composable fun RouteChips(routes: List<JSONObject>, sel: Int, enabled: Boolean = true, onSel: (Int) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        routes.forEach { r -> GChip(r.getString("name"), Icons.Rounded.DirectionsBus, sel == r.getInt("id"), enabled) { onSel(r.getInt("id")) } }
    }
}

@Composable fun Passenger(onLogout: () -> Unit) {
    val ctx = LocalContext.current
    val sc = rememberCoroutineScope()
    var routes by remember { mutableStateOf(listOf<JSONObject>()) }
    var sel by remember { mutableStateOf(0) }
    var sat by remember { mutableStateOf(false) }
    var myPt by remember { mutableStateOf<GeoPoint?>(null) }
    var q by remember { mutableStateOf("") }
    var info by remember { mutableStateOf("") }
    var eta by remember { mutableStateOf<String?>(null) }
    var etaSub by remember { mutableStateOf("") }
    var nBus by remember { mutableStateOf(0) }
    val map = remember { newMap(ctx) }

    fun search() { sc.launch {
        runCatching { io { Api.geocode(q) } }.onSuccess { r ->
            if (r != null) { map.controller.setZoom(15.0); map.controller.animateTo(GeoPoint(r.first, r.second)); info = "" }
            else { info = "Joy topilmadi" }
        }.onFailure { info = it.message ?: "Xato" }
    } }
    fun locate() {
        val lm = ctx.getSystemService(LocationManager::class.java)
        val l = try { lm.getLastKnownLocation(LocationManager.GPS_PROVIDER) ?: lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER) }
                catch (e: SecurityException) { null }
        if (l == null) { info = "GPS signali topilmadi. Ochiq joyda qayta urinib ko'ring"; return }
        val p = GeoPoint(l.latitude, l.longitude); myPt = p; info = ""
        map.controller.setZoom(16.0); map.controller.animateTo(p); postWait(sel, p)
    }
    val gps = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) { locate() } else { info = "GPS ruxsati berilmadi" }
    }
    LaunchedEffect(sat) { map.setTileSource(if (sat) SAT else TileSourceFactory.MAPNIK); map.invalidate() }
    LaunchedEffect(Unit) { gps.launch(Manifest.permission.ACCESS_FINE_LOCATION) }
    LaunchedEffect(Unit) {
        runCatching { routes = loadRoutes(); if (routes.isNotEmpty()) sel = routes[0].getInt("id") }.onFailure { info = it.message ?: "Xato" }
    }
    LaunchedEffect(sel) {
        while (true) {
            runCatching {
                val buses = io { (Api.call("GET", "/buses?route_id=$sel") as JSONArray).list() }
                map.overlays.clear()
                addRoute(map, ctx, routes.firstOrNull { it.getInt("id") == sel })
                val mp = myPt
                var bestMin = -1; var bestM = Double.MAX_VALUE; var bestBus = ""
                buses.forEach { b ->
                    val bp = GeoPoint(b.getDouble("lat"), b.getDouble("lon"))
                    map.overlays.add(Marker(map).apply {
                        position = bp; title = "Avtobus ${b.getString("bus_number")} · ${routes.firstOrNull { it.getInt("id") == sel }?.optString("name", "Marshrut") ?: "Marshrut"} · ${b.getInt("speed")} km/soat"
                        icon = pill(ctx, "🚌 ${b.getString("bus_number")}", 0xFFD97706.toInt())
                    })
                    if (mp != null) {
                        val m = bp.distanceToAsDouble(mp) * 1.3   // ko'cha bo'yicha taxminiy masofa
                        val min = ceil(m / (max(b.getInt("speed"), 15) / 3.6) / 60).toInt().coerceAtLeast(1)
                        if (m < bestM) { bestM = m; bestMin = min; bestBus = b.getString("bus_number") }
                    }
                }
                if (mp != null) map.overlays.add(Marker(map).apply { position = mp; title = "Siz shu yerdasiz"; icon = pill(ctx, "Siz", 0xFFEF4444.toInt()) })
                map.invalidate()
                nBus = buses.size
                eta = if (mp == null) null else if (bestMin < 0) "Avtobus kutilmoqda" else "~$bestMin daqiqada yetib keladi"
                etaSub = if (bestMin < 0) "" else "Avtobus $bestBus · ${"%.1f".format(bestM / 1000)} km uzoqlikda"
            }.onFailure { info = it.message ?: "Xato" }
            delay(5000)
        }
    }

    Box(Modifier.fillMaxSize()) {
        AndroidView({ map }, Modifier.fillMaxSize())
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Glass(Modifier.weight(1f).height(52.dp), 26.dp) {
                    TextField(q, { q = it }, Modifier.fillMaxSize(), singleLine = true,
                        placeholder = { Text("Dunyodagi istalgan joyni qidiring") },
                        leadingIcon = { Icon(Icons.Rounded.Search, null) },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { search() }),
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                            focusedTextColor = Color(0xFF10234B), unfocusedTextColor = Color(0xFF10234B), cursorColor = Accent,
                            focusedPlaceholderColor = Color(0xFF71829C), unfocusedPlaceholderColor = Color(0xFF71829C),
                            focusedLeadingIconColor = Accent, unfocusedLeadingIconColor = Color(0xFF71829C)))
                }
                GBtn(Icons.AutoMirrored.Rounded.Logout, "Chiqish") { onLogout() }
            }
            Spacer(Modifier.height(10.dp))
            RouteChips(routes, sel) { sel = it }
            Spacer(Modifier.weight(1f))
            Column(Modifier.align(Alignment.End), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                GBtn(Icons.Rounded.Layers, if (sat) "Oddiy xarita" else "Sputnik", on = sat) { sat = !sat }
                GBtn(Icons.Rounded.MyLocation, "Mening joylashuvim") { gps.launch(Manifest.permission.ACCESS_FINE_LOCATION) }
            }
            Spacer(Modifier.height(12.dp))
            Glass(Modifier.fillMaxWidth(), 30.dp) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (myPt == null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Place, null, tint = Accent, modifier = Modifier.size(28.dp)); Spacer(Modifier.width(12.dp))
                            Column {
                                Text("Qayerda turibsiz?", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                                Text("GPS tugmasini bosing — joylashuvingiz avtomatik aniqlanadi", color = Soft, fontSize = 13.sp)
                            }
                        }
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(eta ?: "", color = Accent, fontWeight = FontWeight.Bold, fontSize = 24.sp)
                                if (etaSub.isNotEmpty()) Text(etaSub, color = Soft)
                            }
                            IconButton({ myPt = null; Thread { runCatching { Api.call("DELETE", "/passenger/wait") } }.start() }) {
                                Icon(Icons.Rounded.Close, "Belgini olib tashlash", tint = Color(0xFF17315F))
                            }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.DirectionsBus, null, tint = Soft, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
                        Text("Yo'lda: $nBus ta avtobus", color = Soft, fontSize = 13.sp)
                    }
                    if (info.isNotEmpty()) Text(info, color = Color(0xFFFCA5A5), fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable fun Driver(onLogout: () -> Unit) {
    val ctx = LocalContext.current
    val sc = rememberCoroutineScope()
    var routes by remember { mutableStateOf(listOf<JSONObject>()) }
    var sel by remember { mutableStateOf(0) }
    var on by remember { mutableStateOf(false) }
    var sat by remember { mutableStateOf(false) }
    var cnt by remember { mutableStateOf(0) }
    var selfPoint by remember { mutableStateOf<GeoPoint?>(null) }
    var info by remember { mutableStateOf("Marshrutni tanlang") }
    val map = remember { newMap(ctx) }
    val svc = Intent(ctx, LocationService::class.java)
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        val allowed = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true || grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (allowed) {
            runCatching { ctx.startForegroundService(svc.putExtra("route_id", sel)); on = true; info = "GPS yoqildi — joylashuv yuborilmoqda" }
                .onFailure { info = it.message ?: "GPS xizmatini ishga tushirib bo'lmadi" }
        } else info = "GPS ruxsati berilmadi. Telefon sozlamalaridan ruxsat bering."
    }
    LaunchedEffect(sat) { map.setTileSource(if (sat) SAT else TileSourceFactory.MAPNIK); map.invalidate() }
    LaunchedEffect(Unit) { runCatching { routes = loadRoutes(); if (routes.isNotEmpty()) { sel = routes[0].getInt("id"); info = "Marshrut tanlandi" } else info = "Hozircha marshrut yo'q. Admin avval marshrut va bekatlarni qo'shsin." }.onFailure { info = it.message ?: "Marshrutlarni yuklashda xato" } }
    LaunchedEffect(sel) {
        if (sel == 0) return@LaunchedEffect
        while (true) {
            runCatching {
                val w = io { (Api.call("GET", "/waiting?route_id=$sel") as JSONArray).list() }
                val buses = io { (Api.call("GET", "/buses?route_id=$sel") as JSONArray).list() }
                map.overlays.clear()
                addRoute(map, ctx, routes.firstOrNull { it.getInt("id") == sel })
                w.forEach { p -> map.overlays.add(Marker(map).apply {
                    position = GeoPoint(p.getDouble("lat"), p.getDouble("lon")); title = "Yo'lovchi kutmoqda"
                    icon = pill(ctx, "Yo'lovchi", 0xFFF59E0B.toInt())
                }) }
                val mine = buses.firstOrNull { it.optString("driver_id") == Api.uid }
                if (mine != null) {
                    val pt = GeoPoint(mine.getDouble("lat"), mine.getDouble("lon")); selfPoint = pt
                    map.overlays.add(Marker(map).apply {
                        position = pt; title = "Sizning avtobusingiz · ${mine.optString("bus_number")}"
                        icon = pill(ctx, "MEN", 0xFF0D9488.toInt())
                    })
                } else if (on) info = "GPS yoqilgan, birinchi joylashuv kutilmoqda..."
                buses.filter { it.optString("driver_id") != Api.uid }.forEach { b ->
                    map.overlays.add(Marker(map).apply {
                        position = GeoPoint(b.getDouble("lat"), b.getDouble("lon")); title = "Avtobus ${b.optString("bus_number")}"
                        icon = pill(ctx, b.optString("bus_number", "BUS"), 0xFF2563EB.toInt())
                    })
                }
                cnt = w.size
                map.invalidate()
            }.onFailure { info = it.message ?: "Xaritani yangilashda xato" }
            delay(5000)
        }
    }
    Box(Modifier.fillMaxSize()) {
        AndroidView({ map }, Modifier.fillMaxSize())
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Glass(Modifier.weight(1f).height(52.dp), 22.dp) {
                    Column(Modifier.align(Alignment.CenterStart).padding(horizontal = 14.dp)) {
                        Text("Haydovchi xaritasi", color = Color.White, fontWeight = FontWeight.Bold)
                        Text(if (on) "GPS faol" else "GPS o'chiq", color = if (on) Accent else Soft, fontSize = 12.sp)
                    }
                }
                GBtn(Icons.Rounded.Layers, "Xarita turini almashtirish", on = sat) { sat = !sat }
                GBtn(Icons.AutoMirrored.Rounded.Logout, "Chiqish") { onLogout() }
            }
            Spacer(Modifier.height(10.dp))
            RouteChips(routes, sel, enabled = !on) { sel = it }
            Spacer(Modifier.weight(1f))
            if (selfPoint != null) {
                GBtn(Icons.Rounded.MyLocation, "Mening avtobusim joylashuvi") { map.controller.animateTo(selfPoint) }
                Spacer(Modifier.height(8.dp))
            }
            Glass(Modifier.fillMaxWidth(), 26.dp) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Groups, null, tint = Color(0xFFFBBF24), modifier = Modifier.size(26.dp)); Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Kutayotgan yo'lovchilar: $cnt", color = Color.White, fontWeight = FontWeight.Bold)
                            Text(if (on) "Joylashuvingiz xaritada ko'rsatilmoqda" else "Marshrutni tanlab GPS'ni yoqing", color = Soft, fontSize = 12.sp)
                        }
                        Surface(shape = CircleShape, color = if (on) Color(0xFF14532D) else Color(0xFF7F1D1D)) {
                            Text(if (on) "YOQILGAN" else "O'CHIQ", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp))
                        }
                    }
                    if (info.isNotEmpty()) Text(info, color = if (info.contains("xato", true) || info.contains("yo'q", true)) Color(0xFFFCA5A5) else Soft, fontSize = 12.sp)
                    GAction(if (on) "GPS'ni o'chirish · Smenani tugatish" else "GPS'ni yoqish · Smenani boshlash",
                        if (on) Icons.Rounded.Stop else Icons.Rounded.MyLocation, danger = on, enabled = sel != 0) {
                        if (on) { ctx.stopService(svc); on = false; info = "Smena tugatildi. GPS o'chirildi." }
                        else perm.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.POST_NOTIFICATIONS))
                    }
                }
            }
        }
    }
}

@Composable fun Stat(icon: ImageVector, n: Int, label: String, modifier: Modifier) {
    Glass(modifier, 22.dp) {
        Column(Modifier.padding(14.dp)) {
            Icon(icon, null, tint = Accent, modifier = Modifier.size(22.dp))
            Text("$n", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
            Text(label, color = Soft, fontSize = 12.sp)
        }
    }
}

@Composable fun Admin(onLogout: () -> Unit) {
    val sc = rememberCoroutineScope()
    var users by remember { mutableStateOf(listOf<JSONObject>()) }
    var requests by remember { mutableStateOf(listOf<JSONObject>()) }
    var routes by remember { mutableStateOf(listOf<JSONObject>()) }
    var tab by remember { mutableStateOf(0) }
    var msg by remember { mutableStateOf("") }
    var u by remember { mutableStateOf("") }; var p by remember { mutableStateOf("") }; var bn by remember { mutableStateOf("") }
    var rn by remember { mutableStateOf("") }; var st by remember { mutableStateOf("") }
    fun refresh() = sc.launch {
        runCatching {
            users = io { (Api.call("GET", "/admin/users") as JSONArray).list() }
            requests = io { (Api.call("GET", "/admin/driver-requests") as JSONObject).getJSONArray("requests").list() }
            routes = loadRoutes()
        }
            .onFailure { msg = it.message ?: "Xato" }
    }
    fun act(f: () -> Any) = sc.launch { msg = ""; runCatching { io(f) }.onFailure { msg = it.message ?: "Xato" }; refresh() }
    LaunchedEffect(Unit) { refresh() }
    Backdrop {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Boshqaruv paneli", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                    Text("Administrator", color = Soft)
                }
                GBtn(Icons.AutoMirrored.Rounded.Logout, "Chiqish") { onLogout() }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Stat(Icons.Rounded.DirectionsBus, users.count { it.getString("role") == "driver" }, "Haydovchilar", Modifier.weight(1f))
                Stat(Icons.Rounded.Groups, users.count { it.getString("role") == "passenger" }, "Yo'lovchilar", Modifier.weight(1f))
                Stat(Icons.Rounded.Place, routes.size, "Marshrutlar", Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GChip("Haydovchilar", Icons.Rounded.Person, tab == 0) { tab = 0; msg = "" }
                GChip("Marshrutlar", Icons.Rounded.Place, tab == 1) { tab = 1; msg = "" }
            }
            if (tab == 0) {
                Glass(Modifier.fillMaxWidth(), 28.dp) {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Yangi haydovchi", color = Color.White, fontWeight = FontWeight.Bold)
                        GField(u, { u = it }, "Login", Icons.Rounded.Person)
                        GField(p, { p = it }, "Parol", Icons.Rounded.Lock)
                        GField(bn, { bn = it }, "Avtobus raqami", Icons.Rounded.DirectionsBus)
                        if (msg.isNotEmpty()) Text(msg, color = Color(0xFFFCA5A5))
                        GAction("Haydovchi qo'shish", Icons.Rounded.Add) {
                            act { Api.call("POST", "/admin/drivers", JSONObject().put("username", u).put("password", p).put("bus_number", bn)) }
                        }
                    }
                }
                Glass(Modifier.fillMaxWidth(), 28.dp) {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Haydovchilik arizalari · ${requests.size}", color = Color.White, fontWeight = FontWeight.Bold)
                        if (requests.isEmpty()) Text("Kutilayotgan arizalar yo'q", color = Soft, fontSize = 13.sp)
                        requests.forEach { req ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text("Avtobus: ${req.optString("bus_number")}", color = Color.White)
                                    Text("Haydovchi: ${users.firstOrNull { it.optString("id") == req.optString("user_id") }?.optString("username") ?: req.optString("user_id").take(8)}", color = Soft, fontSize = 11.sp)
                                }
                                TextButton(onClick = { act {
                                    Api.call("POST", "/admin/driver-requests/${req.getString("id")}/approve")
                                } }) { Text("Tasdiqlash", color = Accent) }
                            }
                        }
                    }
                }
                Glass(Modifier.fillMaxWidth(), 28.dp) {
                    Column(Modifier.padding(18.dp)) {
                        Text("Foydalanuvchilar", color = Color.White, fontWeight = FontWeight.Bold)
                        users.forEach { r ->
                            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(if (r.getString("role") == "driver") Icons.Rounded.DirectionsBus else Icons.Rounded.Person, null, tint = Accent)
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(r.getString("username"), color = Color.White)
                                    Text(r.getString("role") + if (r.getString("bus_number").isNotEmpty()) " · avtobus " + r.getString("bus_number") else "", color = Soft, fontSize = 12.sp)
                                }
                                if (r.getString("role") != "admin") IconButton({ act { Api.call("DELETE", "/admin/users/${r.getString("id")}") } }) {
                                    Icon(Icons.Rounded.Delete, "O'chirish", tint = Color(0xFFF87171))
                                }
                            }
                        }
                    }
                }
            } else {
                Glass(Modifier.fillMaxWidth(), 28.dp) {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Yangi marshrut", color = Color.White, fontWeight = FontWeight.Bold)
                        GField(rn, { rn = it }, "Marshrut nomi (masalan 12)", Icons.Rounded.DirectionsBus)
                        GField(st, { st = it }, "Bekatlar: nom,lat,lon,vaqt (har qatorda)", Icons.Rounded.Place, lines = 4)
                        if (msg.isNotEmpty()) Text(msg, color = Color(0xFFFCA5A5))
                        GAction("Marshrut qo'shish", Icons.Rounded.Add) {
                            act {
                                val arr = JSONArray()
                                st.lines().filter { it.isNotBlank() }.forEach { l ->
                                    val x = l.split(",").map { it.trim() }
                                    arr.put(JSONObject().put("name", x[0]).put("lat", x[1].toDouble()).put("lon", x[2].toDouble()).put("time", x.getOrNull(3) ?: ""))
                                }
                                Api.call("POST", "/admin/routes", JSONObject().put("name", rn).put("stops", arr))
                            }
                        }
                    }
                }
                Glass(Modifier.fillMaxWidth(), 28.dp) {
                    Column(Modifier.padding(18.dp)) {
                        Text("Marshrutlar", color = Color.White, fontWeight = FontWeight.Bold)
                        routes.forEach { r ->
                            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.DirectionsBus, null, tint = Accent); Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text("${r.getString("name")}-marshrut", color = Color.White)
                                    Text("${r.getJSONArray("stops").length()} bekat", color = Soft, fontSize = 12.sp)
                                }
                                IconButton({ act { Api.call("DELETE", "/admin/routes/${r.getInt("id")}") } }) {
                                    Icon(Icons.Rounded.Delete, "O'chirish", tint = Color(0xFFF87171))
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}
