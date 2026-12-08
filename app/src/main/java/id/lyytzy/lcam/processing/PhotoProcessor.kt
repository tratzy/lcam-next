package id.lyytzy.lcam.processing

import android.content.Context
import java.io.File

/** Replaceable boundary for offline/on-device enhancement engines. */
interface PhotoProcessor {
    suspend fun process(context: Context, original: File, output: File, progress: suspend (ProcessingStage) -> Unit): ProcessingResult
}

sealed interface ProcessingResult {
    data class Success(val output: File, val usedAi: Boolean) : ProcessingResult
    data class Fallback(val original: File, val reason: String) : ProcessingResult
}

/** Honest first-run behavior: no model is bundled, so preserve the captured image as the export. */
class PassthroughPhotoProcessor : PhotoProcessor {
    override suspend fun process(context: Context, original: File, output: File, progress: suspend (ProcessingStage) -> Unit): ProcessingResult {
        progress(ProcessingStage.ANALYZING)
        progress(ProcessingStage.DENOISING)
        progress(ProcessingStage.ENHANCING)
        progress(ProcessingStage.COLOR_GRADING)
        progress(ProcessingStage.EXPORTING)
        return ProcessingResult.Fallback(original, "Belum ada model AI/LUT yang disertakan; original diekspor tanpa perubahan.")
    }
}
