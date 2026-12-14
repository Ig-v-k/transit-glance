package transitglance.android

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.text.SpannableStringBuilder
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

/**
 * Виджет главного экрана. Ничего не нужно нажимать: обновляется раз в минуту
 * (не будит телефон: RTC-будильник срабатывает, когда экран включён).
 * Нажатие на виджет открывает настройки.
 */
class GlanceWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        WidgetScheduler.scheduleMinuteTicks(context)
        TimetableUpdateJob.schedule(context)
        refreshAsync(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_TICK) refreshAsync(context) else super.onReceive(context, intent)
    }

    /** Пользователь изменил размер виджета: перерисовать под новый размер. */
    override fun onAppWidgetOptionsChanged(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int, newOptions: android.os.Bundle) {
        refreshAsync(context)
    }

    override fun onDisabled(context: Context) {
        WidgetScheduler.cancel(context)
    }

    private fun refreshAsync(context: Context) {
        val pending = goAsync()
        executor.execute {
            try {
                render(context.applicationContext)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_TICK = "transitglance.android.TICK"
        private val executor = Executors.newSingleThreadExecutor()

        /** Попросить все виджеты перерисоваться (после смены настроек или нового расписания). */
        fun requestRefresh(context: Context) {
            context.sendBroadcast(Intent(context, GlanceWidgetProvider::class.java).setAction(ACTION_TICK))
        }

        private fun render(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val widgetIds = manager.getAppWidgetIds(ComponentName(context, GlanceWidgetProvider::class.java))
            if (widgetIds.isEmpty()) return
            val config = AndroidPlatform.loadConfig(context)
            // Табло считается один раз, а раскладка своя для каждого виджета (у них может быть разный размер).
            val content: Result<Board> = try {
                Result.success(AndroidPlatform.assembler(context, config).engine().glance())
            } catch (_: NoTimetableException) {
                Result.failure(IllegalStateException(Messages.text(config.language, "no-timetable")))
            } catch (error: Exception) {
                Result.failure(error)
            }
            for (widgetId in widgetIds) {
                val views = content.fold(
                    onSuccess = { board ->
                        val layout = layoutFor(manager, widgetId, config.display.departuresPerJourney)
                        val formatter = BoardFormatter(config.language, CountdownStyle.fromConfig(config.display.countdown), layout.compactText)
                        boardViews(context, formatter.format(board), layout)
                    },
                    onFailure = { error -> messageViews(context, error.message ?: error.javaClass.simpleName) },
                )
                views.setOnClickPendingIntent(R.id.widget_root, openAppIntent(context))
                manager.updateAppWidget(widgetId, views)
            }
        }

        /** В портретной ориентации ширина = MIN_WIDTH, высота = MAX_HEIGHT (документация AppWidgetManager). */
        private fun layoutFor(manager: AppWidgetManager, widgetId: Int, configuredRows: Int): WidgetLayout {
            val options = manager.getAppWidgetOptions(widgetId)
            val heightDp = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT).takeIf { it > 0 } ?: 110
            val widthDp = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
            val layout = WidgetLayout.forSize(heightDp, widthDp, configuredRows)
            // Отладка размеров: adb logcat -s TransitGlance
            android.util.Log.d(
                "TransitGlance",
                "widget=$widgetId minH=${options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)} " +
                    "maxH=$heightDp minW=${options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)} layout=$layout",
            )
            return layout
        }

        private fun boardViews(context: Context, text: BoardText, layout: WidgetLayout): RemoteViews {
            val root = RemoteViews(context.packageName, R.layout.widget_glance)
            root.removeAllViews(R.id.widget_journeys)
            for (journey in text.journeys) {
                val block = RemoteViews(context.packageName, R.layout.widget_journey)
                val lines = journey.lines.take(layout.departureRows)
                block.setTextViewText(R.id.journey_title, journey.title)
                val note = journey.notes.joinToString(" · ")
                block.setTextViewText(R.id.journey_note, note)
                block.setViewVisibility(R.id.journey_note, if (layout.showJourneyNote && note.isNotEmpty()) View.VISIBLE else View.GONE)
                val departures = departuresText(lines, layout.showDepartureNotes)
                block.setTextViewText(R.id.journey_departures, departures)
                // Столько строк, сколько рейсов: autoSize уменьшит шрифт вместо переноса.
                block.setInt(R.id.journey_departures, "setMaxLines", departures.count { it == '\n' } + 1)
                root.addView(R.id.widget_journeys, block)
            }
            val footer = text.notes + if (layout.showUpdatedAt) listOf(text.generatedAt) else emptyList()
            root.setTextViewText(R.id.widget_footer, footer.joinToString(" · "))
            root.setViewVisibility(R.id.widget_footer, if (footer.isEmpty()) View.GONE else View.VISIBLE)
            return root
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
            return root
        }

        private fun openAppIntent(context: Context): PendingIntent = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}

/** Ежеминутное обновление виджета без пробуждения телефона. */
object WidgetScheduler {
    private const val MINUTE_MILLIS = 60_000L

    fun scheduleMinuteTicks(context: Context) {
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
