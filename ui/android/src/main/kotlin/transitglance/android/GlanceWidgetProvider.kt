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
import android.widget.RemoteViews
import transitglance.assembly.NoTimetableException
import transitglance.text.BoardFormatter
import transitglance.text.BoardText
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
            val views = try {
                val board = AndroidPlatform.assembler(context, config).engine().glance()
                boardViews(context, BoardFormatter(config.language).format(board))
            } catch (_: NoTimetableException) {
                messageViews(context, Messages.text(config.language, "no-timetable"))
            } catch (error: Exception) {
                messageViews(context, error.message ?: error.javaClass.simpleName)
            }
            views.setOnClickPendingIntent(R.id.widget_root, openAppIntent(context))
            manager.updateAppWidget(widgetIds, views)
        }

        private fun boardViews(context: Context, text: BoardText): RemoteViews {
            val root = RemoteViews(context.packageName, R.layout.widget_glance)
            root.removeAllViews(R.id.widget_journeys)
            for (journey in text.journeys) {
                val block = RemoteViews(context.packageName, R.layout.widget_journey)
                block.setTextViewText(R.id.journey_title, journey.title)
                block.setTextViewText(R.id.journey_note, journey.notes.joinToString(" · "))
                block.setTextViewText(R.id.journey_departures, departuresText(journey.lines))
                root.addView(R.id.widget_journeys, block)
            }
            root.setTextViewText(R.id.widget_footer, (text.notes + text.generatedAt).joinToString(" · "))
            return root
        }

        /** «08:05 +2  7 мин»: опоздание красным, рейс, на который не успеть, зачёркнут. */
        private fun departuresText(lines: List<transitglance.text.DepartureLine>): CharSequence {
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
                val countdownStart = builder.length
                builder.append("  ").append(line.countdown)
                builder.setSpan(ForegroundColorSpan(0xB0FFFFFF.toInt()), countdownStart, builder.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                if (line.unreachable) {
                    builder.setSpan(StrikethroughSpan(), start, builder.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                line.notes.forEach { note -> builder.append("\n  ").append(note) }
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
