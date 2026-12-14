package transitglance.assembly

import transitglance.core.DepartureAdjuster
import transitglance.core.EngineSettings
import transitglance.core.GlanceEngine
import transitglance.core.HintProvider
import transitglance.core.HttpGet
import transitglance.core.JourneySelector
import transitglance.core.LocationProvider
import transitglance.core.TimetableStatus
import transitglance.gtfs.CompactTimetable
import transitglance.gtfs.CompactTimetableSource
import transitglance.gtfs.GtfsImporter
import transitglance.gtfs.JourneySpec
import transitglance.gtfs.RefreshPolicy
import transitglance.gtfs.TimetableUpdater
import transitglance.gtfs.TripFilter
import transitglance.hints.GapHint
import transitglance.hints.LeaveInHint
import transitglance.hints.TimetableFreshnessHint
import transitglance.live.LiveDelayAdjuster
import transitglance.live.LiveSettings
import transitglance.manual.ManualOffsetAdjuster
import transitglance.manual.OffsetRule
import transitglance.select.AllJourneysSelector
import transitglance.select.NearestOriginSelector
import transitglance.select.TimeOfDaySelector
import transitglance.select.TimeWindowRule
import java.io.File
import java.time.Clock
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalTime
import java.time.ZoneId

/** Что даёт платформа (Android, десктоп): файлы, сеть, часы, GPS, состояние сети. */
data class Environment(
    val dataDir: File,
    val http: HttpGet,
    val clock: Clock = Clock.systemDefaultZone(),
    val locationProvider: LocationProvider = LocationProvider { null },
    val isOnWifi: () -> Boolean = { true },
    val isOnline: () -> Boolean = { true },
)

/** Нет скачанного расписания: UI должен предложить обновить. */
class NoTimetableException : RuntimeException("Расписание ещё не скачано")

/** Собирает движок и обновлялку расписания из [UserConfig]. */
class Assembler(private val config: UserConfig, private val environment: Environment) {
    val timetableFile = File(environment.dataDir, "timetable.json")

    /** Скачать и собрать расписание сейчас (кнопка «Обновить»). Ошибка = исключение, старое расписание остаётся. */
    fun updateTimetable() {
        timetableUpdater().update()
    }

    /** Обновить, только если расписание устарело. true = обновлено. */
    fun updateTimetableIfNeeded(): Boolean = timetableUpdater().updateIfNeeded() != null

    internal fun timetableUpdater(): TimetableUpdater = TimetableUpdater(
        gtfsUrl = config.timetable.gtfsUrl,
        importer = GtfsImporter(
            config.journeys.map { JourneySpec(it.id, it.label, it.from, it.to) },
            TripFilter(config.timetable.agencies.toSet(), config.timetable.lines.toSet()),
        ),
        timetableFile = timetableFile,
        workDir = File(environment.dataDir, "work"),
        http = environment.http,
        policy = RefreshPolicy(config.timetable.maxAgeDays, config.timetable.refreshBeforeExpiryDays),
        clock = environment.clock,
    )

    /** Можно ли сейчас качать расписание (настройка «только Wi-Fi»). */
    fun mayDownloadTimetable(): Boolean =
        environment.isOnline() && (!config.timetable.downloadOnlyOnWifi || environment.isOnWifi())

    /** Состояние скачанного расписания или null, если его ещё нет. */
    fun timetableStatus(): TimetableStatus? =
        if (timetableFile.exists()) runCatching { CompactTimetableSource(CompactTimetable.read(timetableFile)).status() }.getOrNull()
        else null

    fun engine(): GlanceEngine {
        if (!timetableFile.exists()) throw NoTimetableException()
        val timetable = CompactTimetable.read(timetableFile)
        return GlanceEngine(
            timetable = CompactTimetableSource(timetable),
            selector = selector(config.selector),
            adjusters = config.adjusters.filter { it.enabled }.map(::adjuster),
            hintProviders = config.hints.filter { it.enabled }.map(::hintProvider),
            locationProvider = environment.locationProvider,
            clock = environment.clock,
            settings = EngineSettings(
                departuresPerJourney = config.display.departuresPerJourney,
                lookahead = Duration.ofHours(config.display.lookaheadHours),
                zone = ZoneId.of(timetable.timeZone),
            ),
        )
    }

    private fun selector(selectorConfig: SelectorConfig): JourneySelector = when (selectorConfig) {
        SelectorConfig.All -> AllJourneysSelector()
        is SelectorConfig.TimeOfDay -> TimeOfDaySelector(
            selectorConfig.rules.map { rule ->
                TimeWindowRule(
                    LocalTime.parse(rule.from), LocalTime.parse(rule.to), rule.journeys,
                    rule.days.map { DayOfWeek.valueOf(it.uppercase()) }.toSet(),
                )
            },
            selector(selectorConfig.fallback),
        )
        is SelectorConfig.Nearest -> NearestOriginSelector(selectorConfig.maxDistanceMeters, selector(selectorConfig.fallback))
    }

    private fun adjuster(adjusterConfig: AdjusterConfig): DepartureAdjuster = when (adjusterConfig) {
        is AdjusterConfig.Live -> LiveDelayAdjuster(
            LiveSettings(
                url = adjusterConfig.url,
                cacheTtl = Duration.ofMinutes(adjusterConfig.cacheMinutes),
                timeout = Duration.ofSeconds(adjusterConfig.timeoutSeconds),
                agencies = adjusterConfig.agencies.toSet(),
            ),
            http = environment.http,
            cacheFile = File(environment.dataDir, "live-cache.json"),
            clock = environment.clock,
            canUseNetwork = { environment.isOnline() && (!adjusterConfig.onlyOnWifi || environment.isOnWifi()) },
        )
        is AdjusterConfig.Manual -> ManualOffsetAdjuster(listOf(
            OffsetRule(
                Duration.ofMinutes(adjusterConfig.minutes),
                adjusterConfig.journeys.toSet(),
                adjusterConfig.from?.let(LocalTime::parse),
                adjusterConfig.to?.let(LocalTime::parse),
            ),
        ))
    }

    private fun hintProvider(hintConfig: HintConfig): HintProvider = when (hintConfig) {
        is HintConfig.LeaveIn -> LeaveInHint(hintConfig.walkMinutes.mapValues { (_, minutes) -> Duration.ofMinutes(minutes) })
        is HintConfig.Gap -> GapHint(Duration.ofMinutes(hintConfig.minutes))
        is HintConfig.TimetableFreshness -> TimetableFreshnessHint(hintConfig.warnDays)
    }
}
