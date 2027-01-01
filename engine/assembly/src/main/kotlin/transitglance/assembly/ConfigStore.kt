package transitglance.assembly

import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Файлы конфига пользователя в папке приложения. Конфиг читают и виджет, и экран, в разных потоках, поэтому запись —
 * через соседний файл и замену одним шагом: прочитать половину нельзя, даже если телефон выключился посреди записи.
 *
 * Нечитаемый конфиг не роняет приложение: он откладывается в [broken], а вместо него берётся прежний или начальный.
 */
class ConfigStore(private val directory: File) {
    private val current = File(directory, "config.json")
    /** Конфиг до замены чужим файлом: одна копия, чтобы замену можно было отменить. */
    private val previous = File(directory, "config.previous.json")
    /** Конфиг, который не удалось прочитать: пользователь может скопировать из него свои настройки. */
    private val broken = File(directory, "config.broken.json")

    fun load(): UserConfig = synchronized(lock) {
        if (!current.exists()) return Defaults.firstRun.also(::save)
        try {
            UserConfig.parse(current.readText())
        } catch (_: IllegalArgumentException) {
            replace(current, broken)
            (runCatching { loadPrevious() }.getOrNull() ?: Defaults.firstRun).also(::save)
        }
    }

    fun save(config: UserConfig) = synchronized(lock) { write(current, UserConfig.format(config)) }

    val hasPrevious: Boolean get() = previous.exists()
    fun loadPrevious(): UserConfig = UserConfig.parse(previous.readText())
    fun keepPrevious() = synchronized(lock) { write(previous, UserConfig.format(load())) }

    /** Текст отложенного нечитаемого конфига; отдаётся один раз (файл остаётся под другим именем). */
    fun takeBroken(): String? = synchronized(lock) {
        if (!broken.exists()) return null
        broken.readText().also { replace(broken, File(directory, "config.broken.shown.json")) }
    }

    companion object {
        private val lock = Any()

        /** Записать файл целиком или не тронуть прежний. */
        fun write(file: File, text: String) {
            val temporary = File(file.parentFile, file.name + ".tmp")
            FileOutputStream(temporary).use { output ->
                output.write(text.toByteArray())
                // Без этого после внезапного выключения вместо нового файла может остаться пустой.
                output.fd.sync()
            }
            replace(temporary, file)
        }

        private fun replace(source: File, target: File) {
            Files.move(source.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }
}
