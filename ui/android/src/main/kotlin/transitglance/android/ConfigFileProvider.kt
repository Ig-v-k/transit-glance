package transitglance.android

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import transitglance.assembly.SharedConfig
import java.io.File
import java.io.FileNotFoundException

/**
 * Отдаёт другому приложению ровно один файл: копию конфига, которой пользователь решил поделиться (ADR 0008).
 * Не экспортирован: читать может только приложение, выбранное в «Поделиться» (разовое разрешение на адрес).
 * Свой провайдер вместо FileProvider: AndroidX в проекте нет (ADR 0003).
 */
class ConfigFileProvider : ContentProvider() {
    companion object {
        const val MIME_TYPE = "text/plain"

        /** Записать копию и вернуть её адрес. */
        fun publish(context: Context, text: String): Uri {
            sharedFile(context).apply { parentFile?.mkdirs() }.writeText(text)
            return Uri.Builder().scheme("content").authority("${context.packageName}.share").appendPath(SharedConfig.FILE_NAME).build()
        }

        private fun sharedFile(context: Context) = File(File(context.cacheDir, "share"), SharedConfig.FILE_NAME)
    }

    override fun onCreate() = true

    /** Адрес не превращается в путь: подходит только одно имя, поэтому «../» и другие файлы недоступны. */
    private fun fileFor(uri: Uri): File {
        val file = sharedFile(context!!)
        if (uri.pathSegments != listOf(SharedConfig.FILE_NAME) || !file.exists()) throw FileNotFoundException(uri.toString())
        return file
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw SecurityException("Только чтение")
        return ParcelFileDescriptor.open(fileFor(uri), ParcelFileDescriptor.MODE_READ_ONLY)
    }

    /** Имя и размер: их спрашивают мессенджеры и почта. */
    override fun query(uri: Uri, projection: Array<String>?, selection: String?, selectionArgs: Array<String>?, sortOrder: String?): Cursor? {
        val file = try {
            fileFor(uri)
        } catch (_: FileNotFoundException) {
            return null
        }
        val values = mapOf<String, Any>(OpenableColumns.DISPLAY_NAME to SharedConfig.FILE_NAME, OpenableColumns.SIZE to file.length())
        val columns = (projection ?: values.keys.toTypedArray()).filter { it in values }
        return MatrixCursor(columns.toTypedArray(), 1).apply { addRow(columns.map { values.getValue(it) }) }
    }

    override fun getType(uri: Uri) = MIME_TYPE
    override fun insert(uri: Uri, values: ContentValues?): Uri? = throw UnsupportedOperationException()
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<String>?): Int = throw UnsupportedOperationException()
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<String>?): Int = throw UnsupportedOperationException()
}
