package id.lyytzy.lcam.processing

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class PhotoProcessingWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val source = inputData.getString(KEY_ORIGINAL)?.let(::File)
        if (source == null || !source.exists()) return@withContext Result.failure()
        setStage(ProcessingStage.ANALYZING)
        val output = File(applicationContext.filesDir, "exports/${source.nameWithoutExtension}-processed.jpg")
        output.parentFile?.mkdirs()
        val result = PassthroughPhotoProcessor().process(applicationContext, source, output) { setStage(it) }
        val fileToPublish = when (result) {
            is ProcessingResult.Success -> result.output
            is ProcessingResult.Fallback -> result.original
        }
        setStage(ProcessingStage.EXPORTING)
        val uri = publish(fileToPublish) ?: run { setStage(ProcessingStage.FAILED); return@withContext Result.failure() }
        setStage(ProcessingStage.COMPLETED)
        Result.success(androidx.work.workDataOf(KEY_OUTPUT_URI to uri.toString(), KEY_USED_AI to (result is ProcessingResult.Success && result.usedAi)))
    }

    private suspend fun setStage(stage: ProcessingStage) {
        setProgress(androidx.work.workDataOf(KEY_STAGE to stage.name))
    }

    private fun publish(file: File): Uri? {
        val resolver = applicationContext.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "LCAM_${System.currentTimeMillis()}.jpg")
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/LCAM")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        } else {
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        }
        val uri = resolver.insert(collection, values) ?: return null
        return try {
            resolver.openOutputStream(uri)?.use { output -> file.inputStream().use { it.copyTo(output) } }
                ?: throw IllegalStateException("Output stream unavailable")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                resolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
            }
            uri
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            null
        }
    }

    companion object {
        const val KEY_ORIGINAL = "original_path"
        const val KEY_OUTPUT_URI = "output_uri"
        const val KEY_STAGE = "processing_stage"
        const val KEY_USED_AI = "used_ai"
    }
}
