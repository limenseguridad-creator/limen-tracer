package com.limenseguridad.tracer

import android.os.Bundle
import android.preference.PreferenceManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker

private val BgDark = Color(0xFF080B14)
private val CardDark = Color(0xFF111827)
private val AccentPurple = Color(0xFF6366F1)
private val GreenOk = Color(0xFF10B981)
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

@Composable
fun LoginScreen(api: ApiClient, onLoggedIn: () -> Unit) {
    val scope = rememberCoroutineScope()
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier.fillMaxSize().background(BgDark).padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Card(
            colors = CardDefaults.cardColors(containerColor = CardDark),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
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
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(api: ApiClient, onLogout: () -> Unit) {
    val scope = rememberCoroutineScope()
    var tab by remember { mutableIntStateOf(0) } // 0 = Mapa, 1 = Vehiculos, 2 = Alertas
    var vehicles by remember { mutableStateOf<List<Vehicle>>(emptyList()) }
    var alerts by remember { mutableStateOf<List<GpsAlert>>(emptyList()) }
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
    }

    LaunchedEffect(Unit) {
        while (true) {
            refreshData()
            delay(10000)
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
            }
        }
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            when (tab) {
                0 -> MapTab(vehicles = vehicles, selected = selectedVehicle, onSelect = { selectedVehicle = it })
                1 -> VehiclesTab(vehicles = vehicles, onSelect = {
                    selectedVehicle = it
                    tab = 0
                })
                2 -> AlertsTab(alerts = alerts)
            }

            if (selectedVehicle != null && tab == 0) {
                VehicleControlSheet(
                    vehicle = selectedVehicle!!,
                    statusMsg = statusMsg,
                    onClose = { selectedVehicle = null; statusMsg = null },
                    onCommand = { cmd ->
                        scope.launch {
                            statusMsg = "Enviando comando..."
                            val res = api.sendCommand(selectedVehicle!!.imei, cmd)
                            statusMsg = res.getOrElse { it.message ?: "Error" }
                        }
                    }
                )
            }
        }
    }
}

@Composable
fun MapTab(vehicles: List<Vehicle>, selected: Vehicle?, onSelect: (Vehicle) -> Unit) {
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
            vehicles.filter { it.lat != null && it.lng != null }.forEach { v ->
                val marker = Marker(map).apply {
                    position = GeoPoint(v.lat!!, v.lng!!)
                    title = "${v.nombre} (${v.velocidad.toInt()} km/h)"
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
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
    LazyColumn(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(vehicles) { v ->
            Card(
                colors = CardDefaults.cardColors(containerColor = CardDark),
                modifier = Modifier.fillMaxWidth().clickable { onSelect(v) }
            ) {
                Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(if (v.online) GreenOk else Color.Gray))
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(v.nombre, fontWeight = FontWeight.Bold, color = Color.White)
                        Text("${v.imei}${if (v.patente.isNotBlank()) " · ${v.patente}" else ""}", fontSize = 12.sp, color = Color(0xFF94A3B8))
                    }
                    Text(if (v.online) "${v.velocidad.toInt()} km/h" else "Offline", color = if (v.online) GreenOk else Color.Gray, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
fun AlertsTab(alerts: List<GpsAlert>) {
    LazyColumn(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
}

@Composable
fun VehicleControlSheet(
    vehicle: Vehicle,
    statusMsg: String?,
    onClose: () -> Unit,
    onCommand: (String) -> Unit
) {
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
                        Text("${vehicle.imei} · ${vehicle.velocidad.toInt()} km/h · ACC: ${if (vehicle.acc) "ON" else "OFF"}", fontSize = 12.sp, color = Color(0xFF94A3B8))
                    }
                    IconButton(onClick = onClose) { Icon(Icons.Default.Close, null) }
                }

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

                if (statusMsg != null) {
                    Text(statusMsg, fontSize = 12.sp, color = Color(0xFFFACC15))
                }
            }
        }
    }
}
