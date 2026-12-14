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
import transitglance.assembly.Defaults
import transitglance.assembly.NoTimetableException
import transitglance.assembly.SelectorConfig
import transitglance.assembly.UserConfig
import transitglance.text.BoardFormatter
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.Executors

/**
 * Экран приложения: табло (как на виджете) и настройки.
 * Частые настройки вынесены в элементы управления, все остальные доступны в JSON-конфиге.
 * Экран строится кодом, без XML: весь UI в одном файле.
 */
class MainActivity : Activity() {
    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val selectorKeys = listOf("all", "time-of-day", "nearest")

    private lateinit var boardView: TextView
    private lateinit var statusView: TextView
    private lateinit var selectorSpinner: Spinner
    private lateinit var liveCheckBox: CheckBox
    private lateinit var liveWifiCheckBox: CheckBox
    private lateinit var manualMinutesInput: EditText
    private lateinit var configEditor: EditText

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(buildLayout())
        showConfig(AndroidPlatform.loadConfig(this))
        refreshBoard()
        TimetableUpdateJob.schedule(this)
        if (!AndroidPlatform.assembler(this).timetableFile.exists()) updateTimetable()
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

        column.addView(label(R.string.selector_label))
        selectorSpinner = Spinner(this).apply {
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
        liveCheckBox = CheckBox(this).apply { setText(R.string.live_label) }
        liveWifiCheckBox = CheckBox(this).apply { setText(R.string.live_wifi_label) }
        column.addView(liveCheckBox)
        column.addView(liveWifiCheckBox)
        column.addView(label(R.string.manual_label))
        manualMinutesInput = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_SIGNED
        }
        column.addView(manualMinutesInput)
        column.addView(Button(this).apply {
            setText(R.string.save)
            setOnClickListener { saveQuickSettings() }
        })

        column.addView(label(R.string.advanced_label))
        configEditor = EditText(this).apply {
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
        val live = config.adjusters.filterIsInstance<AdjusterConfig.Live>().firstOrNull()
        liveCheckBox.isChecked = live?.enabled == true
        liveWifiCheckBox.isChecked = live?.onlyOnWifi == true
        val manual = config.adjusters.filterIsInstance<AdjusterConfig.Manual>().firstOrNull()
        manualMinutesInput.setText((manual?.minutes ?: 0).toString())
        configEditor.setText(UserConfig.format(config))
    }

    /** Быстрые настройки меняют только свои поля конфига, остальное не трогают. */
    private fun saveQuickSettings() {
        val config = AndroidPlatform.loadConfig(this)
        val selectorKey = selectorKeys[selectorSpinner.selectedItemPosition]
        val currentKey = when (config.selector) {
            SelectorConfig.All -> "all"
            is SelectorConfig.TimeOfDay -> "time-of-day"
            is SelectorConfig.Nearest -> "nearest"
        }
        // Свои правила (например, другие часы) сохраняются, если тип выбора не меняли.
        val selector = if (selectorKey == currentKey) config.selector else Defaults.selectorPresets().getValue(selectorKey)
        val manualMinutes = manualMinutesInput.text.toString().toLongOrNull() ?: 0
        val adjusters = config.adjusters
            .let { list -> if (list.none { it is AdjusterConfig.Live }) list + AdjusterConfig.Live() else list }
            .let { list -> if (list.none { it is AdjusterConfig.Manual }) list + AdjusterConfig.Manual() else list }
            .map { adjuster ->
                when (adjuster) {
                    is AdjusterConfig.Live -> adjuster.copy(enabled = liveCheckBox.isChecked, onlyOnWifi = liveWifiCheckBox.isChecked)
                    is AdjusterConfig.Manual -> adjuster.copy(enabled = true, minutes = manualMinutes)
                }
            }
        applyConfig(config.copy(selector = selector, adjusters = adjusters))
    }

    private fun saveJsonConfig() {
        val config = try {
            UserConfig.parse(configEditor.text.toString())
        } catch (error: Exception) {
            Toast.makeText(this, getString(R.string.config_invalid, error.message), Toast.LENGTH_LONG).show()
            return
        }
        val journeysChanged = config.journeys != AndroidPlatform.loadConfig(this).journeys ||
            config.timetable != AndroidPlatform.loadConfig(this).timetable
        applyConfig(config)
        // Другие остановки или источник: нужно пересобрать расписание.
        if (journeysChanged) updateTimetable()
    }

    private fun applyConfig(config: UserConfig) {
        AndroidPlatform.saveConfig(this, config)
        showConfig(config)
        Toast.makeText(this, R.string.saved, Toast.LENGTH_SHORT).show()
        TimetableUpdateJob.schedule(this)
        GlanceWidgetProvider.requestRefresh(this)
        refreshBoard()
    }

    private fun updateTimetable() {
        statusView.setText(R.string.updating)
        executor.execute {
            val message = try {
                AndroidPlatform.assembler(this).updateTimetable()
                getString(R.string.update_done)
            } catch (error: Exception) {
                getString(R.string.update_failed, error.message ?: error.javaClass.simpleName)
            }
            mainHandler.post {
                Toast.makeText(this, message, Toast.LENGTH_LONG).show()
                GlanceWidgetProvider.requestRefresh(this)
                refreshBoard()
            }
        }
    }

    private fun refreshBoard() {
        executor.execute {
            val config = AndroidPlatform.loadConfig(this)
            val assembler = AndroidPlatform.assembler(this, config)
            val boardText = try {
                val text = BoardFormatter(config.language, transitglance.text.CountdownStyle.fromConfig(config.display.countdown)).format(assembler.engine().glance())
                buildString {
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
                getString(R.string.timetable_missing)
            } catch (error: Exception) {
                error.message ?: error.javaClass.simpleName
            }
            val status = assembler.timetableStatus()?.let { timetable ->
                val importedAt = timetable.importedAt?.atZone(ZoneId.systemDefault())?.format(DateTimeFormatter.ofPattern("dd.MM HH:mm")) ?: "?"
                getString(R.string.timetable_status, timetable.validUntil?.toString() ?: "?", importedAt)
            } ?: getString(R.string.timetable_missing)
            mainHandler.post {
                boardView.text = boardText
                statusView.text = status
            }
        }
    }

    /** Системный диалог «добавить виджет на главный экран» (если лаунчер это умеет). */
    private fun requestPinWidget() {
        val widgetManager = getSystemService(android.appwidget.AppWidgetManager::class.java)
        if (widgetManager?.isRequestPinAppWidgetSupported == true) {
            widgetManager.requestPinAppWidget(android.content.ComponentName(this, GlanceWidgetProvider::class.java), null, null)
        } else {
            Toast.makeText(this, R.string.add_widget_manually, Toast.LENGTH_LONG).show()
        }
    }

    private fun requestLocationPermission() {
        if (checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION), 1)
        }
    }
}
