package transitglance.assembly

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/*
 * Конфиг пользователя (JSON). Полное описание полей: docs/CONFIG.md.
 * Каждый механизм = отдельный тип в своём списке ("type": ...). Новый механизм:
 * модуль в mechanisms/ + подкласс здесь + строка в Assembler (docs/HOWTO-new-mechanism.md).
 */

@Serializable
data class UserConfig(
    /** Язык текста подсказок в UI: ru, pl, en. */
    val language: String = "ru",
    /** Старый способ задать один GTFS-источник: используется, только если [sources] пуст. */
    val timetable: TimetableConfig? = null,
    /** Источники расписания (GTFS, таблицы линий). Пусто = один GTFS из [timetable] с id `gtfs`. */
    val sources: List<SourceConfig> = emptyList(),
    val journeys: List<JourneyConfig> = emptyList(),
    /** Настройки по умолчанию для всех профилей (профиль может переопределить любую из них). */
    val display: DisplayConfig = DisplayConfig(),
    val selector: SelectorConfig = SelectorConfig.All,
    val adjusters: List<AdjusterConfig> = emptyList(),
    val hints: List<HintConfig> = emptyList(),
    /** Профили = что и как показывает конкретный виджет. Пусто = один профиль `default` со всеми поездками. */
    val profiles: List<ProfileConfig> = emptyList(),
) {
    /** Источники с учётом старого поля [timetable]. */
    fun effectiveSources(): List<SourceConfig> = sources.ifEmpty { listOf((timetable ?: TimetableConfig()).toSource()) }

    /** Id источника поездки: явный или первый. */
    fun sourceOf(journey: JourneyConfig): String = journey.source ?: effectiveSources().first().id

    fun effectiveProfiles(): List<ProfileConfig> = profiles.ifEmpty { listOf(ProfileConfig(DEFAULT_PROFILE)) }

    /** Профиль по id; неизвестный или null = первый (виджет, добавленный до появления профилей). */
    fun profile(profileId: String?): ProfileConfig =
        effectiveProfiles().firstOrNull { it.id == profileId } ?: effectiveProfiles().first()

    /** Итоговые настройки профиля: его значения поверх общих. */
    fun resolve(profile: ProfileConfig): ResolvedProfile = ResolvedProfile(
        id = profile.id,
        name = profile.name.ifBlank { profile.id },
        // Порядок поездок = порядок в профиле (так они стоят на виджете), иначе порядок списка journeys.
        journeys = if (profile.journeys.isEmpty()) journeys else profile.journeys.mapNotNull { id -> journeys.firstOrNull { it.id == id } },
        display = profile.display ?: display,
        selector = profile.selector ?: selector,
        adjusters = profile.adjusters ?: adjusters,
        hints = profile.hints ?: hints,
    )

    companion object {
        const val DEFAULT_PROFILE = "default"

        @OptIn(ExperimentalSerializationApi::class)
        val json = Json {
            ignoreUnknownKeys = true
            prettyPrint = true
            classDiscriminator = "type"
            encodeDefaults = true
            // null = «не задано» (например, профиль берёт общее значение): в JSON не пишем.
            explicitNulls = false
            prettyPrintIndent = "  "
        }

        fun parse(text: String): UserConfig = json.decodeFromString(serializer(), text)
        fun format(config: UserConfig): String = json.encodeToString(serializer(), config)
    }
}

@Serializable
data class TimetableConfig(
    /** GTFS-архив. По умолчанию все польские железные дороги, включая SKM Trójmiasto. */
    val gtfsUrl: String = "https://mkuran.pl/gtfs/polish_trains.zip",
    /** agency_id перевозчиков; SKMT = PKP SKM w Trójmieście. Пусто = все. */
    val agencies: List<String> = listOf("SKMT"),
    /** Только эти линии (route_short_name). Пусто = все. */
    val lines: List<String> = emptyList(),
    val maxAgeDays: Long = 7,
    val refreshBeforeExpiryDays: Long = 3,
    /** Скачивать расписание только по Wi-Fi (архив ~30 МБ). */
    val downloadOnlyOnWifi: Boolean = true,
)

/** Перевод старого поля `timetable` в источник. */
fun TimetableConfig.toSource() = SourceConfig.Gtfs(
    id = "gtfs", gtfsUrl = gtfsUrl, agencies = agencies, lines = lines, maxAgeDays = maxAgeDays,
    refreshBeforeExpiryDays = refreshBeforeExpiryDays, downloadOnlyOnWifi = downloadOnlyOnWifi,
)

@Serializable
sealed interface SourceConfig {
    /** На него ссылаются поездки (`journeys[].source`). */
    val id: String

    /** GTFS-архив: скачивается и ужимается до поездок пользователя (ADR 0002). */
    @Serializable @SerialName("gtfs")
    data class Gtfs(
        override val id: String = "gtfs",
        val gtfsUrl: String = "https://mkuran.pl/gtfs/polish_trains.zip",
        val agencies: List<String> = listOf("SKMT"),
        val lines: List<String> = emptyList(),
        val maxAgeDays: Long = 7,
        val refreshBeforeExpiryDays: Long = 3,
        val downloadOnlyOnWifi: Boolean = true,
    ) : SourceConfig

    /** Таблица линий (docs/TABLE-FORMAT.md): `builtin:<имя>` из приложения или https://... (ADR 0005). */
    @Serializable @SerialName("table")
    data class Table(
        override val id: String = "table",
        val url: String,
        val maxAgeDays: Long = 7,
        val downloadOnlyOnWifi: Boolean = false,
    ) : SourceConfig
}

/** Поездка «от -> до». [source] = id источника; null = первый источник. */
@Serializable
data class JourneyConfig(val id: String, val label: String, val from: String, val to: String, val source: String? = null)

/**
 * Профиль: что и как показывает виджет. null = взять общее значение из корня конфига.
 * [journeys] пусто = все поездки (из любых источников: поезд и автобус на одном виджете).
 */
@Serializable
data class ProfileConfig(
    val id: String,
    val name: String = "",
    val journeys: List<String> = emptyList(),
    val display: DisplayConfig? = null,
    val selector: SelectorConfig? = null,
    val adjusters: List<AdjusterConfig>? = null,
    val hints: List<HintConfig>? = null,
)

/** Профиль после подстановки общих значений: то, что реально показывается. */
data class ResolvedProfile(
    val id: String,
    val name: String,
    val journeys: List<JourneyConfig>,
    val display: DisplayConfig,
    val selector: SelectorConfig,
    val adjusters: List<AdjusterConfig>,
    val hints: List<HintConfig>,
)

@Serializable
data class DisplayConfig(
    val departuresPerJourney: Int = 3,
    val lookaheadHours: Long = 24,
    /** Формат «сколько осталось»: long («через 9 мин»), short («9 мин»), tiny («9 м»), minimal («9′»), none. */
    val countdown: String = "short",
    /** Маленькая кнопка «обновить» в углу виджета. */
    val refreshButton: Boolean = true,
) {
    companion object {
        /** Допустимые значения [countdown], от длинного к короткому (= CountdownStyle в ui/text). */
        val COUNTDOWN_STYLES = listOf("long", "short", "tiny", "minimal", "none")
    }
}

@Serializable
sealed interface SelectorConfig {
    /** Показывать все поездки. */
    @Serializable @SerialName("all")
    data object All : SelectorConfig

    /** По времени суток. */
    @Serializable @SerialName("time-of-day")
    data class TimeOfDay(
        val rules: List<TimeRuleConfig> = emptyList(),
        val fallback: SelectorConfig = All,
    ) : SelectorConfig

    /** По GPS: поездки от ближайшей остановки. */
    @Serializable @SerialName("nearest")
    data class Nearest(
        val maxDistanceMeters: Double = 2000.0,
        val fallback: SelectorConfig = All,
    ) : SelectorConfig
}

@Serializable
data class TimeRuleConfig(
    /** "HH:mm" */
    val from: String,
    val to: String,
    val journeys: List<String>,
    /** MONDAY..SUNDAY; пусто = каждый день. */
    val days: List<String> = emptyList(),
)

@Serializable
sealed interface AdjusterConfig {
    val enabled: Boolean

    /** Живые опоздания из интернета. */
    @Serializable @SerialName("live")
    data class Live(
        override val enabled: Boolean = false,
        val url: String = "https://mkuran.pl/gtfs/polish_trains/updates.json",
        val cacheMinutes: Long = 5,
        val timeoutSeconds: Long = 6,
        val onlyOnWifi: Boolean = false,
        val agencies: List<String> = listOf("SKMT"),
    ) : AdjusterConfig

    /** Ручная поправка в минутах (может быть отрицательной). */
    @Serializable @SerialName("manual")
    data class Manual(
        override val enabled: Boolean = true,
        val minutes: Long = 0,
        val journeys: List<String> = emptyList(),
        val from: String? = null,
        val to: String? = null,
    ) : AdjusterConfig
}

@Serializable
sealed interface HintConfig {
    val enabled: Boolean

    /** «Выходи через N минут»: время пешком до остановки отправления, по поездкам. */
    @Serializable @SerialName("leave-in")
    data class LeaveIn(override val enabled: Boolean = true, val walkMinutes: Map<String, Long> = emptyMap()) : HintConfig

    /** Предупреждение о долгом перерыве между рейсами. */
    @Serializable @SerialName("gap")
    data class Gap(override val enabled: Boolean = true, val minutes: Long = 30) : HintConfig

    /** Предупреждение, что расписание заканчивается. */
    @Serializable @SerialName("timetable-freshness")
    data class TimetableFreshness(override val enabled: Boolean = true, val warnDays: Long = 2) : HintConfig
}
