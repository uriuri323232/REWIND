package com.rewind.app.workers

import android.content.Context
import androidx.work.*
import com.rewind.app.RewindApplication
import com.rewind.app.domain.models.ScanInterval
import com.rewind.app.domain.models.ScanStatus
import com.rewind.app.engine.ScanEngine
import java.util.concurrent.TimeUnit

/**
 * עבודת סריקה ברקע. אם המערכת עוצרת אותה (מגבלת זמן, חיסכון בסוללה), WorkManager יריץ אותה
 * שוב מאוחר יותר, והסריקה תמשיך מהר כי קבצים שכבר נבדקו מדולגים.
 */
class ScanWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val c = (applicationContext as RewindApplication).container
        val ids = inputData.getLongArray(KEY_FOLDERS)?.toList()?.takeIf { it.isNotEmpty() }
        val deep = inputData.getBoolean(KEY_DEEP, false)
        val restorePoint = inputData.getBoolean(KEY_RESTORE_POINT, false)
        val trigger = inputData.getString(KEY_TRIGGER) ?: "PERIODIC"
        return try {
            val summary = c.scanEngine.scan(ids, trigger, deep)
            if (restorePoint) {
                if (summary.status == ScanStatus.COMPLETED || summary.status == ScanStatus.PARTIAL) {
                    c.restorePoints.create(inputData.getString(KEY_POINT_NAME), ids?.singleOrNull())
                } else if (summary.status != ScanStatus.CANCELLED) {
                    c.timeline.log(
                        com.rewind.app.domain.models.EventType.SCAN_FAILED,
                        "נקודת השחזור לא נוצרה כי הסריקה לא הושלמה."
                    )
                }
            }
            Result.success()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: ScanEngine.UserCancelledException) {
            Result.success()
        } catch (e: Exception) {
            Result.failure()
        }
    }

    companion object {
        const val KEY_FOLDERS = "folders"
        const val KEY_DEEP = "deep"
        const val KEY_RESTORE_POINT = "restore_point"
        const val KEY_POINT_NAME = "point_name"
        const val KEY_TRIGGER = "trigger"
    }
}

object ScanScheduler {
    const val MANUAL_WORK = "rewind_manual_scan"
    const val PERIODIC_WORK = "rewind_periodic_scan"

    fun runNow(
        context: Context, folderIds: List<Long>? = null, deep: Boolean = false,
        restorePoint: Boolean = false, pointName: String? = null
    ) {
        val data = workDataOf(
            ScanWorker.KEY_FOLDERS to (folderIds?.toLongArray() ?: LongArray(0)),
            ScanWorker.KEY_DEEP to deep,
            ScanWorker.KEY_RESTORE_POINT to restorePoint,
            ScanWorker.KEY_POINT_NAME to pointName,
            ScanWorker.KEY_TRIGGER to "MANUAL"
        )
        val req = OneTimeWorkRequestBuilder<ScanWorker>().setInputData(data).build()
        // APPEND_OR_REPLACE: בקשה שנייה (למשל נקודת שחזור בזמן סריקה) מתבצעת אחרי הנוכחית ולא נבלעת.
        WorkManager.getInstance(context).enqueueUniqueWork(MANUAL_WORK, ExistingWorkPolicy.APPEND_OR_REPLACE, req)
    }

    fun applyInterval(context: Context, interval: ScanInterval, chargingOnly: Boolean = false) {
        val wm = WorkManager.getInstance(context)
        if (interval == ScanInterval.MANUAL) {
            wm.cancelUniqueWork(PERIODIC_WORK)
            return
        }
        val constraints = Constraints.Builder()
            .setRequiresBatteryNotLow(true)
            .setRequiresStorageNotLow(true)
            .setRequiresCharging(chargingOnly)
            .build()
        val req = PeriodicWorkRequestBuilder<ScanWorker>(interval.hours, TimeUnit.HOURS)
            .setConstraints(constraints)
            .setInputData(workDataOf(ScanWorker.KEY_TRIGGER to "PERIODIC"))
            .build()
        wm.enqueueUniquePeriodicWork(PERIODIC_WORK, ExistingPeriodicWorkPolicy.UPDATE, req)
    }
}
