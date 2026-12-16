package transitglance.gtfs

import transitglance.core.HttpGet
import java.io.File
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Когда скачивать расписание заново. */
data class RefreshPolicy(
    /** Не старше стольких дней. */
    val maxAgeDays: Long = 7,
    /** Обновить заранее, если до конца действия осталось меньше стольких дней. */
    val beforeExpiryDays: Long = 3,
)

/**
 * Скачивание GTFS и сборка компактного расписания. Единственное место модуля с сетью.
 * Пока скачивание не удалось, телефон продолжает работать на старом файле.
 */
class TimetableUpdater(
    private val gtfsUrl: String,
    private val importer: GtfsImporter,
    private val timetableFile: File,
    private val workDir: File,
    private val http: HttpGet,
    private val policy: RefreshPolicy = RefreshPolicy(),
    private val clock: Clock = Clock.systemDefaultZone(),
) {
    fun needsUpdate(): Boolean {
        if (!timetableFile.exists()) return true
        val current = runCatching { CompactTimetable.read(timetableFile) }.getOrNull() ?: return true
        if (current.formatVersion != CompactTimetable.FORMAT_VERSION || current.sourceUrl != gtfsUrl) return true
        if (current.journeySpecs != importer.specsKey) return true
        val age = Duration.between(Instant.ofEpochSecond(current.importedAtEpochSecond), clock.instant())
        if (age.toDays() >= policy.maxAgeDays) return true
        val validUntil = current.validUntil?.let { LocalDate.parse(it, GtfsImporter.BASIC_DATE) } ?: return false
        val today = LocalDate.now(clock.withZone(ZoneId.of(current.timeZone)))
        return !today.plusDays(policy.beforeExpiryDays).isBefore(validUntil)
    }

    /** Скачивает и импортирует. Возвращает новое расписание; при ошибке бросает исключение, старый файл не трогает. */
    fun update(): CompactTimetable {
        workDir.mkdirs()
        val download = File(workDir, "gtfs-download.zip")
        try {
            http.open(gtfsUrl, Duration.ofMinutes(5)).use { input -> download.outputStream().use { input.copyTo(it) } }
            val timetable = importer.import(download, gtfsUrl, clock.instant())
            CompactTimetable.write(timetable, timetableFile)
            return timetable
        } finally {
            download.delete()
        }
    }

    fun updateIfNeeded(): CompactTimetable? = if (needsUpdate()) update() else null
}
