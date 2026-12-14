package transitglance.live

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import transitglance.core.AdjustResult
import transitglance.core.Adjustment
import transitglance.core.Departure
import transitglance.core.DepartureAdjuster
import transitglance.core.GlanceContext
import transitglance.core.Hint
import transitglance.core.HttpGet
import java.io.File
import java.io.InputStream
import java.time.Clock
import java.time.Duration
import java.time.OffsetDateTime

/** Настройки живых опозданий. */
data class LiveSettings(
    val url: String,
    /** Как долго считать скачанные данные свежими (экономия трафика: фид ~4 МБ). */
    val cacheTtl: Duration = Duration.ofMinutes(5),
    val timeout: Duration = Duration.ofSeconds(6),
    /** Брать из фида только эти agency_id (пусто = все): меньше кэш. */
    val agencies: Set<String> = emptySet(),
    /** Не показывать опоздания старше этого: данные могли устареть. */
    val maxDataAge: Duration = Duration.ofMinutes(30),
)

/**
 * Опоздания из JSON-фида реального времени формата mkuran.pl (polish_trains/updates.json):
 * trip_updates[].{trip_id, start_date, agency_id, stop_times[].{stop_sequence, departure}}.
 * Другой формат (например, GTFS-RT) = другой модуль с тем же портом.
 *
 * Сеть: не чаще раза в [LiveSettings.cacheTtl], только если [canUseNetwork] разрешает
 * (на телефоне: например, только Wi-Fi). Без сети работает на кэше или ничего не меняет.
 */
class LiveDelayAdjuster(
    private val settings: LiveSettings,
    private val http: HttpGet,
    private val cacheFile: File,
    private val clock: Clock,
    private val canUseNetwork: () -> Boolean = { true },
) : DepartureAdjuster {
    override val id = "live"

    override fun adjust(departures: List<Departure>, context: GlanceContext): AdjustResult {
        if (departures.isEmpty()) return AdjustResult(departures)
        val problems = mutableListOf<Hint>()
        val snapshot = freshSnapshot(problems) ?: return AdjustResult(departures, problems)
        val dataAge = Duration.between(java.time.Instant.ofEpochSecond(snapshot.fetchedAtEpochSecond), clock.instant())
        if (dataAge > settings.maxDataAge) {
            problems += Hint("live-stale", args = mapOf("minutes" to dataAge.toMinutes().toString()))
            return AdjustResult(departures, problems)
        }
        val adjusted = departures.map { departure ->
            val key = key(departure.trip.tripId, departure.trip.serviceDate.toString(), departure.trip.fromStopSequence)
            val liveEpochSecond = snapshot.departures[key] ?: return@map departure
            val delay = Duration.ofSeconds(liveEpochSecond - departure.scheduledDeparture.toEpochSecond())
            if (delay.isZero) departure else departure.withAdjustment(Adjustment(id, delay))
        }
        return AdjustResult(adjusted, problems)
    }

    private fun freshSnapshot(problems: MutableList<Hint>): LiveSnapshot? {
        val cached = readCache()
        val cacheAge = cached?.let { Duration.between(java.time.Instant.ofEpochSecond(it.fetchedAtEpochSecond), clock.instant()) }
        if (cacheAge != null && cacheAge < settings.cacheTtl) return cached
        if (!canUseNetwork()) {
            problems += Hint("live-offline")
            return cached
        }
        return runCatching {
            http.open(settings.url, settings.timeout).use { input -> parse(input) }
        }.onSuccess { snapshot -> writeCache(snapshot) }
            .onFailure { problems += Hint("live-failed", args = mapOf("error" to (it.message ?: it.javaClass.simpleName))) }
            .getOrNull() ?: cached
    }

    internal fun parse(input: InputStream): LiveSnapshot {
        val root = json.parseToJsonElement(input.bufferedReader(Charsets.UTF_8).readText()).jsonObject
        val departures = HashMap<String, Long>()
        for (update in root["trip_updates"]?.jsonArray ?: JsonArray(emptyList())) {
            val trip = update.jsonObject
            val agency = trip["agency_id"]?.jsonPrimitive?.content
            if (settings.agencies.isNotEmpty() && agency !in settings.agencies) continue
            val tripId = trip["trip_id"]?.jsonPrimitive?.content ?: continue
            val startDate = trip["start_date"]?.jsonPrimitive?.content ?: continue
            for (stopTime in trip["stop_times"]?.jsonArray ?: continue) {
                val stop = stopTime as? JsonObject ?: continue
                val sequence = stop["stop_sequence"]?.jsonPrimitive?.int ?: continue
                val departure = (stop["departure"] ?: stop["arrival"])?.jsonPrimitive?.content ?: continue
                departures[key(tripId, startDate, sequence)] = OffsetDateTime.parse(departure).toEpochSecond()
            }
        }
        return LiveSnapshot(clock.instant().epochSecond, departures)
    }

    private fun readCache(): LiveSnapshot? =
        runCatching { json.decodeFromString(LiveSnapshot.serializer(), cacheFile.readText()) }.getOrNull()

    private fun writeCache(snapshot: LiveSnapshot) {
        runCatching {
            cacheFile.parentFile?.mkdirs()
            cacheFile.writeText(json.encodeToString(LiveSnapshot.serializer(), snapshot))
        }
    }

    private fun key(tripId: String, serviceDate: String, stopSequence: Int) = "$tripId|$serviceDate|$stopSequence"

    private companion object {
        val json = Json { ignoreUnknownKeys = true }
    }
}

/** Кэш живых данных: ключ «trip|дата|stop_sequence» -> фактическое отправление (epoch seconds). */
@Serializable
internal data class LiveSnapshot(val fetchedAtEpochSecond: Long, val departures: Map<String, Long>)
