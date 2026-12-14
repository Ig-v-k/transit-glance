package transitglance.android

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import transitglance.assembly.Assembler
import transitglance.assembly.Defaults
import transitglance.assembly.Environment
import transitglance.assembly.UserConfig
import transitglance.core.GeoPoint
import transitglance.core.HttpGet
import transitglance.core.LocationProvider
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Всё, что Android даёт движку: файлы, сеть, состояние сети, GPS, конфиг.
 * Единственное место, где Android встречается с engine:assembly.
 */
object AndroidPlatform {
    private const val CONFIG_FILE = "config.json"

    fun configFile(context: Context) = File(context.filesDir, CONFIG_FILE)

    /** Конфиг пользователя; при первом запуске пишется профиль по умолчанию (SKM Przymorze <-> Śródmieście). */
    fun loadConfig(context: Context): UserConfig {
        val file = configFile(context)
        if (!file.exists()) saveConfig(context, Defaults.skmPrzymorzeSrodmiescie)
        return UserConfig.parse(file.readText())
    }

    fun saveConfig(context: Context, config: UserConfig) {
        configFile(context).writeText(UserConfig.format(config))
    }

    fun assembler(context: Context, config: UserConfig = loadConfig(context)): Assembler {
        val appContext = context.applicationContext
        return Assembler(
            config,
            Environment(
                dataDir = File(appContext.filesDir, "data"),
                http = http,
                locationProvider = locationProvider(appContext),
                isOnWifi = { hasTransport(appContext, NetworkCapabilities.TRANSPORT_WIFI) },
                isOnline = { activeCapabilities(appContext)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true },
            ),
        )
    }

    private val http = HttpGet { url, timeout ->
        val connection = URL(url).openConnection()
        connection.connectTimeout = timeout.toMillis().toInt()
        connection.readTimeout = timeout.toMillis().toInt()
        if (connection is HttpURLConnection) {
            connection.instanceFollowRedirects = true
            if (connection.responseCode !in 200..299) {
                throw java.io.IOException("HTTP ${connection.responseCode} для $url")
            }
        }
        connection.getInputStream()
    }

    private fun activeCapabilities(context: Context): NetworkCapabilities? {
        val connectivity = context.getSystemService(ConnectivityManager::class.java) ?: return null
        return connectivity.getNetworkCapabilities(connectivity.activeNetwork)
    }

    private fun hasTransport(context: Context, transport: Int) = activeCapabilities(context)?.hasTransport(transport) == true

    /** Последнее известное местоположение: без ожидания GPS, чтобы виджет обновлялся мгновенно. */
    private fun locationProvider(context: Context) = LocationProvider {
        val granted = context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!granted) return@LocationProvider null
        val locationManager = context.getSystemService(LocationManager::class.java) ?: return@LocationProvider null
        try {
            locationManager.getProviders(true)
                .mapNotNull { provider -> locationManager.getLastKnownLocation(provider) }
                .maxByOrNull { location -> location.time }
                ?.let { location -> GeoPoint(location.latitude, location.longitude) }
        } catch (_: SecurityException) {
            null
        }
    }
}
