package transitglance.android

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.text.SpannableStringBuilder
import android.util.Log
import android.util.TypedValue
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.StrikethroughSpan
import android.view.View
import android.widget.RemoteViews
import transitglance.assembly.NoTimetableException
import transitglance.core.Board
import transitglance.text.BoardFormatter
import transitglance.text.BoardText
import transitglance.text.CountdownStyle
import transitglance.text.Messages
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Виджет главного экрана. Ничего не нужно нажимать: обновляется раз в минуту
 * (не будит телефон: RTC-будильник срабатывает, когда экран включён).
 * Как часто на деле, решает Android (корзины фона): [BackgroundPolicy], статус на экране приложения.
 * Нажатие на виджет открывает настройки; кнопка в углу — обновить сейчас.
 */
class GlanceWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        WidgetScheduler.scheduleMinuteTicks(context)
        TimetableUpdateJob.schedule(context)
        refreshAsync(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_TICK -> refreshAsync(context)
            ACTION_REFRESH -> {
                // Кнопка тускнеет, пока считается табло (живые опоздания могут идти секунды).
                showRefreshing(context)
                WidgetScheduler.scheduleMinuteTicks(context)
                refreshAsync(context)
            }
            // Обновление APK снимает будильники приложения: поставить заново, не дожидаясь onUpdate.
            Intent.ACTION_MY_PACKAGE_REPLACED -> {
                WidgetScheduler.scheduleMinuteTicks(context)
                refreshAsync(context)
            }
            else -> super.onReceive(context, intent)
        }
    }

    /** Пользователь изменил размер виджета: перерисовать под новый размер. */
    override fun onAppWidgetOptionsChanged(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int, newOptions: android.os.Bundle) {
        refreshAsync(context)
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        AndroidPlatform.forgetWidgets(context, appWidgetIds)
    }

    /** Виджеты восстановлены из резервной копии на новом телефоне. Следом Android сам зовёт onUpdate. */
    override fun onRestored(context: Context, oldWidgetIds: IntArray, newWidgetIds: IntArray) {
        AndroidPlatform.renameWidgets(context, oldWidgetIds, newWidgetIds)
    }

    override fun onDisabled(context: Context) {
        WidgetScheduler.cancel(context)
    }

    private fun refreshAsync(context: Context) {
        val pending = goAsync()
        // Перерисовка уже ждёт в очереди и покажет то же самое: при медленной сети минуты не должны накапливаться.
        if (!isRenderQueued.compareAndSet(false, true)) return pending.finish()
        executor.execute {
            isRenderQueued.set(false)
            try {
                render(context.applicationContext)
            } catch (error: Exception) {
                // Ошибка в фоне иначе закрыла бы всё приложение; следующая минута попробует снова.
                Log.e(LOG_TAG, "widget failed", error)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_TICK = "transitglance.android.TICK"
        const val ACTION_REFRESH = "transitglance.android.REFRESH"
        /** Размер кнопки «обновить» (widget_glance.xml): под неё отступ у заголовка последней колонки. */
        private const val REFRESH_BUTTON_DP = 16
        private const val REFRESHING_ALPHA = 70
        private const val OPAQUE_ALPHA = 255
        private const val LOG_TAG = "TransitGlance"
        private val executor = Executors.newSingleThreadExecutor()
        private val isRenderQueued = AtomicBoolean(false)

        fun widgetIds(context: Context): IntArray =
            AppWidgetManager.getInstance(context).getAppWidgetIds(ComponentName(context, GlanceWidgetProvider::class.java))

        /** Попросить все виджеты перерисоваться (после смены настроек или нового расписания). */
        fun requestRefresh(context: Context) {
            context.sendBroadcast(Intent(context, GlanceWidgetProvider::class.java).setAction(ACTION_TICK))
        }

        private fun render(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val widgetIds = widgetIds(context)
            if (widgetIds.isEmpty()) return
            val config = AndroidPlatform.loadConfig(context)
            val assembler = AndroidPlatform.assembler(context, config)
            // Пользователь сам выбрал «Батарея: ограничено» — виджет почти не обновляется: сказать об этом на нём.
            val restrictedNote = if (AndroidPlatform.backgroundState(context) == BackgroundState.RESTRICTED) {
                listOf(Messages.text(config.language, "background-restricted"))
            } else {
                emptyList()
            }
            // Табло считается один раз на профиль, а раскладка своя для каждого виджета (размеры разные).
            val boards = HashMap<String, Result<Board>>()
            for (widgetId in widgetIds) {
                val profile = config.resolve(config.profile(AndroidPlatform.widgetProfile(context, widgetId)))
                val content = boards.getOrPut(profile.id) {
                    try {
                        Result.success(assembler.engine(profile.id).glance())
                    } catch (_: NoTimetableException) {
                        Result.failure(IllegalStateException(Messages.text(config.language, "no-timetable")))
                    } catch (error: Exception) {
                        Result.failure(error)
                    }
                }
                val views = content.fold(
                    onSuccess = { board ->
                        val layout = layoutFor(context, manager, widgetId, profile.display.departuresPerJourney, board.journeys.size)
                        // Не влезает отсчёт в колонку — короче формат, а не мельче шрифт.
                        val countdown = layout.fittingCountdown(CountdownStyle.fromConfig(profile.display.countdown))
                        val formatter = BoardFormatter(config.language, countdown, layout.compactText)
                        boardViews(context, formatter.format(board), layout, countdown, config.language, restrictedNote)
                    },
                    onFailure = { error -> messageViews(context, error.message ?: error.javaClass.simpleName) },
                )
                views.setOnClickPendingIntent(R.id.widget_root, openAppIntent(context))
                views.setViewVisibility(R.id.widget_refresh, if (profile.display.refreshButton) View.VISIBLE else View.GONE)
                // Лаунчер применяет новые RemoteViews к уже показанным view: тусклость от showRefreshing снимать явно.
                views.setInt(R.id.widget_refresh, "setImageAlpha", OPAQUE_ALPHA)
                views.setOnClickPendingIntent(R.id.widget_refresh, refreshIntent(context))
                manager.updateAppWidget(widgetId, views)
            }
        }

        /** В портретной ориентации ширина = MIN_WIDTH, высота = MAX_HEIGHT (документация AppWidgetManager). */
        private fun layoutFor(context: Context, manager: AppWidgetManager, widgetId: Int, configuredRows: Int, journeyCount: Int): WidgetLayout {
            val options = manager.getAppWidgetOptions(widgetId)
            val heightDp = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT).takeIf { it > 0 } ?: 110
            val widthDp = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
            val layout = WidgetLayout.forSize(heightDp, widthDp, configuredRows, journeyCount, context.resources.configuration.fontScale)
            // Отладка размеров: adb logcat -s TransitGlance
            Log.d(
                LOG_TAG,
                "widget=$widgetId minH=${options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)} " +
                    "maxH=$heightDp minW=${options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)} layout=$layout",
            )
            return layout
        }

        /**
         * Сетка: [WidgetLayout.gridRows] рядов по [WidgetLayout.columns] блоков одинаковой ширины, один шрифт рейсов
         * на всех. Строка «Выходи через» резервируется во всех блоках, если она есть хоть в одном: иначе соседние
         * колонки разной высоты. Не поместившиеся поездки — «+N» внизу.
         */
        private fun boardViews(
            context: Context,
            text: BoardText,
            layout: WidgetLayout,
            countdown: CountdownStyle,
            language: String,
            warnings: List<String>,
        ): RemoteViews {
            val root = RemoteViews(context.packageName, R.layout.widget_glance)
            root.removeAllViews(R.id.widget_journeys)
            val visible = text.journeys.take(layout.visibleJourneys)
            val hidden = text.journeys.size - visible.size
            val withNote = layout.showJourneyNote && visible.any { it.notes.isNotEmpty() }
            val textSp = layout.departureTextSp(countdown, withNote)
            val refreshButtonPx = (REFRESH_BUTTON_DP * context.resources.displayMetrics.density).toInt()
            visible.chunked(layout.columns).forEachIndexed { rowIndex, rowJourneys ->
                val row = RemoteViews(context.packageName, R.layout.widget_row)
                rowJourneys.forEachIndexed { columnIndex, journey ->
                    val block = journeyBlock(context, journey, layout, withNote, textSp)
                    // Правый верхний угол занят кнопкой «обновить»: заголовок под ней обрезается раньше.
                    if (rowIndex == 0 && columnIndex == layout.columns - 1) block.setViewPadding(R.id.journey_title, 0, 0, refreshButtonPx, 0)
                    row.addView(R.id.widget_row, block)
                }
                // Пустые блоки держат ширину колонок, если в последнем ряду поездок меньше.
                repeat(layout.columns - rowJourneys.size) { row.addView(R.id.widget_row, RemoteViews(context.packageName, R.layout.widget_journey)) }
                root.addView(R.id.widget_journeys, row)
            }
            val hiddenNote = if (hidden > 0) {
                listOf(Messages.text(language, if (layout.compactText) "hidden-journeys-short" else "hidden-journeys", mapOf("count" to hidden.toString())))
            } else {
                emptyList()
            }
            val footer = warnings + hiddenNote + text.notes + if (layout.showUpdatedAt) listOf(text.generatedAt) else emptyList()
            root.setTextViewText(R.id.widget_footer, footer.joinToString(" · "))
            root.setViewVisibility(R.id.widget_footer, if (footer.isEmpty()) View.GONE else View.VISIBLE)
            return root
        }

        private fun journeyBlock(context: Context, journey: transitglance.text.JourneyText, layout: WidgetLayout, withNote: Boolean, textSp: Float): RemoteViews {
            val block = RemoteViews(context.packageName, R.layout.widget_journey)
            block.setTextViewText(R.id.journey_title, journey.title)
            block.setTextViewText(R.id.journey_note, journey.notes.joinToString(" · "))
            block.setViewVisibility(R.id.journey_note, if (withNote) View.VISIBLE else View.GONE)
            val departures = departuresText(journey.lines.take(layout.departureRows), layout.showDepartureNotes)
            block.setTextViewText(R.id.journey_departures, departures)
            block.setTextViewTextSize(R.id.journey_departures, TypedValue.COMPLEX_UNIT_SP, textSp)
            block.setInt(R.id.journey_departures, "setMaxLines", departures.count { it == '\n' } + 1)
            return block
        }

        /** «08:05 +2  7 мин»: опоздание красным, рейс, на который не успеть, зачёркнут. */
        private fun departuresText(lines: List<transitglance.text.DepartureLine>, withNotes: Boolean): CharSequence {
            val builder = SpannableStringBuilder()
            lines.forEachIndexed { index, line ->
                if (index > 0) builder.append('\n')
                val start = builder.length
                builder.append(line.time)
                if (line.delay.isNotEmpty()) {
                    val delayStart = builder.length
                    builder.append(' ').append(line.delay)
                    builder.setSpan(ForegroundColorSpan(0xFFFF7043.toInt()), delayStart, builder.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                if (line.countdown.isNotEmpty()) {
                    val countdownStart = builder.length
                    builder.append("  ").append(line.countdown)
                    builder.setSpan(ForegroundColorSpan(0xB0FFFFFF.toInt()), countdownStart, builder.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                if (line.unreachable) {
                    builder.setSpan(StrikethroughSpan(), start, builder.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                if (withNotes) line.notes.forEach { note -> builder.append("\n  ").append(note) }
            }
            return builder
        }

        private fun messageViews(context: Context, message: String): RemoteViews {
            val root = RemoteViews(context.packageName, R.layout.widget_glance)
            root.removeAllViews(R.id.widget_journeys)
            root.setTextViewText(R.id.widget_footer, message)
            // Прошлое табло могло скрыть footer, а view переиспользуются (см. OPAQUE_ALPHA).
            root.setViewVisibility(R.id.widget_footer, View.VISIBLE)
            return root
        }

        private fun showRefreshing(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val views = RemoteViews(context.packageName, R.layout.widget_glance)
            views.setInt(R.id.widget_refresh, "setImageAlpha", REFRESHING_ALPHA)
            for (widgetId in widgetIds(context)) {
                manager.partiallyUpdateAppWidget(widgetId, views)
            }
        }

        private fun refreshIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
            context, 2,
            Intent(context, GlanceWidgetProvider::class.java).setAction(ACTION_REFRESH),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        private fun openAppIntent(context: Context): PendingIntent = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}

/**
 * Ежеминутное обновление виджета без пробуждения телефона. Ставится при onUpdate, по кнопке «обновить»,
 * после обновления APK и при открытии приложения (повторная постановка заменяет прежний будильник).
 */
object WidgetScheduler {
    private const val MINUTE_MILLIS = 60_000L

    fun scheduleMinuteTicks(context: Context) {
        // Без виджетов будить приложение каждую минуту незачем; первый виджет поставит будильник сам (onUpdate).
        if (GlanceWidgetProvider.widgetIds(context).isEmpty()) return
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val nextMinute = (System.currentTimeMillis() / MINUTE_MILLIS + 1) * MINUTE_MILLIS
        alarmManager.setRepeating(AlarmManager.RTC, nextMinute, MINUTE_MILLIS, tickIntent(context))
    }

    fun cancel(context: Context) {
        context.getSystemService(AlarmManager::class.java)?.cancel(tickIntent(context))
    }

    private fun tickIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context, 1,
        Intent(context, GlanceWidgetProvider::class.java).setAction(GlanceWidgetProvider.ACTION_TICK),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}
