package transitglance.live

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import transitglance.core.AdjustResult
import transitglance.core.Adjustment
import transitglance.core.Departure
import transitglance.core.DepartureAdjuster
import transitglance.core.GlanceContext
import transitglance.core.Hint
import transitglance.core.HttpGet
import java.io.File
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.Clock
import java.time.DateTimeException
import java.time.Duration
import java.time.Instant
import java.time.OffsetDateTime

/** Настройки живых опозданий. */
data class LiveSettings(
    val url: String,
    /** Как долго считать скачанные данные свежими (экономия трафика: размер фида в docs/DATA-SOURCES.md). */
    val cacheTtl: Duration = Duration.ofMinutes(5),
    /** Сколько ждать соединения и каждой порции данных. */
    val timeout: Duration = Duration.ofSeconds(6),
    /** Сколько может идти вся загрузка: виджет ждёт её в фоне, а Android даёт фону около минуты. */
    val downloadLimit: Duration = Duration.ofSeconds(40),
    /** Пауза после неудачи: виджет обновляется каждую минуту, но не должен каждую минуту качать впустую. */
    val retryAfter: Duration = Duration.ofMinutes(2),
    /** Брать из фида только эти agency_id (пусто = все): меньше кэш. */
    val agencies: Set<String> = emptySet(),
    /** Не показывать опоздания старше этого: данные могли устареть. */
    val maxDataAge: Duration = Duration.ofMinutes(30),
)

/** Можно ли сейчас качать опоздания; если нет, виджет говорит почему: код подсказки [problem]. */
enum class LiveNetwork(val problem: String?) {
    ALLOWED(null),
    OFFLINE("live-offline"),
    WAITING_FOR_WIFI("live-wifi-only"),
}

/**
 * Опоздания из JSON-фида реального времени формата mkuran.pl (polish_trains/updates.json):
 * trip_updates[].{trip_id, start_date, agency_id, stop_times[].{stop_sequence, departure}}.
 * Другой формат (например, GTFS-RT) = другой модуль с тем же портом.
 *
 * Сеть: не чаще раза в [LiveSettings.cacheTtl] (после неудачи — [LiveSettings.retryAfter]), только если [network]
 * разрешает (на телефоне: например, только Wi-Fi). Без сети работает на кэше или ничего не меняет.
 * Один «взгляд» — одно чтение кэша и не больше одной загрузки, сколько бы поездок ни было на табло.
 */
class LiveDelayAdjuster(
    private val settings: LiveSettings,
    private val http: HttpGet,
    private val cacheFile: File,
    private val clock: Clock,
    private val network: () -> LiveNetwork = { LiveNetwork.ALLOWED },
) : DepartureAdjuster {
    override val id = "live"
    private var glance: Glance? = null

    /** Что известно об опозданиях на момент взгляда. */
    private class Glance(val moment: Instant, val snapshot: LiveSnapshot?, val problems: List<Hint>)

    override fun adjust(departures: List<Departure>, context: GlanceContext): AdjustResult {
        if (departures.isEmpty()) return AdjustResult(departures)
        val moment = context.now.toInstant()
        val current = glance?.takeIf { it.moment == moment } ?: look(moment).also { glance = it }
        val snapshot = current.snapshot ?: return AdjustResult(departures, current.problems)
        val adjusted = departures.map { departure ->
            val key = key(departure.trip.tripId, departure.trip.serviceDate.toString(), departure.trip.fromStopSequence)
            val liveEpochSecond = snapshot.departures[key] ?: return@map departure
            val delay = Duration.ofSeconds(liveEpochSecond - departure.scheduledDeparture.toEpochSecond())
            if (delay.isZero) departure else departure.withAdjustment(Adjustment(id, delay))
        }
        return AdjustResult(adjusted, current.problems)
    }

    private fun look(moment: Instant): Glance {
        val problems = mutableListOf<Hint>()
        val snapshot = freshSnapshot(problems) ?: return Glance(moment, null, problems)
        val dataAge = age(snapshot.fetchedAtEpochSecond)
        if (dataAge <= settings.maxDataAge) return Glance(moment, snapshot, problems)
        problems += Hint("live-stale", args = mapOf("minutes" to dataAge.toMinutes().toString()))
        return Glance(moment, null, problems)
    }

    private fun freshSnapshot(problems: MutableList<Hint>): LiveSnapshot? {
        // Кэш «из будущего» (часы перевели назад) иначе считался бы свежим, пока время его не догонит.
        val cached = readCache()?.takeUnless { age(it.fetchedAtEpochSecond).isNegative }
        if (cached != null && age(cached.fetchedAtEpochSecond) < settings.cacheTtl) return cached
        network().problem?.let { problem ->
            problems += Hint(problem)
            return cached
        }
        val sinceFailure = lastFailureEpochSecond()?.let(::age)
        if (sinceFailure != null && !sinceFailure.isNegative && sinceFailure < settings.retryAfter) {
            problems += Hint("live-failed")
            return cached
        }
        return runCatching { http.open(settings.url, settings.timeout).use { input -> parse(TimeLimitedStream(input, clock, settings.downloadLimit)) } }
            .onSuccess { snapshot ->
                writeCache(snapshot)
                failureFile.delete()
            }
            .onFailure { error ->
                problems += Hint("live-failed", args = mapOf("error" to (error.message ?: error.javaClass.simpleName)))
                rememberFailure()
            }
            .getOrNull() ?: cached
    }

    private fun age(epochSecond: Long): Duration = Duration.between(Instant.ofEpochSecond(epochSecond), clock.instant())

    internal fun parse(input: InputStream): LiveSnapshot {
        val departures = HashMap<String, Long>()
        LiveFeedReader { trip ->
            val isWanted = settings.agencies.isEmpty() || trip.agencyId in settings.agencies
            if (isWanted && trip.tripId != null && trip.startDate != null) {
                for (stop in trip.stopTimes) {
                    val time = epochSecond(stop.departure ?: stop.arrival) ?: continue
                    departures[key(trip.tripId, trip.startDate, stop.stopSequence ?: continue)] = time
                }
            }
        }.read(input)
        return LiveSnapshot(clock.instant().epochSecond, departures)
    }

    /** Одно нечитаемое время не лишает опозданий остальные рейсы. */
    private fun epochSecond(text: String?): Long? = try {
        text?.let { OffsetDateTime.parse(it).toEpochSecond() }
    } catch (_: DateTimeException) {
        null
    }

    private fun readCache(): LiveSnapshot? =
        runCatching { json.decodeFromString(LiveSnapshot.serializer(), cacheFile.readText()) }.getOrNull()

    /** Кэш не обязателен: не записался — в следующий раз скачаем снова. */
    private fun writeCache(snapshot: LiveSnapshot) {
        runCatching {
            cacheFile.parentFile?.mkdirs()
            val temporary = File(cacheFile.parentFile, cacheFile.name + ".tmp")
            temporary.writeText(json.encodeToString(LiveSnapshot.serializer(), snapshot))
            Files.move(temporary.toPath(), cacheFile.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }

    /** Время последней неудачи лежит рядом с кэшем: движок собирается заново на каждое обновление виджета. */
    private val failureFile = File(cacheFile.parentFile, cacheFile.name + ".failed")

    private fun lastFailureEpochSecond(): Long? = runCatching { failureFile.readText().toLong() }.getOrNull()

    private fun rememberFailure() {
        runCatching {
            failureFile.parentFile?.mkdirs()
            failureFile.writeText(clock.instant().epochSecond.toString())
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

/** Обрывает загрузку, которая идёт дольше [limit]: тайм-аут соединения ограничивает только паузы, а не всё время. */
internal class TimeLimitedStream(input: InputStream, private val clock: Clock, private val limit: Duration) : FilterInputStream(input) {
    private val deadline = clock.instant() + limit

    override fun read(): Int = checked { super.read() }
    override fun read(buffer: ByteArray, offset: Int, length: Int): Int = checked { super.read(buffer, offset, length) }

    private fun checked(read: () -> Int): Int {
        if (clock.instant() > deadline) throw IOException("загрузка дольше ${limit.seconds} с")
        return read()
    }
}
