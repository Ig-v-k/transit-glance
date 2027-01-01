package transitglance.android

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.os.PersistableBundle
import transitglance.assembly.UpdateFailedException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Фоновое обновление расписания: система запускает задачу раз в ~12 часов,
 * когда есть подходящая сеть (Wi-Fi, если так в настройках). Скачивает, только если
 * расписание устарело, и только источники, которым подходит текущая сеть (Assembler.updateTimetableIfNeeded).
 */
class TimetableUpdateJob : JobService() {
    /** Android уже забрал задачу (пропала сеть): о конце такой задачи не сообщают. */
    @Volatile
    private var isStopped = false

    override fun onStartJob(params: JobParameters): Boolean {
        isStopped = false
        executor.execute {
            val retry = try {
                val assembler = AndroidPlatform.assembler(this)
                if (assembler.updateTimetableIfNeeded()) {
                    GlanceWidgetProvider.requestRefresh(this)
                }
                false
            } catch (error: Exception) {
                android.util.Log.w("TransitGlance", "timetable update failed", error)
                // Остановки нет в расписании: повтор через минуты только ещё раз скачает весь архив.
                (error as? UpdateFailedException)?.canRetry ?: true
            }
            if (!isStopped) jobFinished(params, retry)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        isStopped = true
        return true
    }

    companion object {
        private const val JOB_ID = 1001
        private const val NETWORK_TYPE = "networkType"
        private val executor = Executors.newSingleThreadExecutor()

        /**
         * Можно звать часто (виджет зовёт каждые полчаса): такая же задача не ставится заново, иначе Android прерывал бы
         * идущее скачивание и каждый раз начинал бы отсчёт 12 часов сначала.
         */
        fun schedule(context: Context) {
            val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
            val unmetered = AndroidPlatform.assembler(context).needsUnmeteredNetwork()
            val networkType = if (unmetered) JobInfo.NETWORK_TYPE_UNMETERED else JobInfo.NETWORK_TYPE_ANY
            if (scheduler.getPendingJob(JOB_ID)?.extras?.getInt(NETWORK_TYPE, -1) == networkType) return
            val job = JobInfo.Builder(JOB_ID, ComponentName(context, TimetableUpdateJob::class.java))
                .setRequiredNetworkType(networkType)
                .setPeriodic(TimeUnit.HOURS.toMillis(12))
                .setPersisted(false)
                .setExtras(PersistableBundle().apply { putInt(NETWORK_TYPE, networkType) })
                .build()
            scheduler.schedule(job)
        }
    }
}
