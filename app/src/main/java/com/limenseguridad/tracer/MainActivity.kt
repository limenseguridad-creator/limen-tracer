package com.limenseguridad.tracer

import android.accounts.AccountManager
import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.BitmapDrawable
import android.os.Bundle
import android.preference.PreferenceManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import io.socket.client.IO
import io.socket.client.Socket
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polygon
import org.osmdroid.views.overlay.Polyline

private val BgDark = Color(0xFF080B14)
private val CardDark = Color(0xFF111827)
private val AccentPurple = Color(0xFF6366F1)
private val GreenOk = Color(0xFF10B981)
private val AmberWarn = Color(0xFFF59E0B)
private val RedWarn = Color(0xFFEF4444)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Configuration.getInstance().load(applicationContext, PreferenceManager.getDefaultSharedPreferences(applicationContext))
        Configuration.getInstance().userAgentValue = packageName

        val api = ApiClient(applicationContext)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(background = BgDark, surface = CardDark, primary = AccentPurple)) {
                var loggedIn by remember { mutableStateOf(api.getToken() != null) }
                if (!loggedIn) {
                    LoginScreen(api = api, onLoggedIn = { loggedIn = true })
                } else {
                    MainScreen(api = api, onLogout = {
                        api.logout()
                        loggedIn = false
                    })
                }
            }
        }
    }
}

fun vehicleIcon(tipo: String): ImageVector {
    return when (tipo.lowercase()) {
        "moto", "motocicleta" -> Icons.Default.TwoWheeler
        "camion", "camión", "truck" -> Icons.Default.LocalShipping
        "camioneta", "utilitario", "van" -> Icons.Default.AirportShuttle
        "bici", "bicicleta" -> Icons.Default.PedalBike
        else -> Icons.Default.DirectionsCar
    }
}

fun vehicleEmoji(tipo: String): String {
    return when (tipo.lowercase()) {
        "moto", "motocicleta" -> "🏍"
        "camion", "camión", "truck" -> "🚛"
        "camioneta", "utilitario", "van" -> "🚐"
        "bici", "bicicleta" -> "🚲"
        else -> "🚗"
    }
}

fun vehicleStatusColor(v: Vehicle): Int {
    return when {
        v.alertaActiva || v.corteMotor -> android.graphics.Color.parseColor("#EF4444")
        !v.online -> android.graphics.Color.parseColor("#64748B")
        v.velocidad > 2 -> android.graphics.Color.parseColor("#10B981")
        else -> android.graphics.Color.parseColor("#F59E0B")
    }
}

fun createVehicleMarkerDrawable(context: Context, v: Vehicle): BitmapDrawable {
    val size = 96
    val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = vehicleStatusColor(v) }
    val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = 5f
    }
    canvas.drawCircle(size / 2f, size / 2f, 38f, bgPaint)
    canvas.drawCircle(size / 2f, size / 2f, 38f, borderPaint)

    val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 42f
        textAlign = Paint.Align.CENTER
    }
    val yPos = size / 2f - (textPaint.descent() + textPaint.ascent()) / 2f
    canvas.drawText(vehicleEmoji(v.tipo), size / 2f, yPos, textPaint)
    return BitmapDrawable(context.resources, bmp)
}

@Composable
fun LoginScreen(api: ApiClient, onLoggedIn: () -> Unit) {
    val scope = rememberCoroutineScope()
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }

    val googlePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val pickedEmail = result.data?.getStringExtra(AccountManager.KEY_ACCOUNT_NAME)
            if (!pickedEmail.isNullOrBlank()) {
                loading = true
                error = null
                scope.launch {
                    val res = api.loginWithGoogle(pickedEmail.trim())
                    loading = false
                    res.onSuccess { onLoggedIn() }.onFailure { error = it.message }
                }
            }
        }
    }

    Box(
        modifier = Modifier.fillMaxSize().background(BgDark).padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Card(
            colors = CardDefaults.cardColors(containerColor = CardDark),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Image(
                    painter = painterResource(id = R.drawable.limen_logo),
                    contentDescription = "Limen Tracer",
                    modifier = Modifier.size(84.dp).clip(RoundedCornerShape(16.dp))
                )
                Text("LIMEN TRACER", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.White)
                Text("Monitoreo GPS en tiempo real", fontSize = 13.sp, color = Color(0xFF94A3B8))

                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    label = { Text("Email") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Contraseña") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )

                if (error != null) {
                    Text(error!!, color = RedWarn, fontSize = 13.sp)
                }

                Button(
                    onClick = {
                        loading = true
                        error = null
                        scope.launch {
                            val res = api.login(email.trim(), password)
                            loading = false
                            res.onSuccess { onLoggedIn() }.onFailure { error = it.message }
                        }
                    },
                    enabled = !loading && email.isNotBlank() && password.isNotBlank(),
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Text(if (loading) "Ingresando..." else "Ingresar")
                }

                Text("— o —", fontSize = 12.sp, color = Color(0xFF64748B))

                OutlinedButton(
                    onClick = {
                        val intent = AccountManager.newChooseAccountIntent(
                            null, null, arrayOf("com.google"), null, null, null, null
                        )
                        googlePickerLauncher.launch(intent)
                    },
                    enabled = !loading,
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    colors = ButtonDefaults.outlinedButtonColors(containerColor = Color.White, contentColor = Color.Black)
                ) {
                    Text("G  Ingresar con Google", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(api: ApiClient, onLogout: () -> Unit) {
    val scope = rememberCoroutineScope()
    val canManage = remember { api.canManageFleet() }
    var tab by remember { mutableIntStateOf(0) } // 0 = Mapa, 1 = Vehiculos, 2 = Alertas, 3 = Zonas, 4 = Mas
    var vehicles by remember { mutableStateOf<List<Vehicle>>(emptyList()) }
    var alerts by remember { mutableStateOf<List<GpsAlert>>(emptyList()) }
    var geofences by remember { mutableStateOf<List<Geofence>>(emptyList()) }
    var drivers by remember { mutableStateOf<List<Driver>>(emptyList()) }
    var routePoints by remember { mutableStateOf<List<RoutePoint>>(emptyList()) }
    var playbackIdx by remember { mutableIntStateOf(-1) }
    var isPlaying by remember { mutableStateOf(false) }
    var routeDate by remember { mutableStateOf(java.text.SimpleDateFormat("dd-MM-yyyy", java.util.Locale.US).format(java.util.Date())) }
    var historialPermitido by remember { mutableStateOf(false) }
    var historialEventos by remember { mutableStateOf<List<GpsHistoryEvent>>(emptyList()) }
    var selectedVehicle by remember { mutableStateOf<Vehicle?>(null) }
    var statusMsg by remember { mutableStateOf<String?>(null) }

    suspend fun refreshData() {
        api.getVehicles().onSuccess { list ->
            vehicles = list
            if (selectedVehicle != null) {
                selectedVehicle = list.find { it.imei == selectedVehicle!!.imei }
            }
        }.onFailure { if (it.message == "401") onLogout() }
        api.getAlerts().onSuccess { alerts = it }
        api.getGeofences().onSuccess { geofences = it }
        api.getDrivers().onSuccess { drivers = it }
        val perm = api.getHistorialPermiso()
        historialPermitido = perm
        if (perm) {
            api.getHistorialEventos().onSuccess { historialEventos = it }
        }
    }

    // Real-time Socket.io + fallback polling
    DisposableEffect(Unit) {
        val tok = api.getToken()
        var socket: Socket? = null
        if (!tok.isNullOrBlank()) {
            try {
                val opts = IO.Options().apply {
                    auth = mapOf("token" to tok)
                    reconnection = true
                }
                socket = IO.socket("https://gps.limenseguridad.com", opts)
                socket.on("posicion") { args ->
                    val data = args.firstOrNull() as? JSONObject ?: return@on
                    val imei = data.optString("imei")
                    if (imei.isNotBlank()) {
                        vehicles = vehicles.map { v ->
                            if (v.imei == imei) {
                                v.copy(
                                    online = true,
                                    lat = if (data.isNull("lat")) v.lat else data.optDouble("lat"),
                                    lng = if (data.isNull("lng")) v.lng else data.optDouble("lng"),
                                    velocidad = data.optDouble("velocidad", v.velocidad),
                                    acc = if (data.has("acc")) data.optInt("acc", 0) == 1 else v.acc
                                )
                            } else v
                        }
                    }
                }
                socket.on("offline") { args ->
                    val imei = args.firstOrNull()?.toString() ?: return@on
                    vehicles = vehicles.map { v -> if (v.imei == imei) v.copy(online = false) else v }
                }
                socket.on("alerta") {
                    scope.launch { api.getAlerts().onSuccess { alerts = it } }
                }
                socket.connect()
            } catch (_: Exception) {}
        }
        onDispose {
            try { socket?.disconnect(); socket?.off() } catch (_: Exception) {}
        }
    }

    LaunchedEffect(isPlaying, routePoints) {
        if (isPlaying && routePoints.isNotEmpty()) {
            if (playbackIdx < 0 || playbackIdx >= routePoints.lastIndex) playbackIdx = 0
            while (isPlaying && playbackIdx < routePoints.lastIndex) {
                delay(450)
                playbackIdx++
            }
            isPlaying = false
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            refreshData()
            delay(15000)
        }
    }

    Scaffold(
        containerColor = BgDark,
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Image(
                            painter = painterResource(id = R.drawable.limen_logo),
                            contentDescription = null,
                            modifier = Modifier.size(32.dp).clip(RoundedCornerShape(8.dp))
                        )
                        Column {
                            Text("LIMEN TRACER", fontSize = 17.sp, fontWeight = FontWeight.Bold)
                            val onlineCount = vehicles.count { it.online }
                            Text("$onlineCount online · ${vehicles.size} equipos", fontSize = 11.sp, color = Color(0xFF94A3B8))
                        }
                    }
                },
                actions = {
                    IconButton(onClick = { scope.launch { refreshData() } }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Actualizar")
                    }
                    IconButton(onClick = onLogout) {
                        Icon(Icons.Default.ExitToApp, contentDescription = "Salir")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = CardDark)
            )
        },
        bottomBar = {
            NavigationBar(containerColor = CardDark) {
                NavigationBarItem(
                    selected = tab == 0,
                    onClick = { tab = 0 },
                    icon = { Icon(Icons.Default.Map, null) },
                    label = { Text("Mapa") }
                )
                NavigationBarItem(
                    selected = tab == 1,
                    onClick = { tab = 1 },
                    icon = { Icon(Icons.Default.DirectionsCar, null) },
                    label = { Text("Vehículos") }
                )
                NavigationBarItem(
                    selected = tab == 2,
                    onClick = { tab = 2 },
                    icon = { Icon(Icons.Default.Notifications, null) },
                    label = { Text("Alertas") }
                )
                NavigationBarItem(
                    selected = tab == 3,
                    onClick = { tab = 3 },
                    icon = { Icon(Icons.Default.Place, null) },
                    label = { Text("Zonas") }
                )
                NavigationBarItem(
                    selected = tab == 4,
                    onClick = { tab = 4 },
                    icon = { Icon(Icons.Default.Menu, null) },
                    label = { Text("Más") }
                )
            }
        }
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            when (tab) {
                0 -> MapTab(
                    vehicles = vehicles,
                    geofences = geofences,
                    routePoints = routePoints,
                    playbackIdx = playbackIdx,
                    selected = selectedVehicle,
                    onSelect = { selectedVehicle = it; routePoints = emptyList(); playbackIdx = -1; isPlaying = false }
                )
                1 -> VehiclesTab(vehicles = vehicles, onSelect = {
                    selectedVehicle = it
                    routePoints = emptyList()
                    playbackIdx = -1
                    isPlaying = false
                    tab = 0
                })
                2 -> AlertsTab(
                    alerts = alerts,
                    historialPermitido = historialPermitido,
                    historialEventos = historialEventos,
                    onMarkAllRead = {
                        scope.launch {
                            if (api.marcarAlertasLeidas()) refreshData()
                        }
                    },
                    onRefreshHistory = {
                        scope.launch {
                            api.getHistorialEventos().onSuccess { historialEventos = it }
                        }
                    }
                )
                3 -> ZonesTab(
                    geofences = geofences,
                    canManage = canManage,
                    defaultLat = selectedVehicle?.lat ?: vehicles.firstOrNull { it.lat != null }?.lat ?: -31.6107,
                    defaultLng = selectedVehicle?.lng ?: vehicles.firstOrNull { it.lng != null }?.lng ?: -60.6973,
                    onSelect = { tab = 0 },
                    onCreateZone = { nom, lat, lng, rad ->
                        scope.launch {
                            api.createGeofence(nom, lat, lng, rad).onSuccess {
                                api.getGeofences().onSuccess { geofences = it }
                            }
                        }
                    },
                    onDeleteZone = { id ->
                        scope.launch {
                            if (api.deleteGeofence(id)) {
                                api.getGeofences().onSuccess { geofences = it }
                            }
                        }
                    }
                )
                4 -> MoreTab(
                    api = api,
                    canManage = canManage,
                    vehicles = vehicles,
                    drivers = drivers,
                    onRefreshDrivers = {
                        scope.launch { api.getDrivers().onSuccess { drivers = it } }
                    }
                )
            }

            if (selectedVehicle != null && tab == 0) {
                // Botones flotantes arriba a la izquierda sobre el mapa (nunca tapados por el panel inferior)
                val v = selectedVehicle!!
                val is403 = v.protocolo == "coban403"
                Row(
                    modifier = Modifier.align(Alignment.TopStart).padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FloatingActionButton(
                        onClick = {
                            scope.launch {
                                statusMsg = "Enviando Armar..."
                                statusMsg = api.sendCommand(v.imei, if (is403) "L" else "111").getOrElse { it.message ?: "Error" }
                            }
                        },
                        containerColor = GreenOk,
                        contentColor = Color.Black,
                        modifier = Modifier.size(44.dp)
                    ) { Icon(Icons.Default.Lock, contentDescription = "Armar", modifier = Modifier.size(20.dp)) }

                    FloatingActionButton(
                        onClick = {
                            scope.launch {
                                statusMsg = "Enviando Desarmar..."
                                statusMsg = api.sendCommand(v.imei, if (is403) "M" else "112").getOrElse { it.message ?: "Error" }
                            }
                        },
                        containerColor = Color(0xFF475569),
                        contentColor = Color.White,
                        modifier = Modifier.size(44.dp)
                    ) { Icon(Icons.Default.LockOpen, contentDescription = "Desarmar", modifier = Modifier.size(20.dp)) }

                    FloatingActionButton(
                        onClick = {
                            scope.launch {
                                statusMsg = "Enviando Corte..."
                                statusMsg = api.sendCommand(v.imei, if (is403) "J" else "109").getOrElse { it.message ?: "Error" }
                            }
                        },
                        containerColor = RedWarn,
                        contentColor = Color.White,
                        modifier = Modifier.size(44.dp)
                    ) { Icon(Icons.Default.FlashOff, contentDescription = "Cortar Motor", modifier = Modifier.size(20.dp)) }

                    FloatingActionButton(
                        onClick = {
                            scope.launch {
                                statusMsg = "Enviando Restaurar..."
                                statusMsg = api.sendCommand(v.imei, if (is403) "K" else "110").getOrElse { it.message ?: "Error" }
                            }
                        },
                        containerColor = Color(0xFF3B82F6),
                        contentColor = Color.White,
                        modifier = Modifier.size(44.dp)
                    ) { Icon(Icons.Default.FlashOn, contentDescription = "Restaurar Motor", modifier = Modifier.size(20.dp)) }
                }

                VehicleControlSheet(
                    vehicle = v,
                    canManage = canManage,
                    statusMsg = statusMsg,
                    routePoints = routePoints,
                    routeDate = routeDate,
                    playbackIdx = playbackIdx,
                    isPlaying = isPlaying,
                    onRouteDateChange = { routeDate = it },
                    onClose = { selectedVehicle = null; statusMsg = null; routePoints = emptyList(); playbackIdx = -1; isPlaying = false },
                    onToggleRoute = {
                        if (routePoints.isNotEmpty()) {
                            routePoints = emptyList(); playbackIdx = -1; isPlaying = false
                        } else {
                            scope.launch {
                                val apiDate = try {
                                    val p = routeDate.trim().split("-", "/")
                                    if (p.size == 3 && p[2].length == 4) "${p[2]}-${p[1].padStart(2,'0')}-${p[0].padStart(2,'0')}" else routeDate
                                } catch (_: Exception) { routeDate }
                                statusMsg = "Cargando recorrido ($routeDate)..."
                                api.getRouteByDate(v.id, apiDate).onSuccess { pts ->
                                    routePoints = pts
                                    playbackIdx = if (pts.isNotEmpty()) 0 else -1
                                    isPlaying = false
                                    statusMsg = if (pts.isEmpty()) "Sin recorrido para $routeDate" else "${pts.size} puntos cargados"
                                }.onFailure { statusMsg = it.message ?: "Error cargando recorrido" }
                            }
                        }
                    },
                    onPlayPause = { isPlaying = !isPlaying },
                    onSeek = { idx -> isPlaying = false; playbackIdx = idx },
                    onUpdateVehicle = { nom, pat, tipo ->
                        scope.launch {
                            statusMsg = "Guardando..."
                            api.updateVehicle(v.id, nom, pat, tipo, v.protocolo).onSuccess {
                                statusMsg = "Vehículo actualizado"
                                refreshData()
                            }.onFailure { statusMsg = it.message ?: "Error al guardar" }
                        }
                    },
                    onCommand = { cmd ->
                        scope.launch {
                            statusMsg = "Enviando comando..."
                            val res = api.sendCommand(v.imei, cmd)
                            statusMsg = res.getOrElse { it.message ?: "Error" }
                        }
                    }
                )
            }
        }
    }
}

@Composable
fun MapTab(
    vehicles: List<Vehicle>,
    geofences: List<Geofence>,
    routePoints: List<RoutePoint>,
    playbackIdx: Int,
    selected: Vehicle?,
    onSelect: (Vehicle) -> Unit
) {
    val context = LocalContext.current
    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = {
            MapView(context).apply {
                setTileSource(TileSourceFactory.MAPNIK)
                setMultiTouchControls(true)
                controller.setZoom(13.0)
                controller.setCenter(GeoPoint(-31.6107, -60.6973))
            }
        },
        update = { map ->
            map.overlays.clear()

            // Geocercas / Zonas
            geofences.forEach { g ->
                val baseColor = try { android.graphics.Color.parseColor(g.color) } catch (_: Exception) { android.graphics.Color.parseColor("#6366F1") }
                val fillCol = android.graphics.Color.argb(45, android.graphics.Color.red(baseColor), android.graphics.Color.green(baseColor), android.graphics.Color.blue(baseColor))
                val poly = Polygon(map).apply {
                    title = g.nombre
                    fillPaint.color = fillCol
                    outlinePaint.color = baseColor
                    outlinePaint.strokeWidth = 3f
                    points = if (g.tipo == "poligono" && g.points.isNotEmpty()) {
                        g.points.map { GeoPoint(it.first, it.second) }
                    } else if (g.lat != null && g.lng != null) {
                        Polygon.pointsAsCircle(GeoPoint(g.lat, g.lng), g.radio)
                    } else emptyList()
                }
                if (poly.points.isNotEmpty()) map.overlays.add(poly)
            }

            // Recorrido del vehículo seleccionado
            if (routePoints.size >= 2) {
                val line = Polyline(map).apply {
                    outlinePaint.color = android.graphics.Color.parseColor("#38BDF8")
                    outlinePaint.strokeWidth = 7f
                    setPoints(routePoints.map { GeoPoint(it.lat, it.lng) })
                }
                map.overlays.add(line)
            }
            if (playbackIdx in routePoints.indices) {
                val pt = routePoints[playbackIdx]
                val playMarker = Marker(map).apply {
                    position = GeoPoint(pt.lat, pt.lng)
                    title = "${pt.velocidad.toInt()} km/h · ${pt.fecha.take(19).replace("T", " ")}"
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                }
                map.overlays.add(playMarker)
                map.controller.animateTo(GeoPoint(pt.lat, pt.lng))
            }

            // Marcadores de vehículos
            vehicles.filter { it.lat != null && it.lng != null }.forEach { v ->
                val marker = Marker(map).apply {
                    position = GeoPoint(v.lat!!, v.lng!!)
                    title = "${v.nombre} (${v.velocidad.toInt()} km/h)"
                    icon = createVehicleMarkerDrawable(context, v)
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                    setOnMarkerClickListener { _, _ ->
                        onSelect(v)
                        true
                    }
                }
                map.overlays.add(marker)
            }
            if (selected?.lat != null && selected.lng != null) {
                map.controller.animateTo(GeoPoint(selected.lat, selected.lng))
            }
            map.invalidate()
        }
    )
}

@Composable
fun VehiclesTab(vehicles: List<Vehicle>, onSelect: (Vehicle) -> Unit) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(vehicles, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) vehicles
        else vehicles.filter {
            it.nombre.lowercase().contains(q) || it.imei.lowercase().contains(q) || it.patente.lowercase().contains(q)
        }
    }
    Column(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Buscar vehículo, IMEI o patente...") },
            leadingIcon = { Icon(Icons.Default.Search, null) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        LazyColumn(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(filtered) { v ->
                val stColor = Color(vehicleStatusColor(v))
                Card(
                    colors = CardDefaults.cardColors(containerColor = CardDark),
                    modifier = Modifier.fillMaxWidth().clickable { onSelect(v) }
                ) {
                    Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier.size(38.dp).clip(CircleShape).background(stColor.copy(alpha = 0.2f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(vehicleIcon(v.tipo), contentDescription = v.tipo, tint = stColor, modifier = Modifier.size(20.dp))
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(v.nombre, fontWeight = FontWeight.Bold, color = Color.White)
                            Text("${v.imei}${if (v.patente.isNotBlank()) " · ${v.patente}" else ""}", fontSize = 12.sp, color = Color(0xFF94A3B8))
                        }
                        Text(
                            if (v.online) "${v.velocidad.toInt()} km/h" else "Offline",
                            color = stColor,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ZonesTab(
    geofences: List<Geofence>,
    canManage: Boolean,
    defaultLat: Double,
    defaultLng: Double,
    onSelect: (Geofence) -> Unit,
    onCreateZone: (String, Double, Double, Double) -> Unit,
    onDeleteZone: (Int) -> Unit
) {
    var showNew by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    var newRadius by remember { mutableStateOf("250") }

    Column(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (canManage) {
            Button(onClick = { showNew = !showNew }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.AddLocationAlt, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (showNew) "Cancelar" else "Nueva Zona (Círculo)")
            }
        }

        if (showNew) {
            Card(colors = CardDefaults.cardColors(containerColor = CardDark), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = newName, onValueChange = { newName = it }, label = { Text("Nombre de la zona") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = newRadius, onValueChange = { newRadius = it }, label = { Text("Radio (metros)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Text("Centro: ${"%.5f".format(defaultLat)}, ${"%.5f".format(defaultLng)}", fontSize = 11.sp, color = Color(0xFF94A3B8))
                    Button(
                        onClick = {
                            val r = newRadius.toDoubleOrNull() ?: 250.0
                            if (newName.isNotBlank()) {
                                onCreateZone(newName.trim(), defaultLat, defaultLng, r)
                                newName = ""
                                showNew = false
                            }
                        },
                        enabled = newName.isNotBlank(),
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Guardar Zona") }
                }
            }
        }

        if (geofences.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No hay zonas / geocercas configuradas", color = Color(0xFF94A3B8))
            }
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(geofences) { g ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = CardDark),
                        modifier = Modifier.fillMaxWidth().clickable { onSelect(g) }
                    ) {
                        Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Place, contentDescription = null, tint = AccentPurple)
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(g.nombre, fontWeight = FontWeight.Bold, color = Color.White)
                                Text(
                                    if (g.tipo == "poligono") "Polígono (${g.points.size} puntos)" else "Círculo · Radio ${g.radio.toInt()} m",
                                    fontSize = 12.sp,
                                    color = Color(0xFF94A3B8)
                                )
                            }
                            Text("Ver", color = AccentPurple, fontSize = 12.sp)
                            if (canManage) {
                                IconButton(onClick = { onDeleteZone(g.id) }) {
                                    Icon(Icons.Default.Delete, contentDescription = "Eliminar", tint = RedWarn, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AlertsTab(
    alerts: List<GpsAlert>,
    historialPermitido: Boolean,
    historialEventos: List<GpsHistoryEvent>,
    onMarkAllRead: () -> Unit,
    onRefreshHistory: () -> Unit
) {
    var subTab by remember { mutableIntStateOf(0) } // 0 = Alertas, 1 = Historial
    Column(modifier = Modifier.fillMaxSize()) {
        if (historialPermitido) {
            Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { subTab = 0 },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = if (subTab == 0) AccentPurple else CardDark)
                ) { Text("Alertas (${alerts.count { !it.leida }})") }
                Button(
                    onClick = { subTab = 1; onRefreshHistory() },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = if (subTab == 1) AccentPurple else CardDark)
                ) { Text("Historial") }
            }
        }

        if (subTab == 0) {
            if (alerts.any { !it.leida }) {
                TextButton(onClick = onMarkAllRead, modifier = Modifier.align(Alignment.End).padding(horizontal = 12.dp)) {
                    Text("Marcar todas como leídas", color = AccentPurple, fontSize = 12.sp)
                }
            }
            LazyColumn(modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(alerts) { a ->
                    Card(colors = CardDefaults.cardColors(containerColor = CardDark), modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                                Text(a.tipo.uppercase(), fontWeight = FontWeight.Bold, color = RedWarn, fontSize = 12.sp)
                                Text(a.fecha.take(16).replace("T", " "), fontSize = 11.sp, color = Color(0xFF94A3B8))
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(a.dispositivo, color = Color.White, fontWeight = FontWeight.SemiBold)
                            if (a.mensaje.isNotBlank()) Text(a.mensaje, color = Color(0xFFCBD5E1), fontSize = 13.sp)
                        }
                    }
                }
            }
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(historialEventos) { ev ->
                    Card(colors = CardDefaults.cardColors(containerColor = CardDark), modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                                Text(ev.tipo.uppercase(), fontWeight = FontWeight.Bold, color = AccentPurple, fontSize = 11.sp)
                                Text(ev.fecha.take(19).replace("T", " "), fontSize = 11.sp, color = Color(0xFF94A3B8))
                            }
                            Text(if (ev.vehiculoNombre.isNotBlank()) "${ev.vehiculoNombre} (${ev.imei})" else ev.imei, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            if (ev.detalle.isNotBlank()) Text(ev.detalle, color = Color(0xFFCBD5E1), fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun MoreTab(
    api: ApiClient,
    canManage: Boolean,
    vehicles: List<Vehicle>,
    drivers: List<Driver>,
    onRefreshDrivers: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var sub by remember { mutableIntStateOf(if (canManage) 0 else 1) } // 0 = Conductores, 1 = Reportes
    var newDriverName by remember { mutableStateOf("") }
    var newDriverPhone by remember { mutableStateOf("") }
    var repFecha by remember { mutableStateOf(java.text.SimpleDateFormat("dd-MM-yyyy", java.util.Locale.US).format(java.util.Date())) }
    var repVehicle by remember { mutableStateOf(vehicles.firstOrNull()) }
    var repSummary by remember { mutableStateOf<ReportSummary?>(null) }
    var repLoading by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (canManage) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = { sub = 0 },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = if (sub == 0) AccentPurple else CardDark)
                ) { Text("Conductores (${drivers.size})") }
                Button(
                    onClick = { sub = 1 },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = if (sub == 1) AccentPurple else CardDark)
                ) { Text("Reportes") }
            }
        }

        if (sub == 0) {
            Card(colors = CardDefaults.cardColors(containerColor = CardDark), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = newDriverName, onValueChange = { newDriverName = it }, label = { Text("Nombre conductor") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = newDriverPhone, onValueChange = { newDriverPhone = it }, label = { Text("Teléfono") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Button(
                        onClick = {
                            if (newDriverName.isNotBlank()) {
                                scope.launch {
                                    if (api.createDriver(newDriverName.trim(), newDriverPhone.trim())) {
                                        newDriverName = ""; newDriverPhone = ""
                                        onRefreshDrivers()
                                    }
                                }
                            }
                        },
                        enabled = newDriverName.isNotBlank(),
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("+ Agregar Conductor") }
                }
            }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(drivers) { d ->
                    Card(colors = CardDefaults.cardColors(containerColor = CardDark), modifier = Modifier.fillMaxWidth()) {
                        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Person, null, tint = AccentPurple)
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(d.nombre, fontWeight = FontWeight.Bold, color = Color.White)
                                if (d.telefono.isNotBlank()) Text(d.telefono, fontSize = 12.sp, color = Color(0xFF94A3B8))
                            }
                            IconButton(onClick = {
                                scope.launch { if (api.deleteDriver(d.id)) onRefreshDrivers() }
                            }) { Icon(Icons.Default.Delete, null, tint = RedWarn, modifier = Modifier.size(18.dp)) }
                        }
                    }
                }
            }
        } else {
            val vSel = repVehicle ?: vehicles.firstOrNull()
            OutlinedTextField(
                value = repFecha,
                onValueChange = { repFecha = it },
                label = { Text("Fecha (DD-MM-AAAA)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            if (vSel != null) {
                Text("Vehículo: ${vSel.nombre} (${vSel.imei})", fontSize = 13.sp, color = Color.White)
                Button(
                    onClick = {
                        repLoading = true
                        val iso = try {
                            val p = repFecha.trim().split("-", "/")
                            if (p.size == 3 && p[2].length == 4) "${p[2]}-${p[1].padStart(2,'0')}-${p[0].padStart(2,'0')}" else repFecha
                        } catch (_: Exception) { repFecha }
                        scope.launch {
                            api.getReportSummary(vSel.id, iso).onSuccess { repSummary = it }
                            repLoading = false
                        }
                    },
                    enabled = !repLoading,
                    modifier = Modifier.fillMaxWidth()
                ) { Text(if (repLoading) "Consultando..." else "Consultar Reporte") }
            }
            if (repSummary != null) {
                Card(colors = CardDefaults.cardColors(containerColor = CardDark), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Distancia recorrida: ${repSummary!!.distKm} km", color = Color.White, fontWeight = FontWeight.Bold)
                        Text("Velocidad máxima: ${repSummary!!.maxVel} km/h", color = Color(0xFFCBD5E1))
                        Text("Visitas / paradas registradas: ${repSummary!!.visitasCount}", color = Color(0xFFCBD5E1))
                    }
                }
            }
        }
    }
}

@Composable
fun VehicleControlSheet(
    vehicle: Vehicle,
    canManage: Boolean,
    statusMsg: String?,
    routePoints: List<RoutePoint>,
    routeDate: String,
    playbackIdx: Int,
    isPlaying: Boolean,
    onRouteDateChange: (String) -> Unit,
    onClose: () -> Unit,
    onToggleRoute: () -> Unit,
    onPlayPause: () -> Unit,
    onSeek: (Int) -> Unit,
    onUpdateVehicle: (String, String, String) -> Unit,
    onCommand: (String) -> Unit
) {
    var sheetTab by remember { mutableIntStateOf(0) } // 0 = Info, 1 = CMDs, 2 = Editar
    var editNombre by remember(vehicle.id) { mutableStateOf(vehicle.nombre) }
    var editPatente by remember(vehicle.id) { mutableStateOf(vehicle.patente) }
    var editTipo by remember(vehicle.id) { mutableStateOf(vehicle.tipo) }
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        Card(
            colors = CardDefaults.cardColors(containerColor = CardDark),
            shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(vehicle.nombre, fontWeight = FontWeight.Bold, fontSize = 17.sp, color = Color.White)
                        Text("${vehicle.imei}${if (vehicle.patente.isNotBlank()) " · ${vehicle.patente}" else ""}", fontSize = 12.sp, color = Color(0xFF94A3B8))
                    }
                    IconButton(onClick = onClose) { Icon(Icons.Default.Close, null) }
                }

                TabRow(selectedTabIndex = sheetTab, containerColor = Color.Transparent, contentColor = AccentPurple) {
                    Tab(selected = sheetTab == 0, onClick = { sheetTab = 0 }, text = { Text("INFO") })
                    Tab(selected = sheetTab == 1, onClick = { sheetTab = 1 }, text = { Text("CMDs") })
                    if (canManage) {
                        Tab(selected = sheetTab == 2, onClick = { sheetTab = 2 }, text = { Text("EDITAR") })
                    }
                }

                if (sheetTab == 0) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Estado: ${if (vehicle.online) "Online" else "Offline"} · Velocidad: ${vehicle.velocidad.toInt()} km/h", fontSize = 13.sp, color = Color.White)
                        Text("Motor (ACC): ${if (vehicle.acc) "Encendido" else "Apagado"} · Alarma: ${if (vehicle.armado) "Armada" else "Desarmada"}", fontSize = 13.sp, color = Color(0xFFCBD5E1))
                        Text("Corte Motor: ${if (vehicle.corteMotor) "ACTIVO" else "Normal"}${if (vehicle.bateria.isNotBlank()) " · Batería: ${vehicle.bateria}" else ""}", fontSize = 13.sp, color = Color(0xFFCBD5E1))
                        Spacer(Modifier.height(4.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = routeDate,
                                onValueChange = onRouteDateChange,
                                label = { Text("Fecha (DD-MM-AAAA)") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            Button(onClick = onToggleRoute) {
                                Text(if (routePoints.isNotEmpty()) "Ocultar" else "Recorrido")
                            }
                        }
                        if (routePoints.isNotEmpty()) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                IconButton(onClick = onPlayPause) {
                                    Icon(if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, null, tint = AccentPurple)
                                }
                                Slider(
                                    value = playbackIdx.coerceAtLeast(0).toFloat(),
                                    onValueChange = { onSeek(it.toInt()) },
                                    valueRange = 0f..(routePoints.lastIndex.coerceAtLeast(1)).toFloat(),
                                    modifier = Modifier.weight(1f)
                                )
                                Text("${playbackIdx + 1}/${routePoints.size}", fontSize = 11.sp, color = Color(0xFF94A3B8))
                            }
                        }
                    }
                } else if (sheetTab == 1) {
                    val is403 = vehicle.protocolo == "coban403"
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(onClick = { onCommand(if (is403) "L" else "111") }, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = GreenOk)) {
                            Text("Armar", fontSize = 12.sp)
                        }
                        Button(onClick = { onCommand(if (is403) "M" else "112") }, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF475569))) {
                            Text("Desarmar", fontSize = 12.sp)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(onClick = { onCommand(if (is403) "J" else "109") }, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = RedWarn)) {
                            Text("Cortar Motor", fontSize = 12.sp)
                        }
                        Button(onClick = { onCommand(if (is403) "K" else "110") }, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF3B82F6))) {
                            Text("Restaurar", fontSize = 12.sp)
                        }
                    }
                } else {
                    OutlinedTextField(value = editNombre, onValueChange = { editNombre = it }, label = { Text("Nombre") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedTextField(value = editPatente, onValueChange = { editPatente = it }, label = { Text("Patente") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = editTipo, onValueChange = { editTipo = it }, label = { Text("Tipo (auto/moto/camion)") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    Button(onClick = { onUpdateVehicle(editNombre.trim(), editPatente.trim(), editTipo.trim()) }, modifier = Modifier.fillMaxWidth()) {
                        Text("Guardar cambios")
                    }
                }

                if (statusMsg != null) {
                    Text(statusMsg, fontSize = 12.sp, color = Color(0xFFFACC15))
                }
            }
        }
    }
}
