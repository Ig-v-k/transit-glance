package transitglance.assembly

/**
 * Конфиг как файл: отправить другому человеку или перенести на новый телефон (ADR 0008).
 * Внутри обычный компактный текст ([CompactConfig]): его можно прочитать и поправить в любом редакторе.
 * Файл приходит от другого человека, поэтому при чтении он проверяется строже, чем текст из своего редактора.
 */
object SharedConfig {
    const val FILE_NAME = "transit-glance-config.txt"

    /** Обычный конфиг занимает 1–3 КБ; всё, что больше предела, — не конфиг. */
    const val MAX_BYTES = 256 * 1024

    class InvalidFileException(message: String) : RuntimeException(message)

    fun write(config: UserConfig): String =
        "# Transit Glance: конфиг. Открыть: приложение → «Открыть конфиг из файла».\n" + CompactConfig.format(config)

    /** Компактный текст или JSON. Ошибка строки — [CompactConfig.ParseException] с её номером. */
    fun read(text: String): UserConfig {
        val content = text.removePrefix("\uFEFF")
        val config = if (content.trimStart().startsWith("{")) UserConfig.parse(content) else CompactConfig.parse(content)
        if (config.journeys.isEmpty()) throw InvalidFileException("В файле нет ни одной поездки: это не конфиг Transit Glance")
        // Проверяем и выключенные опоздания: их могут включить потом одной галочкой.
        addresses(config, liveDelays(config)).firstOrNull { !it.startsWith("https://") }
            ?.let { throw InvalidFileException("Адрес не https: $it") }
        return config
    }

    /** Адреса, с которых конфиг будет скачивать данные: пользователь видит их до замены своего конфига. */
    fun addresses(config: UserConfig): List<String> = addresses(config, liveDelays(config).filter { it.enabled })

    private fun liveDelays(config: UserConfig): List<AdjusterConfig.Live> =
        (config.adjusters + config.profiles.flatMap { it.adjusters.orEmpty() }).filterIsInstance<AdjusterConfig.Live>()

    private fun addresses(config: UserConfig, liveDelays: List<AdjusterConfig.Live>): List<String> {
        val sourceAddresses = config.effectiveSources().map { source ->
            when (source) {
                is SourceConfig.Gtfs -> source.gtfsUrl
                is SourceConfig.Table -> source.url
            }
        }
        return (sourceAddresses + liveDelays.map { it.url }).filterNot { it.startsWith("builtin:") }.distinct()
    }
}
