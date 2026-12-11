package ua.fin.tracker

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context

/** Фонова перевірка нових операцій раз на ~15 хвилин (мінімум, який дозволяє Android). */
class SyncJobService : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        Thread {
            try {
                Sync.run(applicationContext, true)
            } finally {
                jobFinished(params, false)
            }
        }.start()
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean = true

    companion object {
        private const val JOB_ID = 4201

        fun schedule(ctx: Context) {
            val js = ctx.getSystemService(JobScheduler::class.java)
            if (js.getPendingJob(JOB_ID) != null) return
            val info = JobInfo.Builder(JOB_ID, ComponentName(ctx, SyncJobService::class.java))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPeriodic(15 * 60 * 1000L)
                .setPersisted(true)
                .build()
            try {
                js.schedule(info)
            } catch (e: Throwable) {
                CrashLog.save(ctx, "Планувальник фонових задач:\n" + CrashLog.trace(e))
            }
        }

        fun cancel(ctx: Context) {
            ctx.getSystemService(JobScheduler::class.java).cancel(JOB_ID)
        }
    }
}
