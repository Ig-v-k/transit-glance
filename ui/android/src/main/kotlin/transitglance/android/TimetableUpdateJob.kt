package transitglance.android

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Фоновое обновление расписания: система запускает задачу раз в ~12 часов,
 * когда есть подходящая сеть (Wi-Fi, если так в настройках). Скачивает, только если
 * расписание устарело (TimetableUpdater.needsUpdate), иначе сразу завершается.
 */
class TimetableUpdateJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        executor.execute {
            val retry = try {
                val assembler = AndroidPlatform.assembler(this)
                if (assembler.mayDownloadTimetable() && assembler.updateTimetableIfNeeded()) {
                    GlanceWidgetProvider.requestRefresh(this)
                }
                false
            } catch (_: Exception) {
                true
            }
            jobFinished(params, retry)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean = true

    companion object {
        private const val JOB_ID = 1001
        private val executor = Executors.newSingleThreadExecutor()

        fun schedule(context: Context) {
            val config = AndroidPlatform.loadConfig(context)
            val networkType = if (config.timetable.downloadOnlyOnWifi) JobInfo.NETWORK_TYPE_UNMETERED else JobInfo.NETWORK_TYPE_ANY
            val job = JobInfo.Builder(JOB_ID, ComponentName(context, TimetableUpdateJob::class.java))
                .setRequiredNetworkType(networkType)
                .setPeriodic(TimeUnit.HOURS.toMillis(12))
                .setPersisted(false)
                .build()
            context.getSystemService(JobScheduler::class.java)?.schedule(job)
        }
    }
}
