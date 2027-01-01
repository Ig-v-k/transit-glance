package transitglance.gtfs

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Компактное расписание: из полного GTFS (сотни МБ) остаются только поездки
 * пользователя. Хранится в JSON-файле (десятки КБ) и читается без интернета.
 */
@Serializable
data class CompactTimetable(
    val formatVersion: Int = FORMAT_VERSION,
    val sourceUrl: String,
    val importedAtEpochSecond: Long,
    val timeZone: String,
    /** Даты действия расписания, yyyyMMdd. */
    val validFrom: String?,
    val validUntil: String?,
    val journeys: List<CompactJourney>,
    /** serviceId -> даты (yyyyMMdd), в которые рейсы этого сервиса ходят. */
    val serviceDates: Map<String, List<String>>,
    /** Поездки, из которых собран файл ([GtfsImporter.specsKey]): другие поездки = пересобрать. */
    val journeySpecs: String? = null,
) {
    companion object {
        const val FORMAT_VERSION = 1
        private val json = Json { ignoreUnknownKeys = true; prettyPrint = false }

        fun read(file: File): CompactTimetable = json.decodeFromString(serializer(), file.readText())

        fun write(timetable: CompactTimetable, file: File) {
            file.parentFile?.mkdirs()
            val temporary = File(file.parentFile, file.name + ".tmp")
            temporary.writeText(json.encodeToString(serializer(), timetable))
            // Замена одним шагом; неудача — исключение, а не молчаливая потеря файла (File.renameTo вернул бы false).
            Files.move(temporary.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }
}

@Serializable
data class CompactStop(val id: String, val name: String, val lat: Double? = null, val lon: Double? = null)

@Serializable
data class CompactJourney(
    val id: String,
    val label: String,
    val from: CompactStop,
    val to: CompactStop,
    val trips: List<CompactTrip>,
)

/** Рейс поездки: времена в секундах от начала дня сервиса (GTFS допускает > 24:00). */
@Serializable
data class CompactTrip(
    val tripId: String,
    val serviceId: String,
    val line: String,
    val headsign: String,
    val departureSeconds: Int,
    val arrivalSeconds: Int,
    val fromStopSequence: Int,
    val toStopSequence: Int,
    val platform: String? = null,
)
