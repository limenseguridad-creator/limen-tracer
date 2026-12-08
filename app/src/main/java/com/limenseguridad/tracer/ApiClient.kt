package com.limenseguridad.tracer

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class Vehicle(
    val id: Int,
    val imei: String,
    val nombre: String,
    val patente: String,
    val tipo: String,
    val protocolo: String,
    val online: Boolean,
    val lat: Double?,
    val lng: Double?,
    val velocidad: Double,
    val acc: Boolean,
    val armado: Boolean,
    val corteMotor: Boolean,
    val alertaActiva: Boolean,
    val bateria: String
)

data class GpsAlert(
    val id: Int,
    val tipo: String,
    val mensaje: String,
    val dispositivo: String,
    val fecha: String,
    val leida: Boolean
)

data class GpsHistoryEvent(
    val id: Long,
    val fecha: String,
    val imei: String,
    val tipo: String,
    val detalle: String,
    val vehiculoNombre: String,
    val velocidad: Double?
)

data class Geofence(
    val id: Int,
    val nombre: String,
    val tipo: String,
    val lat: Double?,
    val lng: Double?,
    val radio: Double,
    val color: String,
    val points: List<Pair<Double, Double>>
)

data class RoutePoint(
    val lat: Double,
    val lng: Double,
    val velocidad: Double,
    val fecha: String
)

data class Driver(
    val id: Int,
    val nombre: String,
    val telefono: String
)

data class ReportSummary(
    val distKm: String,
    val maxVel: String,
    val visitasCount: Int
)

class ApiClient(context: Context) {
    private val prefs = context.getSharedPreferences("limen_tracer_prefs", Context.MODE_PRIVATE)
    private val baseUrl = "https://gps.limenseguridad.com"
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()
    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    fun getToken(): String? = prefs.getString("token", null)
    fun getUserName(): String = prefs.getString("user_name", "Usuario") ?: "Usuario"
    fun getUserRole(): String = prefs.getString("user_role", "cliente") ?: "cliente"
    fun canManageFleet(): Boolean = getUserRole() in listOf("admin", "tecnico", "operador", "dealer", "gps-jefe", "gps-control")

    fun logout() {
        prefs.edit().clear().apply()
    }

    suspend fun login(email: String, password: String): Result<String> = withContext(Dispatchers.IO) {
        try {
            val body = JSONObject().put("email", email).put("password", password).toString()
            val req = Request.Builder()
                .url("$baseUrl/api/login")
                .post(body.toRequestBody(jsonMedia))
                .build()
            client.newCall(req).execute().use { res ->
                val raw = res.body?.string() ?: "{}"
                val json = JSONObject(raw)
                if (!res.isSuccessful || !json.optBoolean("ok", false)) {
                    return@withContext Result.failure(Exception(json.optString("error", "Error de acceso (${res.code})")))
                }
                val token = json.getString("token")
                val userObj = json.optJSONObject("usuario")
                val nombre = userObj?.optString("nombre", email) ?: email
                val rol = userObj?.optString("rol", "cliente") ?: "cliente"
                prefs.edit().putString("token", token).putString("user_name", nombre).putString("user_role", rol).apply()
                Result.success(nombre)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun loginWithGoogle(email: String): Result<String> = withContext(Dispatchers.IO) {
        try {
            val body = JSONObject().put("email", email).put("nombre", email.substringBefore("@")).toString()
            val req = Request.Builder()
                .url("$baseUrl/api/login/google")
                .post(body.toRequestBody(jsonMedia))
                .build()
            client.newCall(req).execute().use { res ->
                val raw = res.body?.string() ?: "{}"
                val json = JSONObject(raw)
                if (!res.isSuccessful || !json.optBoolean("ok", false)) {
                    return@withContext Result.failure(Exception(json.optString("error", "Error Google (${res.code})")))
                }
                val token = json.getString("token")
                val userObj = json.optJSONObject("usuario")
                val nombre = userObj?.optString("nombre", email) ?: email
                val rol = userObj?.optString("rol", "cliente") ?: "cliente"
                prefs.edit().putString("token", token).putString("user_name", nombre).putString("user_role", rol).apply()
                Result.success(nombre)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getVehicles(): Result<List<Vehicle>> = withContext(Dispatchers.IO) {
        try {
            val token = getToken() ?: return@withContext Result.failure(Exception("Sesión expirada"))
            val req = Request.Builder()
                .url("$baseUrl/api/dispositivos")
                .header("Authorization", "Bearer $token")
                .get()
                .build()
            client.newCall(req).execute().use { res ->
                if (res.code == 401) return@withContext Result.failure(Exception("401"))
                val arr = JSONArray(res.body?.string() ?: "[]")
                val list = mutableListOf<Vehicle>()
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    list.add(
                        Vehicle(
                            id = o.optInt("id"),
                            imei = o.optString("imei"),
                            nombre = o.optString("nombre").ifBlank { o.optString("imei") },
                            patente = o.optString("patente", ""),
                            tipo = o.optString("tipo", "auto"),
                            protocolo = o.optString("protocolo", "coban"),
                            online = o.optInt("online", 0) == 1,
                            lat = if (o.isNull("lat")) null else o.optDouble("lat"),
                            lng = if (o.isNull("lng")) null else o.optDouble("lng"),
                            velocidad = o.optDouble("velocidad", 0.0),
                            acc = o.optInt("acc", 0) == 1,
                            armado = o.optInt("armado", 0) == 1,
                            corteMotor = o.optInt("corte_motor", 0) == 1,
                            alertaActiva = o.optInt("alerta_activa", 0) == 1,
                            bateria = o.optString("bateria", "")
                        )
                    )
                }
                Result.success(list)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getAlerts(): Result<List<GpsAlert>> = withContext(Dispatchers.IO) {
        try {
            val token = getToken() ?: return@withContext Result.failure(Exception("Sesión expirada"))
            val req = Request.Builder()
                .url("$baseUrl/api/alertas")
                .header("Authorization", "Bearer $token")
                .get()
                .build()
            client.newCall(req).execute().use { res ->
                if (res.code == 401) return@withContext Result.failure(Exception("401"))
                val arr = JSONArray(res.body?.string() ?: "[]")
                val list = mutableListOf<GpsAlert>()
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    list.add(
                        GpsAlert(
                            id = o.optInt("id"),
                            tipo = o.optString("tipo", "alerta"),
                            mensaje = o.optString("mensaje", ""),
                            dispositivo = o.optString("dispositivo", o.optString("imei", "")),
                            fecha = o.optString("fecha", ""),
                            leida = o.optInt("leida", 0) == 1
                        )
                    )
                }
                Result.success(list)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun sendCommand(imei: String, cmd: String): Result<String> = withContext(Dispatchers.IO) {
        try {
            val token = getToken() ?: return@withContext Result.failure(Exception("Sesión expirada"))
            val body = JSONObject().put("cmd", cmd).toString()
            val req = Request.Builder()
                .url("$baseUrl/api/dispositivos/$imei/comando")
                .header("Authorization", "Bearer $token")
                .post(body.toRequestBody(jsonMedia))
                .build()
            client.newCall(req).execute().use { res ->
                val json = JSONObject(res.body?.string() ?: "{}")
                val msg = json.optString("mensaje", if (res.isSuccessful) "Comando enviado" else "Error")
                if (res.isSuccessful && json.optBoolean("ok", false)) Result.success(msg)
                else Result.failure(Exception(msg))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun marcarAlertasLeidas(): Boolean = withContext(Dispatchers.IO) {
        try {
            val token = getToken() ?: return@withContext false
            val req = Request.Builder()
                .url("$baseUrl/api/alertas/leer-todas")
                .header("Authorization", "Bearer $token")
                .post("{}".toRequestBody(jsonMedia))
                .build()
            client.newCall(req).execute().use { it.isSuccessful }
        } catch (_: Exception) { false }
    }

    suspend fun getHistorialPermiso(): Boolean = withContext(Dispatchers.IO) {
        try {
            val token = getToken() ?: return@withContext false
            val req = Request.Builder()
                .url("$baseUrl/api/mi-permiso-historial")
                .header("Authorization", "Bearer $token")
                .get()
                .build()
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@withContext false
                val json = JSONObject(res.body?.string() ?: "{}")
                json.optBoolean("permitido", false)
            }
        } catch (_: Exception) { false }
    }

    suspend fun getHistorialEventos(): Result<List<GpsHistoryEvent>> = withContext(Dispatchers.IO) {
        try {
            val token = getToken() ?: return@withContext Result.failure(Exception("Sesión expirada"))
            val req = Request.Builder()
                .url("$baseUrl/api/eventos-historial?limit=150")
                .header("Authorization", "Bearer $token")
                .get()
                .build()
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@withContext Result.failure(Exception("Error ${res.code}"))
                val json = JSONObject(res.body?.string() ?: "{}")
                val arr = json.optJSONArray("eventos") ?: JSONArray()
                val list = mutableListOf<GpsHistoryEvent>()
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    list.add(
                        GpsHistoryEvent(
                            id = o.optLong("id"),
                            fecha = o.optString("fecha", ""),
                            imei = o.optString("imei", ""),
                            tipo = o.optString("tipo", "evento"),
                            detalle = o.optString("detalle", ""),
                            vehiculoNombre = o.optString("vehiculo_nombre", ""),
                            velocidad = if (o.isNull("velocidad")) null else o.optDouble("velocidad")
                        )
                    )
                }
                Result.success(list)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getGeofences(): Result<List<Geofence>> = withContext(Dispatchers.IO) {
        try {
            val token = getToken() ?: return@withContext Result.failure(Exception("Sesión expirada"))
            val req = Request.Builder()
                .url("$baseUrl/api/geocercas")
                .header("Authorization", "Bearer $token")
                .get()
                .build()
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@withContext Result.failure(Exception("Error ${res.code}"))
                val arr = JSONArray(res.body?.string() ?: "[]")
                val list = mutableListOf<Geofence>()
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val pts = mutableListOf<Pair<Double, Double>>()
                    val coordsStr = o.optString("coordenadas", "")
                    if (coordsStr.isNotBlank() && coordsStr != "null") {
                        try {
                            val cArr = JSONArray(coordsStr)
                            for (j in 0 until cArr.length()) {
                                val p = cArr.getJSONArray(j)
                                pts.add(Pair(p.getDouble(0), p.getDouble(1)))
                            }
                        } catch (_: Exception) {}
                    }
                    list.add(
                        Geofence(
                            id = o.optInt("id"),
                            nombre = o.optString("nombre", "Zona"),
                            tipo = o.optString("tipo", "circulo"),
                            lat = if (o.isNull("lat")) null else o.optDouble("lat"),
                            lng = if (o.isNull("lng")) null else o.optDouble("lng"),
                            radio = o.optDouble("radio", 200.0),
                            color = o.optString("color", "#6366F1"),
                            points = pts
                        )
                    )
                }
                Result.success(list)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getRouteByDate(deviceId: Int, fecha: String): Result<List<RoutePoint>> = withContext(Dispatchers.IO) {
        try {
            val token = getToken() ?: return@withContext Result.failure(Exception("Sesión expirada"))
            val req = Request.Builder()
                .url("$baseUrl/api/reportes/posiciones/$deviceId?fecha=$fecha")
                .header("Authorization", "Bearer $token")
                .get()
                .build()
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@withContext Result.failure(Exception("Error ${res.code}"))
                val json = JSONObject(res.body?.string() ?: "{}")
                val arr = json.optJSONArray("puntos") ?: JSONArray()
                val list = mutableListOf<RoutePoint>()
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    if (!o.isNull("lat") && !o.isNull("lng")) {
                        list.add(
                            RoutePoint(
                                lat = o.optDouble("lat"),
                                lng = o.optDouble("lng"),
                                velocidad = o.optDouble("velocidad", 0.0),
                                fecha = o.optString("fecha", "")
                            )
                        )
                    }
                }
                Result.success(list)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun createGeofence(nombre: String, lat: Double, lng: Double, radio: Double): Result<Boolean> = withContext(Dispatchers.IO) {
        try {
            val token = getToken() ?: return@withContext Result.failure(Exception("Sesión expirada"))
            val body = JSONObject()
                .put("nombre", nombre)
                .put("tipo", "circulo")
                .put("lat", lat)
                .put("lng", lng)
                .put("radio", radio)
                .put("color", "#6366F1")
                .toString()
            val req = Request.Builder()
                .url("$baseUrl/api/geocercas")
                .header("Authorization", "Bearer $token")
                .post(body.toRequestBody(jsonMedia))
                .build()
            client.newCall(req).execute().use { res ->
                if (res.isSuccessful) Result.success(true)
                else Result.failure(Exception("Error ${res.code}"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun deleteGeofence(id: Int): Boolean = withContext(Dispatchers.IO) {
        try {
            val token = getToken() ?: return@withContext false
            val req = Request.Builder()
                .url("$baseUrl/api/geocercas/$id")
                .header("Authorization", "Bearer $token")
                .delete()
                .build()
            client.newCall(req).execute().use { it.isSuccessful }
        } catch (_: Exception) { false }
    }

    suspend fun updateVehicle(id: Int, nombre: String, patente: String, tipo: String, protocolo: String): Result<Boolean> = withContext(Dispatchers.IO) {
        try {
            val token = getToken() ?: return@withContext Result.failure(Exception("Sesión expirada"))
            val body = JSONObject()
                .put("nombre", nombre)
                .put("patente", patente)
                .put("tipo", tipo)
                .put("protocolo", protocolo)
                .toString()
            val req = Request.Builder()
                .url("$baseUrl/api/dispositivos/$id")
                .header("Authorization", "Bearer $token")
                .patch(body.toRequestBody(jsonMedia))
                .build()
            client.newCall(req).execute().use { res ->
                if (res.isSuccessful) Result.success(true)
                else Result.failure(Exception("Error ${res.code}"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getDrivers(): Result<List<Driver>> = withContext(Dispatchers.IO) {
        try {
            val token = getToken() ?: return@withContext Result.failure(Exception("Sesión expirada"))
            val req = Request.Builder()
                .url("$baseUrl/api/conductores")
                .header("Authorization", "Bearer $token")
                .get()
                .build()
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@withContext Result.failure(Exception("Error ${res.code}"))
                val arr = JSONArray(res.body?.string() ?: "[]")
                val list = mutableListOf<Driver>()
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    list.add(Driver(o.optInt("id"), o.optString("nombre", ""), o.optString("telefono", "")))
                }
                Result.success(list)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun createDriver(nombre: String, telefono: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val token = getToken() ?: return@withContext false
            val body = JSONObject().put("nombre", nombre).put("telefono", telefono).toString()
            val req = Request.Builder()
                .url("$baseUrl/api/conductores")
                .header("Authorization", "Bearer $token")
                .post(body.toRequestBody(jsonMedia))
                .build()
            client.newCall(req).execute().use { it.isSuccessful }
        } catch (_: Exception) { false }
    }

    suspend fun deleteDriver(id: Int): Boolean = withContext(Dispatchers.IO) {
        try {
            val token = getToken() ?: return@withContext false
            val req = Request.Builder()
                .url("$baseUrl/api/conductores/$id")
                .header("Authorization", "Bearer $token")
                .delete()
                .build()
            client.newCall(req).execute().use { it.isSuccessful }
        } catch (_: Exception) { false }
    }

    suspend fun getReportSummary(deviceId: Int, fechaIso: String): Result<ReportSummary> = withContext(Dispatchers.IO) {
        try {
            val token = getToken() ?: return@withContext Result.failure(Exception("Sesión expirada"))
            val reqPos = Request.Builder()
                .url("$baseUrl/api/reportes/posiciones/$deviceId?fecha=$fechaIso")
                .header("Authorization", "Bearer $token")
                .get()
                .build()
            var dist = "0"
            var maxVel = "0"
            client.newCall(reqPos).execute().use { res ->
                if (res.isSuccessful) {
                    val j = JSONObject(res.body?.string() ?: "{}")
                    dist = j.optString("distKm", "0")
                    maxVel = j.optString("maxVel", "0")
                }
            }
            val reqVis = Request.Builder()
                .url("$baseUrl/api/reportes/visitas/$deviceId?fecha=$fechaIso")
                .header("Authorization", "Bearer $token")
                .get()
                .build()
            var visCount = 0
            client.newCall(reqVis).execute().use { res ->
                if (res.isSuccessful) {
                    val raw = res.body?.string() ?: "[]"
                    if (raw.trim().startsWith("[")) visCount = JSONArray(raw).length()
                }
            }
            Result.success(ReportSummary(dist, maxVel, visCount))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
