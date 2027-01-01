package transitglance.assembly

import java.time.DayOfWeek
import java.time.LocalTime

/**
 * Компактный текстовый конфиг: то же, что JSON ([UserConfig]), но строками, удобно править на телефоне.
 * Описание: docs/CONFIG.md, раздел «Компактный текст». Перевод в обе стороны без потерь:
 * `parse(format(config))` даёт тот же конфиг (кроме выключенных и неизвестных записей).
 *
 * ```
 * source skm gtfs https://mkuran.pl/gtfs/polish_trains.zip agencies=SKMT
 * source pks table builtin:pks-starogard
 * journey bus-to-gdansk pks "Pruszcz Gd., Matejki" > "Gdańsk, D.A." "→ Gdańsk"
 * rows 3
 * profile bus "Автобус"
 *   journeys bus-to-gdansk
 *   leave-in bus-to-gdansk=5
 * ```
 */
object CompactConfig {
    class ParseException(val lineNumber: Int, message: String) : RuntimeException("строка $lineNumber: $message")

    /** Подсказка в начале текста: как добавить поездку и свой виджет. Комментарии при сохранении не хранятся. */
    val HELP = """
        |# Новая поездка — кнопка «+ поездка»:
        |#   journey имя pks "откуда" > "куда" "надпись"
        |# Свой виджет:
        |#   profile имя "Название"
        |#     journeys имя1 имя2
        """.trimMargin()

    fun format(config: UserConfig): String = buildString {
        appendLine(HELP)
        appendLine()
        appendLine("language ${config.language}")
        appendLine()
        appendLine("# источники расписания")
        for (source in config.effectiveSources()) appendLine(formatSource(source))
        appendLine()
        appendLine("# поездки")
        for (journey in config.journeys) {
            val source = journey.source?.let { " $it" } ?: ""
            appendLine("journey ${journey.id}$source ${quote(journey.from)} > ${quote(journey.to)} ${quote(journey.label)}")
        }
        appendLine()
        appendLine("# по умолчанию для всех профилей")
        formatDisplay(config.display).forEach(::appendLine)
        appendLine("select ${formatSelector(config.selector)}")
        formatAdjusters(config.adjusters).forEach(::appendLine)
        formatHints(config.hints).forEach(::appendLine)
        for (profile in config.profiles) {
            appendLine()
            appendLine("profile ${profile.id}" + if (profile.name.isNotBlank()) " ${quote(profile.name)}" else "")
            if (profile.journeys.isNotEmpty()) appendLine("  journeys ${profile.journeys.joinToString(" ")}")
            profile.display?.let { display -> formatDisplay(display).forEach { appendLine("  $it") } }
            profile.selector?.let { appendLine("  select ${formatSelector(it)}") }
            profile.adjusters?.let { adjusters -> formatAdjusters(adjusters).ifEmpty { listOf("adjusters none") }.forEach { appendLine("  $it") } }
            profile.hints?.let { hints -> formatHints(hints).ifEmpty { listOf("hints none") }.forEach { appendLine("  $it") } }
        }
    }.trimEnd() + "\n"

    fun parse(text: String): UserConfig = Parser().parse(text)

    // ---------- формат ----------

    private fun formatSource(source: SourceConfig): String = when (source) {
        is SourceConfig.Gtfs -> buildList {
            add("source ${source.id} gtfs ${source.gtfsUrl}")
            add("agencies=${source.agencies.joinToString(",")}")
            if (source.lines.isNotEmpty()) add("lines=${source.lines.joinToString(",")}")
            if (source.maxAgeDays != 7L) add("max-age=${source.maxAgeDays}")
            if (source.refreshBeforeExpiryDays != 3L) add("refresh-before=${source.refreshBeforeExpiryDays}")
            if (!source.downloadOnlyOnWifi) add("any-network")
        }.joinToString(" ")
        is SourceConfig.Table -> buildList {
            add("source ${source.id} table ${source.url}")
            if (source.maxAgeDays != 7L) add("max-age=${source.maxAgeDays}")
            if (source.downloadOnlyOnWifi) add("wifi-only")
        }.joinToString(" ")
    }

    private fun formatDisplay(display: DisplayConfig) = listOf(
        "rows ${display.departuresPerJourney}",
        "countdown ${display.countdown}",
        "ahead ${display.lookaheadHours}",
        "refresh-button " + if (display.refreshButton) "on" else "off",
    )

    private fun formatSelector(selector: SelectorConfig): String = when (selector) {
        SelectorConfig.All -> "all"
        is SelectorConfig.TimeOfDay -> "time " + selector.rules.joinToString("; ") { rule ->
            "${rule.from}-${rule.to} ${rule.journeys.joinToString(" ")}" +
                if (rule.days.isNotEmpty()) " days=${rule.days.joinToString(",")}" else ""
        } + fallback(selector.fallback)
        is SelectorConfig.Nearest -> "nearest ${number(selector.maxDistanceMeters)}" + fallback(selector.fallback)
    }

    private fun fallback(selector: SelectorConfig) = if (selector == SelectorConfig.All) "" else " | ${formatSelector(selector)}"

    private fun formatAdjusters(adjusters: List<AdjusterConfig>) = adjusters.map { adjuster ->
        when (adjuster) {
            is AdjusterConfig.Live -> buildList {
                val defaults = AdjusterConfig.Live()
                add("live " + if (adjuster.enabled) "on" else "off")
                if (adjuster.onlyOnWifi) add("wifi-only")
                if (adjuster.cacheMinutes != defaults.cacheMinutes) add("cache=${adjuster.cacheMinutes}")
                if (adjuster.timeoutSeconds != defaults.timeoutSeconds) add("timeout=${adjuster.timeoutSeconds}")
                if (adjuster.agencies != defaults.agencies) add("agencies=${adjuster.agencies.joinToString(",")}")
                if (adjuster.url != defaults.url) add("url=${adjuster.url}")
            }.joinToString(" ")
            is AdjusterConfig.Manual -> buildList {
                add("shift ${adjuster.minutes}")
                if (adjuster.journeys.isNotEmpty()) add("journeys=${adjuster.journeys.joinToString(",")}")
                if (adjuster.from != null || adjuster.to != null) add("${adjuster.from ?: "00:00"}-${adjuster.to ?: "00:00"}")
                if (!adjuster.enabled) add("off")
            }.joinToString(" ")
        }
    }

    private fun formatHints(hints: List<HintConfig>) = hints.map { hint ->
        val text = when (hint) {
            is HintConfig.LeaveIn -> "leave-in" + hint.walkMinutes.entries.joinToString("") { (journey, minutes) -> " $journey=$minutes" }
            is HintConfig.Gap -> "gap ${hint.minutes}"
            is HintConfig.TimetableFreshness -> "freshness ${hint.warnDays}"
        }
        if (hint.enabled) text else "$text off"
    }

    private fun number(value: Double) = if (value % 1.0 == 0.0) value.toLong().toString() else value.toString()

    private fun quote(text: String) = "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

    // ---------- разбор ----------

    private class Token(val text: String, val quoted: Boolean)

    private class Section {
        var display: DisplayConfig? = null
        var selector: SelectorConfig? = null
        var adjusters: MutableList<AdjusterConfig>? = null
        var hints: MutableList<HintConfig>? = null
    }

    private class Parser {
        private var lineNumber = 0
        private var language = "ru"
        private val sources = mutableListOf<SourceConfig>()
        private val journeys = mutableListOf<JourneyConfig>()
        private val root = Section()
        private val profiles = mutableListOf<Pair<ProfileConfig, Section>>()

        fun parse(text: String): UserConfig {
            for ((index, rawLine) in text.lines().withIndex()) {
                lineNumber = index + 1
                val line = rawLine.substringBeforeComment().trim()
                if (line.isEmpty()) continue
                parseLine(line)
            }
            val usedIds = journeys.map { it.id }
            journeys.groupBy { it.id }.filter { it.value.size > 1 }.keys.firstOrNull()?.let { fail("поездка '$it' задана дважды") }
            profiles.flatMap { it.first.journeys }.firstOrNull { it !in usedIds }?.let { fail("в профиле неизвестная поездка '$it'") }
            val sourceIds = sources.map { it.id }
            journeys.firstOrNull { it.source != null && sources.isNotEmpty() && it.source !in sourceIds }
                ?.let { fail("у поездки '${it.id}' неизвестный источник '${it.source}'") }
            return UserConfig(
                language = language,
                timetable = null,
                sources = sources.toList(),
                journeys = journeys.toList(),
                display = root.display ?: DisplayConfig(),
                selector = root.selector ?: SelectorConfig.All,
                adjusters = root.adjusters?.toList() ?: emptyList(),
                hints = root.hints?.toList() ?: emptyList(),
                profiles = profiles.map { (profile, section) ->
                    profile.copy(
                        display = section.display,
                        selector = section.selector,
                        adjusters = section.adjusters?.toList(),
                        hints = section.hints?.toList(),
                    )
                },
            )
        }

        private fun String.substringBeforeComment(): String {
            var quoted = false
            for ((index, char) in withIndex()) {
                if (char == '"' && (index == 0 || this[index - 1] != '\\')) quoted = !quoted
                if (char == '#' && !quoted) return substring(0, index)
            }
            return this
        }

        private fun parseLine(line: String) {
            val keyword = line.substringBefore(' ')
            val rest = line.substringAfter(' ', "").trim()
            val section = profiles.lastOrNull()?.second ?: root
            when (keyword) {
                "language" -> language = rest.ifEmpty { fail("нужен язык: ru, pl, en") }
                // Источники и поездки общие: строку можно дописать в любое место, даже после профилей.
                "source" -> sources += parseSource(tokens(rest))
                "journey" -> journeys += parseJourney(tokens(rest))
                "profile" -> {
                    val words = tokens(rest)
                    val id = words.getOrNull(0)?.text ?: fail("нужен id профиля")
                    if (profiles.any { it.first.id == id }) fail("профиль '$id' задан дважды")
                    profiles += ProfileConfig(id, words.getOrNull(1)?.text ?: "") to Section()
                }
                "journeys" -> {
                    val current = profiles.lastOrNull() ?: fail("journeys — только внутри profile")
                    profiles[profiles.lastIndex] = current.first.copy(journeys = tokens(rest).map { it.text }) to current.second
                }
                "rows" -> section.display = display(section).copy(departuresPerJourney = positive(rest, keyword).toInt())
                "countdown" -> {
                    if (rest !in DisplayConfig.COUNTDOWN_STYLES) fail("countdown: ${DisplayConfig.COUNTDOWN_STYLES.joinToString(", ")}")
                    section.display = display(section).copy(countdown = rest)
                }
                "ahead" -> section.display = display(section).copy(lookaheadHours = positive(rest, keyword))
                "refresh-button" -> section.display = display(section).copy(
                    refreshButton = when (rest) {
                        "on" -> true
                        "off" -> false
                        else -> fail("refresh-button: on или off")
                    },
                )
                "select" -> section.selector = parseSelector(rest)
                "live", "shift" -> (section.adjusters ?: mutableListOf<AdjusterConfig>().also { section.adjusters = it }) +=
                    parseAdjuster(keyword, tokens(rest))
                "adjusters" -> if (rest == "none") section.adjusters = mutableListOf() else fail("adjusters: только 'none'")
                "leave-in", "gap", "freshness" -> (section.hints ?: mutableListOf<HintConfig>().also { section.hints = it }) +=
                    parseHint(keyword, tokens(rest))
                "hints" -> if (rest == "none") section.hints = mutableListOf() else fail("hints: только 'none'")
                else -> fail("неизвестная настройка '$keyword'")
            }
        }

        /** Профиль наследует общий display и меняет только названные поля. */
        private fun display(section: Section) = section.display ?: if (section === root) DisplayConfig() else root.display ?: DisplayConfig()

        private fun parseSource(words: List<Token>): SourceConfig {
            if (words.size < 3) fail("source <id> gtfs|table <адрес> [параметры]")
            val (id, type, url) = words.take(3).map { it.text }
            val options = options(words.drop(3))
            return when (type) {
                "gtfs" -> SourceConfig.Gtfs(
                    id = id, gtfsUrl = url,
                    agencies = options["agencies"]?.split(',')?.filter { it.isNotBlank() } ?: listOf("SKMT"),
                    lines = options["lines"]?.split(',')?.filter { it.isNotBlank() } ?: emptyList(),
                    maxAgeDays = options["max-age"]?.let { long(it, "max-age") } ?: 7,
                    refreshBeforeExpiryDays = options["refresh-before"]?.let { long(it, "refresh-before") } ?: 3,
                    downloadOnlyOnWifi = "any-network" !in options,
                )
                "table" -> SourceConfig.Table(
                    id = id, url = url,
                    maxAgeDays = options["max-age"]?.let { long(it, "max-age") } ?: 7,
                    downloadOnlyOnWifi = "wifi-only" in options,
                )
                else -> fail("тип источника: gtfs или table, а не '$type'")
            }
        }

        private fun parseJourney(words: List<Token>): JourneyConfig {
            val id = words.getOrNull(0)?.takeUnless { it.quoted }?.text
                ?: fail("journey <имя> <источник> \"откуда\" > \"куда\" \"надпись\", например: journey bus-to-gdansk pks \"Pruszcz Gd., Matejki\" > \"Gdańsk, D.A.\"")
            var index = 1
            val source = words.getOrNull(index)?.takeUnless { it.quoted }?.text?.also { index++ }
            val from = words.getOrNull(index)?.text ?: fail("нет остановки «от»")
            if (words.getOrNull(index + 1)?.text != ">" || words[index + 1].quoted) fail("между «от» и «до» нужен знак >")
            val to = words.getOrNull(index + 2)?.text ?: fail("нет остановки «до»")
            val label = words.getOrNull(index + 3)?.text ?: "→ $to"
            if (words.size > index + 4) fail("лишнее после надписи: '${words[index + 4].text}'")
            return JourneyConfig(id, label, from, to, source)
        }

        private fun parseSelector(text: String): SelectorConfig {
            val levels = text.split('|').map { it.trim() }
            return levels.foldRight(SelectorConfig.All as SelectorConfig?) { level, fallback -> parseSelectorLevel(level, fallback) }!!
        }

        private fun parseSelectorLevel(text: String, fallback: SelectorConfig?): SelectorConfig {
            val type = text.substringBefore(' ')
            val rest = text.substringAfter(' ', "").trim()
            val next = fallback ?: SelectorConfig.All
            return when (type) {
                "all" -> SelectorConfig.All
                "nearest" -> SelectorConfig.Nearest(rest.ifEmpty { "2000" }.toDoubleOrNull() ?: fail("nearest <метров>"), next)
                "time" -> SelectorConfig.TimeOfDay(
                    rest.split(';').map { it.trim() }.filter { it.isNotEmpty() }.map(::parseTimeRule).ifEmpty { fail("time: нужны правила") },
                    next,
                )
                else -> fail("select: all, time или nearest, а не '$type'")
            }
        }

        private fun parseTimeRule(text: String): TimeRuleConfig {
            val words = text.split(Regex("\\s+"))
            val window = words.first()
            val match = Regex("(\\d{1,2}:\\d{2})-(\\d{1,2}:\\d{2})").matchEntire(window) ?: fail("окно времени HH:MM-HH:MM, а не '$window'")
            val days = words.firstOrNull { it.startsWith("days=") }?.removePrefix("days=")?.split(',')?.map(::day) ?: emptyList()
            val journeyIds = words.drop(1).filterNot { it.startsWith("days=") }
            if (journeyIds.isEmpty()) fail("в правиле $window нет поездок")
            return TimeRuleConfig(time(match.groupValues[1]), time(match.groupValues[2]), journeyIds, days)
        }

        private fun parseAdjuster(keyword: String, words: List<Token>): AdjusterConfig {
            val enabled = words.none { it.text == "off" }
            return when (keyword) {
                "live" -> {
                    val options = options(words.filterNot { it.text == "on" || it.text == "off" })
                    val defaults = AdjusterConfig.Live()
                    AdjusterConfig.Live(
                        enabled = enabled,
                        url = options["url"] ?: defaults.url,
                        cacheMinutes = options["cache"]?.let { long(it, "cache") } ?: defaults.cacheMinutes,
                        timeoutSeconds = options["timeout"]?.let { long(it, "timeout") } ?: defaults.timeoutSeconds,
                        onlyOnWifi = "wifi-only" in options,
                        agencies = options["agencies"]?.split(',')?.filter { it.isNotBlank() } ?: defaults.agencies,
                    )
                }
                else -> {
                    val minutes = words.firstOrNull()?.text?.toLongOrNull() ?: fail("shift <минут> [journeys=a,b] [HH:MM-HH:MM]")
                    val window = words.drop(1).firstOrNull { it.text.contains(':') }?.text
                        ?.let { Regex("(\\d{1,2}:\\d{2})-(\\d{1,2}:\\d{2})").matchEntire(it) ?: fail("окно HH:MM-HH:MM, а не '$it'") }
                    AdjusterConfig.Manual(
                        enabled = enabled,
                        minutes = minutes,
                        journeys = options(words.drop(1))["journeys"]?.split(',')?.filter { it.isNotBlank() } ?: emptyList(),
                        from = window?.let { time(it.groupValues[1]) },
                        to = window?.let { time(it.groupValues[2]) },
                    )
                }
            }
        }

        private fun parseHint(keyword: String, words: List<Token>): HintConfig {
            val enabled = words.none { it.text == "off" }
            val values = words.filterNot { it.text == "off" }
            return when (keyword) {
                "leave-in" -> HintConfig.LeaveIn(enabled, values.associate { word ->
                    val (journey, minutes) = word.text.split('=').takeIf { it.size == 2 } ?: fail("leave-in <поездка>=<минут> ...")
                    journey to long(minutes, "leave-in")
                })
                "gap" -> HintConfig.Gap(enabled, values.firstOrNull()?.let { long(it.text, keyword) } ?: 30)
                else -> HintConfig.TimetableFreshness(enabled, values.firstOrNull()?.let { long(it.text, keyword) } ?: 2)
            }
        }

        /** key=value и флаги без значения. */
        private fun options(words: List<Token>): Map<String, String> = words.associate { word ->
            if ('=' in word.text) word.text.substringBefore('=') to word.text.substringAfter('=') else word.text to ""
        }

        private fun time(text: String): String {
            val padded = if (text.length == 4) "0$text" else text
            return if (runCatching { LocalTime.parse(padded) }.isSuccess) padded else fail("нет такого времени: '$text'")
        }

        private fun day(text: String): String = text.uppercase().takeIf { day -> DayOfWeek.entries.any { it.name == day } }
            ?: fail("день недели: ${DayOfWeek.entries.joinToString(", ")}, а не '$text'")

        private fun positive(text: String, name: String) = text.toIntOrNull()?.takeIf { it > 0 }?.toLong() ?: fail("$name: нужно число больше нуля, а не '$text'")
        private fun long(text: String, name: String) = text.toLongOrNull() ?: fail("$name: нужно число, а не '$text'")

        private fun tokens(text: String): List<Token> {
            val result = mutableListOf<Token>()
            var index = 0
            while (index < text.length) {
                val char = text[index]
                when {
                    char.isWhitespace() -> index++
                    char == '"' -> {
                        val value = StringBuilder()
                        index++
                        while (index < text.length && text[index] != '"') {
                            if (text[index] == '\\' && index + 1 < text.length) index++
                            value.append(text[index])
                            index++
                        }
                        if (index >= text.length) fail("не закрыта кавычка")
                        index++
                        result += Token(value.toString(), quoted = true)
                    }
                    else -> {
                        val start = index
                        while (index < text.length && !text[index].isWhitespace() && text[index] != '"') index++
                        result += Token(text.substring(start, index), quoted = false)
                    }
                }
            }
            return result
        }

        private fun fail(message: String): Nothing = throw ParseException(lineNumber, message)
    }
}
