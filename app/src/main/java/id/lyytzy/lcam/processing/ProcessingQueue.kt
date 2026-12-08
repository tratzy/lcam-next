package id.lyytzy.lcam.processing

import android.content.Context
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import java.io.File
import java.util.UUID

object ProcessingQueue {
    fun enqueue(context: Context, original: File): UUID {
        val request = OneTimeWorkRequestBuilder<PhotoProcessingWorker>()
            .setInputData(Data.Builder().putString(PhotoProcessingWorker.KEY_ORIGINAL, original.absolutePath).build())
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork("lcam-photo-${request.id}", ExistingWorkPolicy.KEEP, request)
        return request.id
    }
}
