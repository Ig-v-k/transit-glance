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
    val timetable: TimetableConfig = TimetableConfig(),
    val journeys: List<JourneyConfig> = emptyList(),
    val display: DisplayConfig = DisplayConfig(),
    val selector: SelectorConfig = SelectorConfig.All,
    val adjusters: List<AdjusterConfig> = emptyList(),
    val hints: List<HintConfig> = emptyList(),
) {
    companion object {
        @OptIn(ExperimentalSerializationApi::class)
        val json = Json {
            ignoreUnknownKeys = true
            prettyPrint = true
            classDiscriminator = "type"
            encodeDefaults = true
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

@Serializable
data class JourneyConfig(val id: String, val label: String, val from: String, val to: String)

@Serializable
data class DisplayConfig(
    val departuresPerJourney: Int = 3,
    val lookaheadHours: Long = 24,
    /** Формат «сколько осталось»: long («через 9 мин»), short («9 мин»), minimal («9′»), none. */
    val countdown: String = "short",
)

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
