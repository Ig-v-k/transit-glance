package transitglance.android

import android.Manifest
import android.app.ActivityManager
import android.app.usage.UsageStatsManager
import android.os.Build
import android.os.PowerManager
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
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Всё, что Android даёт движку: файлы, сеть, состояние сети, GPS, конфиг.
 * Единственное место, где Android встречается с engine:assembly.
 */
object AndroidPlatform {
    private const val CONFIG_FILE = "config.json"
    private const val PREVIOUS_CONFIG_FILE = "config.previous.json"
    private const val WIDGETS_FILE = "widgets.json"

    fun configFile(context: Context) = File(context.filesDir, CONFIG_FILE)

    /** Конфиг пользователя; при первом запуске пишется профиль по умолчанию (SKM Gdańsk Główny <-> Gdynia Główna). */
    fun loadConfig(context: Context): UserConfig {
        val file = configFile(context)
        if (!file.exists()) saveConfig(context, Defaults.firstRun)
        return UserConfig.parse(file.readText())
    }

    fun saveConfig(context: Context, config: UserConfig) {
        configFile(context).writeText(UserConfig.format(config))
    }

    /** Конфиг, который был до замены чужим файлом: одна копия, чтобы замену можно было отменить. */
    private fun previousConfigFile(context: Context) = File(context.filesDir, PREVIOUS_CONFIG_FILE)

    fun hasPreviousConfig(context: Context) = previousConfigFile(context).exists()

    fun loadPreviousConfig(context: Context): UserConfig = UserConfig.parse(previousConfigFile(context).readText())

    fun keepPreviousConfig(context: Context) {
        previousConfigFile(context).writeText(UserConfig.format(loadConfig(context)))
    }

    /**
     * Какой профиль показывает виджет: состояние устройства, а не конфиг (id виджетов у каждого телефона свои).
     * Нет записи = первый профиль.
     */
    fun widgetProfile(context: Context, widgetId: Int): String? = widgetProfiles(context)[widgetId.toString()]

    fun setWidgetProfile(context: Context, widgetId: Int, profileId: String) {
        saveWidgetProfiles(context, widgetProfiles(context) + (widgetId.toString() to profileId))
    }

    fun forgetWidgets(context: Context, widgetIds: IntArray) {
        val removed = widgetIds.map { it.toString() }.toSet()
        saveWidgetProfiles(context, widgetProfiles(context).filterKeys { it !in removed })
    }

    private fun widgetProfiles(context: Context): Map<String, String> {
        val file = File(context.filesDir, WIDGETS_FILE)
        if (!file.exists()) return emptyMap()
        return runCatching {
            UserConfig.json.decodeFromString(MapSerializer(String.serializer(), String.serializer()), file.readText())
        }.getOrDefault(emptyMap())
    }

    private fun saveWidgetProfiles(context: Context, profiles: Map<String, String>) {
        File(context.filesDir, WIDGETS_FILE).writeText(
            UserConfig.json.encodeToString(MapSerializer(String.serializer(), String.serializer()), profiles),
        )
    }

    /** Ограничивает ли Android фоновые обновления виджета ([BackgroundPolicy]). */
    fun backgroundState(context: Context): BackgroundState {
        val ignoresOptimizations = context.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(context.packageName) == true
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return BackgroundPolicy.state(ignoresOptimizations, null)
        val bucket = context.getSystemService(UsageStatsManager::class.java)?.appStandbyBucket
        val backgroundRestricted = context.getSystemService(ActivityManager::class.java)?.isBackgroundRestricted == true
        return BackgroundPolicy.state(ignoresOptimizations, bucket, backgroundRestricted)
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
                // Встроенные таблицы линий: data/tables/*.json -> assets/tables/ (build.gradle.kts).
                openBuiltinTable = { name -> runCatching { appContext.assets.open("tables/$name.json") }.getOrNull() },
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
