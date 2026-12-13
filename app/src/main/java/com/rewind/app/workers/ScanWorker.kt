package com.rewind.app.workers

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters

/** שלד בלבד. אינו מתוזמן בשלב זה; מנוע הסריקה ייבנה בשלב הבא. */
class ScanWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = Result.success()
}
