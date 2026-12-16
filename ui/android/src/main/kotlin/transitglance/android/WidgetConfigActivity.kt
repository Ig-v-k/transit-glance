package transitglance.android

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import android.widget.ArrayAdapter
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView

/**
 * Выбор профиля для виджета: при добавлении на главный экран и по «Настроить» в меню виджета.
 * Профили задаются в конфиге (docs/CONFIG.md); один профиль = экран не нужен.
 */
class WidgetConfigActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val widgetId = intent?.extras?.getInt(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            ?: AppWidgetManager.INVALID_APPWIDGET_ID
        // Отмена (кнопка «назад») = виджет не добавляется: так требует Android.
        setResult(RESULT_CANCELED, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return finish()

        val config = AndroidPlatform.loadConfig(this)
        val profiles = config.effectiveProfiles().map(config::resolve)
        if (profiles.size == 1) return choose(widgetId, profiles.single().id)

        val padding = (16 * resources.displayMetrics.density).toInt()
        val list = ListView(this).apply {
            adapter = ArrayAdapter(
                this@WidgetConfigActivity, android.R.layout.simple_list_item_1,
                profiles.map { profile -> "${profile.name}\n" + profile.journeys.joinToString(" · ") { it.label } },
            )
            setOnItemClickListener { _, _, position, _ -> choose(widgetId, profiles[position].id) }
        }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(TextView(this@WidgetConfigActivity).apply { setText(R.string.choose_profile); textSize = 18f })
            addView(list)
            // Android 15+ рисует окно под системными панелями: отступаем на их высоту.
            setOnApplyWindowInsetsListener { view, insets ->
                @Suppress("DEPRECATION")
                view.setPadding(
                    padding + insets.systemWindowInsetLeft, padding + insets.systemWindowInsetTop,
                    padding + insets.systemWindowInsetRight, padding + insets.systemWindowInsetBottom,
                )
                insets
            }
        })
    }

    private fun choose(widgetId: Int, profileId: String) {
        AndroidPlatform.setWidgetProfile(this, widgetId, profileId)
        GlanceWidgetProvider.requestRefresh(this)
        setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
        finish()
    }
}
