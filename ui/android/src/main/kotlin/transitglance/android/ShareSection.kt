package transitglance.android

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import transitglance.assembly.SharedConfig
import transitglance.assembly.UserConfig
import transitglance.text.DepartureShare
import transitglance.text.DepartureShareFormatter
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.concurrent.Executor

/**
 * Блок «Поделиться» на экране приложения: отправить рейс, отправить конфиг файлом, открыть чужой конфиг,
 * вернуть прежний. Формат файла и текст рейса — в чистых модулях ([SharedConfig], [DepartureShareFormatter]).
 */
class ShareSection(
    private val activity: Activity,
    private val executor: Executor,
    /** Проверка, что остановки есть в таблицах; бросает исключение с понятным текстом. */
    private val validate: (UserConfig) -> Unit,
    private val apply: (UserConfig) -> Unit,
    private val showMessage: (title: Int, message: String) -> Unit,
) {
    private companion object {
        const val OPEN_CONFIG_REQUEST = 2
    }

    private lateinit var restoreButton: Button

    fun addTo(column: LinearLayout) {
        column.addView(button(R.string.share_departure) { chooseDeparture() })
        column.addView(button(R.string.share_config) { confirmConfigSharing() })
        column.addView(button(R.string.open_config) { openDocument() })
        restoreButton = button(R.string.restore_config) { restorePrevious() }
        column.addView(restoreButton)
        showRestoreButton()
    }

    private fun button(textId: Int, action: () -> Unit) = Button(activity).apply {
        setText(textId)
        setOnClickListener { action() }
    }

    private fun showRestoreButton() {
        restoreButton.visibility = if (AndroidPlatform.configStore(activity).hasPrevious) View.VISIBLE else View.GONE
    }

    // ---------- рейс ----------

    private fun chooseDeparture() = inBackground(
        work = {
            val config = AndroidPlatform.loadConfig(activity)
            val assembler = AndroidPlatform.assembler(activity, config)
            // Профиль без скачанного расписания пропускаем: остальными поделиться можно.
            DepartureShareFormatter.departures(config.effectiveProfiles().mapNotNull { profile -> runCatching { assembler.engine(profile.id).glance() }.getOrNull() })
        },
        failureTitle = R.string.share_departure,
        done = ::showDepartures,
    )

    private fun showDepartures(departures: List<DepartureShare>) {
        if (departures.isEmpty()) return showMessage(R.string.share_departure, activity.getString(R.string.share_departure_empty))
        AlertDialog.Builder(activity)
            .setTitle(R.string.share_departure)
            .setItems(departures.map { it.label }.toTypedArray()) { _, index ->
                send(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, departures[index].message))
            }
            .show()
    }

    // ---------- конфиг ----------

    /** В конфиге остановки пользователя: сначала говорим, что именно уйдёт. */
    private fun confirmConfigSharing() {
        AlertDialog.Builder(activity)
            .setTitle(R.string.share_config)
            .setMessage(R.string.share_config_warning)
            .setPositiveButton(R.string.share_send) { _, _ -> shareConfig() }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun shareConfig() {
        val uri = ConfigFileProvider.publish(activity, SharedConfig.write(AndroidPlatform.loadConfig(activity)))
        send(
            Intent(Intent.ACTION_SEND)
                .setType(ConfigFileProvider.MIME_TYPE)
                .putExtra(Intent.EXTRA_STREAM, uri)
                .putExtra(Intent.EXTRA_SUBJECT, SharedConfig.FILE_NAME)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                // Без ClipData разрешение на адрес не доходит через системный список приложений.
                .apply { clipData = ClipData.newRawUri(SharedConfig.FILE_NAME, uri) },
        )
    }

    private fun send(intent: Intent) = activity.startActivity(Intent.createChooser(intent, null))

    private fun openDocument() {
        // Тип любой: мессенджеры сохраняют .txt под разными типами. Содержимое проверяет SharedConfig.
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
        runCatching { activity.startActivityForResult(intent, OPEN_CONFIG_REQUEST) }
            .onFailure { error -> showMessage(R.string.open_config_failed, error.message ?: error.javaClass.simpleName) }
    }

    fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        val uri = data?.data
        if (requestCode != OPEN_CONFIG_REQUEST || resultCode != Activity.RESULT_OK || uri == null) return
        inBackground(
            work = { SharedConfig.read(readText(uri)).also(validate) },
            failureTitle = R.string.open_config_failed,
            done = ::confirmReplacing,
        )
    }

    private fun readText(uri: Uri): String {
        val input = activity.contentResolver.openInputStream(uri) ?: throw IOException(uri.toString())
        return input.use { stream ->
            val content = ByteArrayOutputStream()
            val buffer = ByteArray(8 * 1024)
            while (true) {
                val count = stream.read(buffer)
                if (count < 0) break
                content.write(buffer, 0, count)
                if (content.size() > SharedConfig.MAX_BYTES) throw IOException(activity.getString(R.string.open_config_too_big))
            }
            String(content.toByteArray(), Charsets.UTF_8)
        }
    }

    private fun confirmReplacing(config: UserConfig) {
        val journeys = config.journeys.joinToString("\n") { "• ${it.label}: ${it.from} → ${it.to}" }
        val addresses = SharedConfig.addresses(config).joinToString("\n") { "• $it" }.ifEmpty { "—" }
        AlertDialog.Builder(activity)
            .setTitle(R.string.open_config_confirm)
            .setMessage(activity.getString(R.string.open_config_summary, journeys, config.effectiveProfiles().size, addresses))
            .setPositiveButton(R.string.open_config_replace) { _, _ -> replaceWith(config) }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    /** Прежний конфиг остаётся рядом: замену (и сам возврат) можно отменить кнопкой. */
    private fun replaceWith(config: UserConfig) {
        AndroidPlatform.configStore(activity).keepPrevious()
        apply(config)
        showRestoreButton()
    }

    private fun restorePrevious() {
        val previous = runCatching { AndroidPlatform.configStore(activity).loadPrevious() }
            .getOrElse { error -> return showMessage(R.string.open_config_failed, error.message ?: error.javaClass.simpleName) }
        replaceWith(previous)
    }

    /** Работа с файлами и расписанием — не в главном потоке; экран могли закрыть, пока она шла. */
    private fun <T> inBackground(work: () -> T, failureTitle: Int, done: (T) -> Unit) = executor.execute {
        val result = runCatching(work)
        activity.runOnUiThread {
            if (!activity.isFinishing && !activity.isDestroyed) {
                result.fold(done) { error -> showMessage(failureTitle, error.message ?: error.javaClass.simpleName) }
            }
        }
    }
}
