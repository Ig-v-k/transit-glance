package transitglance.android

import android.Manifest
import android.app.Activity
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import transitglance.assembly.AdjusterConfig
import transitglance.assembly.Assembler
import transitglance.assembly.CompactConfig
import transitglance.assembly.ResolvedProfile
import transitglance.assembly.Defaults
import transitglance.assembly.NoTimetableException
import transitglance.assembly.SelectorConfig
import transitglance.assembly.UserConfig
import transitglance.text.BoardFormatter
import transitglance.text.CountdownStyle
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.Executors

/**
 * Экран приложения: табло (как на виджете) и настройки.
 * Частые настройки вынесены в элементы управления, все остальные доступны в JSON-конфиге.
 * Экран строится кодом, без XML: весь UI в одном файле. У полей ввода постоянные id (values/ids.xml): по ним Android
 * возвращает недописанный текст после поворота экрана или выгрузки приложения.
 */
class MainActivity : Activity() {
    private companion object {
        /** Заглушки шаблона «+ поездка»: их по очереди заменяют остановки из «Остановки таблиц». */
        const val FROM_PLACEHOLDER = "\"откуда\""
        const val TO_PLACEHOLDER = "\"куда\""
    }

    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val selectorKeys = listOf("all", "time-of-day", "nearest")

    private val shareSection = ShareSection(
        activity = this,
        executor = executor,
        validate = ::validateTables,
        apply = ::applyEditedConfig,
        showMessage = ::showLongMessage,
    )

    private lateinit var boardView: TextView
    private lateinit var statusView: TextView
    private lateinit var backgroundView: TextView
    private lateinit var backgroundButton: Button
    private lateinit var selectorSpinner: Spinner
    private lateinit var countdownSpinner: Spinner
    private lateinit var liveCheckBox: CheckBox
    private lateinit var liveWifiCheckBox: CheckBox
    private lateinit var manualMinutesInput: EditText
    private lateinit var compactEditor: EditText
    private lateinit var configEditor: EditText

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(buildLayout())
        showConfig(AndroidPlatform.loadConfig(this))
        AndroidPlatform.configStore(this).takeBroken()?.let { text ->
            showLongMessage(R.string.config_broken_title, getString(R.string.config_broken_text, text))
        }
        refreshBoard()
        TimetableUpdateJob.schedule(this)
        WidgetScheduler.scheduleMinuteTicks(this)
        if (!AndroidPlatform.assembler(this).hasAllTimetables()) updateTimetable(onlyStale = true)
    }

    /** Начатое скачивание закончится само; поток после него освободится. */
    override fun onDestroy() {
        super.onDestroy()
        executor.shutdown()
    }

    /** Показать результат фоновой работы, если экран ещё открыт: диалог на закрытом экране роняет приложение. */
    private fun onScreen(action: () -> Unit) = mainHandler.post { if (!isFinishing && !isDestroyed) action() }

    /** Вернулись из настроек батареи: показать новое состояние. */
    override fun onResume() {
        super.onResume()
        showBackgroundState()
    }

    @Deprecated("Замена (Activity Result API) есть только в AndroidX, ADR 0003")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: android.content.Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        shareSection.onActivityResult(requestCode, resultCode, data)
    }

    private fun buildLayout(): View {
        val padding = (16 * resources.displayMetrics.density).toInt()
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(padding, padding, padding, padding)
        }
        boardView = TextView(this).apply { typeface = Typeface.MONOSPACE; textSize = 16f }
        statusView = TextView(this).apply { textSize = 12f }
        column.addView(boardView)
        column.addView(statusView)
        column.addView(Button(this).apply {
            setText(R.string.add_widget)
            setOnClickListener { requestPinWidget() }
        })
        column.addView(Button(this).apply {
            setText(R.string.update_timetable)
            setOnClickListener { updateTimetable() }
        })
        column.addView(label(R.string.share_label))
        shareSection.addTo(column)
        column.addView(label(R.string.background_label))
        backgroundView = TextView(this).apply { textSize = 13f }
        backgroundButton = Button(this)
        column.addView(backgroundView)
        column.addView(backgroundButton)

        column.addView(label(R.string.selector_label))
        selectorSpinner = Spinner(this).apply {
            id = R.id.selector
            adapter = ArrayAdapter(
                this@MainActivity, android.R.layout.simple_spinner_dropdown_item,
                listOf(getString(R.string.selector_all), getString(R.string.selector_time), getString(R.string.selector_gps)),
            )
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                    if (selectorKeys[position] == "nearest") requestLocationPermission()
                }
                override fun onNothingSelected(parent: AdapterView<*>?) = Unit
            }
        }
        column.addView(selectorSpinner)
        column.addView(label(R.string.countdown_label))
        countdownSpinner = Spinner(this).apply {
            id = R.id.countdown
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, CountdownStyle.entries.map(::countdownSample))
        }
        column.addView(countdownSpinner)
        liveCheckBox = CheckBox(this).apply { id = R.id.live; setText(R.string.live_label) }
        liveWifiCheckBox = CheckBox(this).apply { id = R.id.live_wifi; setText(R.string.live_wifi_label) }
        column.addView(liveCheckBox)
        column.addView(liveWifiCheckBox)
        column.addView(label(R.string.manual_label))
        manualMinutesInput = EditText(this).apply {
            id = R.id.manual_minutes
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_SIGNED
        }
        column.addView(manualMinutesInput)
        column.addView(Button(this).apply {
            setText(R.string.save)
            setOnClickListener { saveQuickSettings() }
        })

        column.addView(label(R.string.compact_label))
        compactEditor = EditText(this).apply {
            id = R.id.compact_editor
            typeface = Typeface.MONOSPACE
            textSize = 12f
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        }
        column.addView(compactEditor)
        column.addView(Button(this).apply {
            setText(R.string.save)
            setOnClickListener { saveCompactConfig() }
        })
        column.addView(Button(this).apply {
            setText(R.string.add_journey)
            setOnClickListener { addJourneyTemplate() }
        })
        column.addView(Button(this).apply {
            setText(R.string.show_stops)
            setOnClickListener { showStops() }
        })

        column.addView(label(R.string.advanced_label))
        configEditor = EditText(this).apply {
            id = R.id.json_editor
            typeface = Typeface.MONOSPACE
            textSize = 12f
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        }
        column.addView(configEditor)
        column.addView(Button(this).apply {
            setText(R.string.save)
            setOnClickListener { saveJsonConfig() }
        })
        // Android 15+ рисует окно под системными панелями: отступаем на их высоту.
        return ScrollView(this).apply {
            addView(column)
            setOnApplyWindowInsetsListener { view, insets ->
                @Suppress("DEPRECATION")
                view.setPadding(insets.systemWindowInsetLeft, insets.systemWindowInsetTop, insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
                insets
            }
        }
    }

    /**
     * Как часто Android даёт обновлять виджет и кнопка, чтобы это изменить: снять оптимизацию батареи
     * (системный диалог) или вернуть/поменять её в настройках приложения (там же «Батарея: ограничено»).
     */
    private fun showBackgroundState() {
        val state = AndroidPlatform.backgroundState(this)
        backgroundView.setText(
            when (state) {
                BackgroundState.UNLIMITED -> R.string.background_unlimited
                BackgroundState.ACTIVE_FOR_NOW -> R.string.background_active_for_now
                BackgroundState.THROTTLED -> R.string.background_throttled
                BackgroundState.RESTRICTED -> R.string.background_restricted
            },
        )
        val asksForExemption = state == BackgroundState.ACTIVE_FOR_NOW || state == BackgroundState.THROTTLED
        backgroundButton.setText(if (asksForExemption) R.string.background_allow else R.string.background_settings)
        backgroundButton.setOnClickListener { if (asksForExemption) requestBatteryExemption() else openAppSettings() }
    }

    private fun requestBatteryExemption() {
        val intent = android.content.Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
            .setData(android.net.Uri.parse("package:$packageName"))
        // Некоторые прошивки не показывают диалог: тогда общий список оптимизации батареи.
        runCatching { startActivity(intent) }
            .onFailure { startActivity(android.content.Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
    }

    private fun openAppSettings() {
        startActivity(
            android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                .setData(android.net.Uri.parse("package:$packageName")),
        )
    }

    /** Длинный текст (ошибка, инструкция): в диалоге его можно прочитать целиком и скопировать, в тосте — нет. */
    private fun showLongMessage(title: Int, message: String) {
        val text = TextView(this).apply {
            this.text = message
            setTextIsSelectable(true)
            textSize = 14f
            val padding = (20 * resources.displayMetrics.density).toInt()
            setPadding(padding, padding / 2, padding, 0)
        }
        android.app.AlertDialog.Builder(this)
            .setTitle(title)
            .setView(ScrollView(this).apply { addView(text) })
            .setPositiveButton(android.R.string.ok, null)
            .setNeutralButton(R.string.copy) { _, _ ->
                getSystemService(android.content.ClipboardManager::class.java)
                    ?.setPrimaryClip(android.content.ClipData.newPlainText("message", message))
            }
            .show()
    }

    private fun label(textId: Int) = TextView(this).apply {
        setText(textId)
        setPadding(0, (12 * resources.displayMetrics.density).toInt(), 0, 0)
    }

    private fun showConfig(config: UserConfig) {
        val selectorKey = when (config.selector) {
            SelectorConfig.All -> "all"
            is SelectorConfig.TimeOfDay -> "time-of-day"
            is SelectorConfig.Nearest -> "nearest"
        }
        selectorSpinner.setSelection(selectorKeys.indexOf(selectorKey))
        countdownSpinner.setSelection(CountdownStyle.fromConfig(config.display.countdown).ordinal)
        val live = config.adjusters.filterIsInstance<AdjusterConfig.Live>().firstOrNull()
        liveCheckBox.isChecked = live?.enabled == true
        liveWifiCheckBox.isChecked = (live ?: Defaults.live).onlyOnWifi
        val manual = config.adjusters.filterIsInstance<AdjusterConfig.Manual>().firstOrNull()
        manualMinutesInput.setText((manual?.minutes ?: 0).toString())
        compactEditor.setText(CompactConfig.format(config))
        configEditor.setText(UserConfig.format(config))
    }

    /**
     * Быстрые настройки меняют только свои поля конфига, остальное не трогают. На экране первая запись каждого вида,
     * её и меняем: остальные (`shift 3 journeys=a 07:00-09:00`) — свои правила пользователя.
     */
    private fun saveQuickSettings() {
        val config = AndroidPlatform.loadConfig(this)
        val selectorKey = selectorKeys[selectorSpinner.selectedItemPosition]
        val currentKey = when (config.selector) {
            SelectorConfig.All -> "all"
            is SelectorConfig.TimeOfDay -> "time-of-day"
            is SelectorConfig.Nearest -> "nearest"
        }
        // Свои правила (например, другие часы) сохраняются, если тип выбора не меняли.
        val selector = if (selectorKey == currentKey) config.selector else Defaults.selectorPresets(config.journeys).getValue(selectorKey)
        val manualMinutes = manualMinutesInput.text.toString().toLongOrNull() ?: 0
        val adjusters = config.adjusters
            .let { list -> if (list.none { it is AdjusterConfig.Live }) list + Defaults.live else list }
            .let { list -> if (list.none { it is AdjusterConfig.Manual }) list + AdjusterConfig.Manual() else list }
        val live = adjusters.first { it is AdjusterConfig.Live }
        val manual = adjusters.first { it is AdjusterConfig.Manual }
        val changedAdjusters = adjusters.map { adjuster ->
            when {
                adjuster === live -> (adjuster as AdjusterConfig.Live).copy(enabled = liveCheckBox.isChecked, onlyOnWifi = liveWifiCheckBox.isChecked)
                adjuster === manual && manualMinutes != (adjuster as AdjusterConfig.Manual).minutes -> adjuster.copy(enabled = true, minutes = manualMinutes)
                else -> adjuster
            }
        }
        val countdown = CountdownStyle.entries[countdownSpinner.selectedItemPosition].name.lowercase()
        applyConfig(config.copy(selector = selector, adjusters = changedAdjusters, display = config.display.copy(countdown = countdown)))
    }

    /** Пункт списка форматов: как выглядит отсчёт «9 минут» на языке конфига. */
    private fun countdownSample(style: CountdownStyle): String {
        val language = AndroidPlatform.loadConfig(this).language
        val sample = style.messageCode?.let { code -> transitglance.text.Messages.text(language, code, mapOf("minutes" to "9")) }
        return sample?.let { "«$it»" } ?: getString(R.string.countdown_none)
    }

    private fun saveJsonConfig() = saveEditedConfig { UserConfig.parse(configEditor.text.toString()) }

    private fun saveCompactConfig() = saveEditedConfig { CompactConfig.parse(compactEditor.text.toString()) }

    /** Конфиг из редактора: сначала проверяем, что движок собирается (остановки есть в таблицах), потом сохраняем. */
    private fun saveEditedConfig(parse: () -> UserConfig) {
        val config = try {
            parse().also { config -> validateTables(config) }
        } catch (error: Exception) {
            showLongMessage(R.string.config_invalid_title, error.message ?: error.javaClass.simpleName)
            return
        }
        applyEditedConfig(config)
    }

    private fun applyEditedConfig(config: UserConfig) {
        applyConfig(config)
        // Другие остановки или источники: пересобрать то, что устарело (GTFS сам видит смену поездок).
        updateTimetable(onlyStale = true)
    }

    /** Ошибку «нет такой остановки» в таблице лучше показать сразу, а не на виджете. */
    private fun validateTables(config: UserConfig) {
        val assembler = AndroidPlatform.assembler(this, config)
        for (profile in config.effectiveProfiles()) {
            try {
                assembler.engine(profile.id)
            } catch (_: NoTimetableException) {
                // GTFS ещё не скачан: это не ошибка конфига.
            }
        }
    }

    /**
     * Шаблон поездки в конец текста; выделен `"откуда"`, чтобы следующее нажатие в «Остановки таблиц»
     * подставило туда имя. Источник — первая таблица (автобусы), иначе первый источник.
     */
    private fun addJourneyTemplate() {
        val text = compactEditor.text.toString()
        val config = runCatching { CompactConfig.parse(text) }.getOrNull()
        val sourceId = config?.let { parsed ->
            parsed.effectiveSources().firstOrNull { it is transitglance.assembly.SourceConfig.Table }?.id ?: parsed.effectiveSources().first().id
        } ?: "pks"
        val usedIds = config?.journeys?.map { it.id }?.toSet() ?: emptySet()
        val id = generateSequence(1) { it + 1 }.map { "trip$it" }.first { it !in usedIds }
        val prefix = (if (text.endsWith("\n")) "" else "\n") + "journey $id $sourceId "
        val template = prefix + "$FROM_PLACEHOLDER > $TO_PLACEHOLDER \"надпись\"\n"
        val start = text.length + prefix.length
        compactEditor.append(template)
        compactEditor.requestFocus()
        compactEditor.setSelection(start, start + FROM_PLACEHOLDER.length)
        Toast.makeText(this, R.string.journey_template_hint, Toast.LENGTH_LONG).show()
    }

    /**
     * Подставить остановку: сначала в шаблон `"откуда"`, потом `"куда"` (от «+ поездка»), иначе на место курсора;
     * если текст не в фокусе и шаблона нет — в буфер обмена. От фокуса шаблоны не зависят.
     */
    private fun insertStop(stop: String) {
        val quoted = "\"$stop\""
        val editable = compactEditor.text
        val placeholder = listOf(FROM_PLACEHOLDER, TO_PLACEHOLDER).firstNotNullOfOrNull { text -> placeholderIndex(editable.toString(), text)?.let { text to it } }
        when {
            placeholder != null -> {
                val (text, start) = placeholder
                editable.replace(start, start + text.length, quoted)
                compactEditor.setSelection(start + quoted.length)
                Toast.makeText(this, getString(R.string.stop_inserted, stop), Toast.LENGTH_SHORT).show()
            }
            compactEditor.hasFocus() -> {
                val start = minOf(compactEditor.selectionStart, compactEditor.selectionEnd).coerceAtLeast(0)
                val end = maxOf(compactEditor.selectionStart, compactEditor.selectionEnd).coerceAtLeast(0)
                editable.replace(start, end, quoted)
                Toast.makeText(this, getString(R.string.stop_inserted, stop), Toast.LENGTH_SHORT).show()
            }
            else -> {
                getSystemService(android.content.ClipboardManager::class.java)
                    ?.setPrimaryClip(android.content.ClipData.newPlainText("stop", quoted))
                Toast.makeText(this, getString(R.string.stop_copied, stop), Toast.LENGTH_SHORT).show()
            }
        }
    }

    /** Позиция заглушки вне комментариев (в подсказке наверху те же слова). */
    private fun placeholderIndex(text: String, placeholder: String): Int? {
        var lineStart = 0
        for (line in text.split('\n')) {
            val index = line.indexOf(placeholder)
            if (index >= 0 && !line.trimStart().startsWith("#")) return lineStart + index
            lineStart += line.length + 1
        }
        return null
    }

    /** Остановки таблиц-источников: нажатие подставляет имя в строку journey. */
    private fun showStops() {
        executor.execute {
            val assembler = AndroidPlatform.assembler(this)
            val names = assembler.tableSourceIds().flatMap { sourceId ->
                runCatching { assembler.stopNames(sourceId) }.getOrDefault(emptyList()).map { "$sourceId: $it" }
            }
            onScreen {
                if (names.isEmpty()) {
                    showLongMessage(R.string.show_stops, getString(R.string.no_table_sources))
                    return@onScreen
                }
                android.app.AlertDialog.Builder(this)
                    .setTitle(R.string.show_stops)
                    .setItems(names.toTypedArray()) { _, index -> insertStop(names[index].substringAfter(": ")) }
                    .show()
            }
        }
    }

    private fun applyConfig(config: UserConfig) {
        AndroidPlatform.saveConfig(this, config)
        showConfig(config)
        Toast.makeText(this, R.string.saved, Toast.LENGTH_SHORT).show()
        TimetableUpdateJob.schedule(this)
        GlanceWidgetProvider.requestRefresh(this)
        refreshBoard()
    }

    private fun updateTimetable(onlyStale: Boolean = false) {
        statusView.setText(R.string.updating)
        executor.execute {
            val failure = try {
                val assembler = AndroidPlatform.assembler(this)
                if (onlyStale) assembler.updateStaleTimetables() else assembler.updateTimetable()
                null
            } catch (error: Exception) {
                error.message ?: error.javaClass.simpleName
            }
            GlanceWidgetProvider.requestRefresh(this)
            onScreen {
                if (failure == null) {
                    Toast.makeText(this, R.string.update_done, Toast.LENGTH_SHORT).show()
                } else {
                    showLongMessage(R.string.update_failed_title, failure)
                }
                refreshBoard()
            }
        }
    }

    private fun refreshBoard() {
        executor.execute {
            val config = AndroidPlatform.loadConfig(this)
            val assembler = AndroidPlatform.assembler(this, config)
            val profiles = config.effectiveProfiles().map(config::resolve)
            val boardText = profiles.joinToString("\n") { profile -> profileBoard(assembler, config.language, profile, showName = profiles.size > 1) }
            val status = assembler.sourceStates().joinToString("\n") { state ->
                val timetable = state.status
                when {
                    state.error != null -> "${state.id}: ${state.error}"
                    timetable == null -> "${state.id}: " + getString(R.string.timetable_missing)
                    // Встроенная таблица не скачивается: показываем, чья она и с какого числа действует.
                    timetable.importedAt == null && timetable.validUntil == null ->
                        "${state.id}: " + getString(R.string.timetable_table_status, timetable.description, timetable.validFrom?.toString() ?: "—")
                    else -> {
                        val importedAt = timetable.importedAt?.atZone(ZoneId.systemDefault())?.format(DateTimeFormatter.ofPattern("dd.MM HH:mm")) ?: "—"
                        "${state.id}: " + getString(R.string.timetable_status, timetable.validUntil?.toString() ?: "—", importedAt)
                    }
                }
            }
            onScreen {
                boardView.text = boardText
                statusView.text = status
            }
        }
    }

    private fun profileBoard(assembler: Assembler, language: String, profile: ResolvedProfile, showName: Boolean): String =
        try {
            val text = BoardFormatter(language, CountdownStyle.fromConfig(profile.display.countdown))
                .format(assembler.engine(profile.id).glance())
            buildString {
                if (showName) appendLine("[${profile.name}]")
                text.journeys.forEach { journey ->
                    appendLine(journey.title)
                    journey.notes.forEach { appendLine("  $it") }
                    journey.lines.forEach { line ->
                        append("  ${line.time} ${line.delay.padEnd(3)} ${line.countdown}")
                        if (line.unreachable) append("  ✗")
                        appendLine()
                        line.notes.forEach { appendLine("      $it") }
                    }
                    appendLine()
                }
                text.notes.forEach { appendLine(it) }
            }
        } catch (_: NoTimetableException) {
            (if (showName) "[${profile.name}] " else "") + getString(R.string.timetable_missing)
        } catch (error: Exception) {
            (if (showName) "[${profile.name}] " else "") + (error.message ?: error.javaClass.simpleName)
        }

    /** Системный диалог «добавить виджет на главный экран» (если лаунчер это умеет). */
    private fun requestPinWidget() {
        val widgetManager = getSystemService(android.appwidget.AppWidgetManager::class.java)
        if (widgetManager?.isRequestPinAppWidgetSupported == true) {
            widgetManager.requestPinAppWidget(android.content.ComponentName(this, GlanceWidgetProvider::class.java), null, null)
        } else {
            showLongMessage(R.string.add_widget, getString(R.string.add_widget_manually))
        }
    }

    private fun requestLocationPermission() {
        if (checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION), 1)
        }
    }
}
