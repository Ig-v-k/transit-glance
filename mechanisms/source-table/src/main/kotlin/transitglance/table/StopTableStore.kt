package transitglance.table

import transitglance.core.HttpGet
import java.io.File
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.Clock
import java.time.Duration
import java.time.Instant

/** Таблица ещё не скачана (адрес http/https, а кэша нет). */
class TableMissingException(url: String) : RuntimeException("Таблица ещё не скачана: $url")

/**
 * Откуда берётся таблица:
 * - `builtin:<имя>` — файл, встроенный в приложение (data/tables/<имя>.json), сеть не нужна;
 * - `https://...`, `file:...` — скачивается и хранится в [cacheFile], обновляется раз в [maxAge].
 */
class StopTableStore(
    private val url: String,
    private val cacheFile: File,
    private val http: HttpGet,
    private val openBuiltin: (String) -> InputStream?,
    private val maxAge: Duration = Duration.ofDays(7),
    private val clock: Clock = Clock.systemDefaultZone(),
) {
    val isBuiltin: Boolean get() = url.startsWith(BUILTIN_PREFIX)

    fun load(): StopTable {
        if (isBuiltin) {
            val name = url.removePrefix(BUILTIN_PREFIX)
            val stream = openBuiltin(name) ?: throw TableException("Нет встроенной таблицы '$name'")
            return StopTable.parse(stream.bufferedReader(Charsets.UTF_8).use { it.readText() })
        }
        if (!cacheFile.exists()) throw TableMissingException(url)
        return StopTable.parse(cacheFile.readText(Charsets.UTF_8))
    }

    fun needsUpdate(): Boolean {
        if (isBuiltin) return false
        if (!cacheFile.exists() || sourceMarker().readTextOrNull() != url) return true
        val age = Duration.between(Instant.ofEpochMilli(cacheFile.lastModified()), clock.instant())
        return age >= maxAge
    }

    /** Скачать, проверить и сохранить. Ошибка = исключение, старый файл остаётся. */
    fun update() {
        if (isBuiltin) return
        val text = http.open(url, Duration.ofSeconds(30)).bufferedReader(Charsets.UTF_8).use { it.readText() }
        StopTable.parse(text)
        cacheFile.parentFile?.mkdirs()
        val temporary = File(cacheFile.parentFile, cacheFile.name + ".tmp")
        temporary.writeText(text, Charsets.UTF_8)
        Files.move(temporary.toPath(), cacheFile.toPath(), StandardCopyOption.REPLACE_EXISTING)
        sourceMarker().writeText(url)
    }

    private fun sourceMarker() = File(cacheFile.parentFile, cacheFile.name + ".url")
    private fun File.readTextOrNull(): String? = if (exists()) readText() else null

    companion object {
        const val BUILTIN_PREFIX = "builtin:"
    }
}
