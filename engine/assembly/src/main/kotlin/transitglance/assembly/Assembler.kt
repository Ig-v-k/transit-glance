package transitglance.assembly

import transitglance.core.DepartureAdjuster
import transitglance.core.EngineSettings
import transitglance.core.GlanceEngine
import transitglance.core.HintProvider
import transitglance.core.HttpGet
import transitglance.core.JourneySelector
import transitglance.core.LocationProvider
import transitglance.core.TimetableSource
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
import transitglance.table.StopTableStore
import transitglance.table.TableJourneySpec
import transitglance.table.TableMissingException
import transitglance.table.TableTimetableSource
import java.io.File
import java.io.InputStream
import java.time.Clock
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalTime
import java.time.ZoneId

/** Что даёт платформа (Android, десктоп): файлы, сеть, часы, GPS, состояние сети, встроенные таблицы. */
data class Environment(
    val dataDir: File,
    val http: HttpGet,
    val clock: Clock = Clock.systemDefaultZone(),
    val locationProvider: LocationProvider = LocationProvider { null },
    val isOnWifi: () -> Boolean = { true },
    val isOnline: () -> Boolean = { true },
    /** Встроенная таблица линий по имени (`builtin:<имя>`): Android — assets, тесты — data/tables. */
    val openBuiltinTable: (String) -> InputStream? = { null },
)

/** Нет скачанного расписания: UI должен предложить обновить. */
class NoTimetableException : RuntimeException("Расписание ещё не скачано")

/** Состояние одного источника для экрана настроек. null в [status] = ещё не скачано. */
data class SourceState(val id: String, val status: TimetableStatus?, val error: String? = null)

/** Собирает движок и обновлялки расписаний из [UserConfig]. */
class Assembler(private val config: UserConfig, private val environment: Environment) {
    private val sources = config.effectiveSources()

    /** Файл компактного расписания GTFS-источника. */
    fun timetableFile(source: SourceConfig.Gtfs): File {
        val file = File(environment.dataDir, "timetable-${source.id}.json")
        // До профилей был один файл timetable.json: не перекачивать 30 МБ после обновления приложения.
        val legacy = File(environment.dataDir, "timetable.json")
        if (!file.exists() && legacy.exists() && source.id == "gtfs") legacy.renameTo(file)
        return file
    }

    /** Все ли расписания на месте (для первого запуска: если нет, сразу качать). */
    fun hasAllTimetables(): Boolean = sources.all { source ->
        when (source) {
            is SourceConfig.Gtfs -> journeysOf(source).isEmpty() || timetableFile(source).exists()
            is SourceConfig.Table -> tableStore(source).let { store -> store.isBuiltin || !store.needsUpdate() }
        }
    }

    /** Скачать и собрать все расписания сейчас (кнопка «Обновить»). Ошибка одного источника не мешает остальным. */
    fun updateTimetable() {
        updateSources(sources, onlyStale = false)
    }

    /** Обновить устаревшие источники, не глядя на «только Wi-Fi» (пользователь сам сохранил конфиг). */
    fun updateStaleTimetables(): Boolean = updateSources(sources, onlyStale = true)

    /** Фоновое обновление: только устаревшие и только при подходящей сети. true = что-то обновилось. */
    fun updateTimetableIfNeeded(): Boolean = updateSources(sources.filter(::mayDownload), onlyStale = true)

    /** Нужен ли фоновой задаче безлимитный интернет: все скачиваемые источники «только Wi-Fi». */
    fun needsUnmeteredNetwork(): Boolean = sources.all { source ->
        when (source) {
            is SourceConfig.Gtfs -> source.downloadOnlyOnWifi
            is SourceConfig.Table -> source.downloadOnlyOnWifi || tableStore(source).isBuiltin
        }
    }

    private fun mayDownload(source: SourceConfig): Boolean {
        val onlyWifi = when (source) {
            is SourceConfig.Gtfs -> source.downloadOnlyOnWifi
            is SourceConfig.Table -> source.downloadOnlyOnWifi
        }
        return environment.isOnline() && (!onlyWifi || environment.isOnWifi())
    }

    private fun updateSources(selected: List<SourceConfig>, onlyStale: Boolean): Boolean {
        val errors = mutableListOf<String>()
        var updated = false
        for (source in selected) {
            try {
                when (source) {
                    is SourceConfig.Gtfs -> {
                        // Источник без поездок не качаем: архив GTFS ~30 МБ.
                        if (journeysOf(source).isEmpty()) continue
                        val updater = timetableUpdater(source)
                        if (!onlyStale || updater.needsUpdate()) {
                            updater.update()
                            updated = true
                        }
                    }
                    is SourceConfig.Table -> {
                        val store = tableStore(source)
                        if (!store.isBuiltin && (!onlyStale || store.needsUpdate())) {
                            store.update()
                            updated = true
                        }
                    }
                }
            } catch (error: Exception) {
                errors += "${source.id}: ${error.message ?: error.javaClass.simpleName}"
            }
        }
        if (errors.isNotEmpty()) throw IllegalStateException(errors.joinToString("; "))
        return updated
    }

    internal fun timetableUpdater(source: SourceConfig.Gtfs): TimetableUpdater = TimetableUpdater(
        gtfsUrl = source.gtfsUrl,
        importer = GtfsImporter(
            journeysOf(source).map { JourneySpec(it.id, it.label, it.from, it.to) },
            TripFilter(source.agencies.toSet(), source.lines.toSet()),
        ),
        timetableFile = timetableFile(source),
        workDir = File(environment.dataDir, "work"),
        http = environment.http,
        policy = RefreshPolicy(source.maxAgeDays, source.refreshBeforeExpiryDays),
        clock = environment.clock,
    )

    private fun tableStore(source: SourceConfig.Table) = StopTableStore(
        url = source.url,
        cacheFile = File(environment.dataDir, "table-${source.id}.json"),
        http = environment.http,
        openBuiltin = environment.openBuiltinTable,
        maxAge = Duration.ofDays(source.maxAgeDays),
        clock = environment.clock,
    )

    private fun journeysOf(source: SourceConfig) = config.journeys.filter { config.sourceOf(it) == source.id }

    /** Состояние каждого источника (экран настроек). */
    fun sourceStates(): List<SourceState> = sources.map { source ->
        try {
            when (source) {
                is SourceConfig.Gtfs -> {
                    val file = timetableFile(source)
                    SourceState(source.id, if (file.exists()) CompactTimetableSource(CompactTimetable.read(file)).status() else null)
                }
                is SourceConfig.Table -> SourceState(source.id, TableTimetableSource(tableStore(source).load(), emptyList()).status())
            }
        } catch (_: TableMissingException) {
            SourceState(source.id, null)
        } catch (error: Exception) {
            SourceState(source.id, null, error.message)
        }
    }

    /** Остановки источника-таблицы (подсказка для выбора «от/до»); для GTFS — пусто (остановок тысячи). */
    fun stopNames(sourceId: String): List<String> {
        val source = sources.firstOrNull { it.id == sourceId } as? SourceConfig.Table ?: return emptyList()
        return tableStore(source).load().stopNames()
    }

    /** Id источников-таблиц (у них можно показать список остановок). */
    fun tableSourceIds(): List<String> = sources.filterIsInstance<SourceConfig.Table>().map { it.id }

    /** Движок профиля: его поездки (из любых источников), его выбор направления, поправки и подсказки. */
    fun engine(profileId: String? = null): GlanceEngine {
        val profile = config.resolve(config.profile(profileId))
        val needed = sources.filter { source -> profile.journeys.any { config.sourceOf(it) == source.id } }
        val timetables = needed.map(::timetableSource)
        return GlanceEngine(
            timetable = CompositeTimetableSource(timetables.map { it.source }, profile.journeys.map { it.id }),
            selector = selector(profile.selector),
            adjusters = profile.adjusters.filter { it.enabled }.map(::adjuster),
            hintProviders = profile.hints.filter { it.enabled }.map(::hintProvider),
            locationProvider = environment.locationProvider,
            clock = environment.clock,
            settings = EngineSettings(
                departuresPerJourney = profile.display.departuresPerJourney,
                lookahead = Duration.ofHours(profile.display.lookaheadHours),
                zone = timetables.firstOrNull()?.zone ?: ZoneId.of("Europe/Warsaw"),
            ),
        )
    }

    private class ZonedSource(val source: TimetableSource, val zone: ZoneId)

    private fun timetableSource(source: SourceConfig): ZonedSource = when (source) {
        is SourceConfig.Gtfs -> {
            val file = timetableFile(source)
            if (!file.exists()) throw NoTimetableException()
            val timetable = CompactTimetable.read(file)
            ZonedSource(CompactTimetableSource(timetable), ZoneId.of(timetable.timeZone))
        }
        is SourceConfig.Table -> {
            val table = try {
                tableStore(source).load()
            } catch (_: TableMissingException) {
                throw NoTimetableException()
            }
            val journeys = journeysOf(source).map { TableJourneySpec(it.id, it.label, it.from, it.to) }
            ZonedSource(TableTimetableSource(table, journeys), ZoneId.of(table.timeZone))
        }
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
