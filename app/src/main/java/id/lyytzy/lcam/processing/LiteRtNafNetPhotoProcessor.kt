package id.lyytzy.lcam.processing

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import com.google.ai.edge.litert.Accelerator
import com.google.ai.edge.litert.CompiledModel
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.Executors

/** NAFNet SIDD real-image denoising. LiteRT handles are confined to a single worker thread. */
class LiteRtNafNetPhotoProcessor : PhotoProcessor {
    override suspend fun process(context: Context, original: File, output: File, progress: suspend (ProcessingStage) -> Unit): ProcessingResult =
        withContext(modelDispatcher) {
            var model: CompiledModel? = null
            var inputs: List<com.google.ai.edge.litert.TensorBuffer> = emptyList()
            var outputs: List<com.google.ai.edge.litert.TensorBuffer> = emptyList()
            var source: Bitmap? = null
            var destination: Bitmap? = null
            try {
                progress(ProcessingStage.ANALYZING)
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(original.absolutePath, bounds)
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext ProcessingResult.Fallback(original, "File gambar tidak dapat dibaca.")
                val pixels = bounds.outWidth.toLong() * bounds.outHeight.toLong()
                val estimatedBytes = pixels * 12L + MODEL_WORKING_RESERVE_BYTES
                if (pixels > MAX_PIXELS || estimatedBytes > Runtime.getRuntime().maxMemory() * MAX_HEAP_FRACTION) {
                    return@withContext ProcessingResult.Fallback(original, "Foto terlalu besar untuk diproses aman pada heap perangkat ini.")
                }
                val decoded = BitmapFactory.decodeFile(original.absolutePath, BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888; inScaled = false })
                    ?: return@withContext ProcessingResult.Fallback(original, "Dekode foto gagal.")
                source = rotateFromExif(original, decoded)
                if (source !== decoded) decoded.recycle()
                destination = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
                progress(ProcessingStage.DENOISING)
                model = CompiledModel.create(context.assets, MODEL_ASSET, CompiledModel.Options(Accelerator.GPU, Accelerator.CPU), null)
                inputs = model.createInputBuffers()
                outputs = model.createOutputBuffers()
                val input = FloatArray(TILE_PIXELS * 3)
                val row = IntArray(TILE_SIZE)
                val outputPixels = IntArray(CORE_SIZE * CORE_SIZE)
                progress(ProcessingStage.ENHANCING)
                var coreY = 0
                while (coreY < source.height) {
                    currentCoroutineContext().ensureActive()
                    var coreX = 0
                    while (coreX < source.width) {
                        currentCoroutineContext().ensureActive()
                        val tileX = coreX - TILE_MARGIN
                        val tileY = coreY - TILE_MARGIN
                        for (ty in 0 until TILE_SIZE) {
                            val sy = (tileY + ty).coerceIn(0, source.height - 1)
                            val firstX = tileX.coerceIn(0, source.width - 1)
                            val count = (source.width - firstX).coerceIn(1, TILE_SIZE)
                            source.getPixels(row, 0, TILE_SIZE, firstX, sy, count, 1)
                            for (tx in 0 until TILE_SIZE) {
                                val sx = (tileX + tx).coerceIn(0, source.width - 1)
                                val pixel = row[(sx - firstX).coerceIn(0, count - 1)]
                                val index = ty * TILE_SIZE + tx
                                input[index] = Color.red(pixel) / 255f
                                input[TILE_PIXELS + index] = Color.green(pixel) / 255f
                                input[2 * TILE_PIXELS + index] = Color.blue(pixel) / 255f
                            }
                        }
                        inputs[0].writeFloat(input)
                        model.run(inputs, outputs)
                        val values = outputs[0].readFloat()
                        check(values.size == TILE_PIXELS * 3) { "Ukuran output NAFNet tidak sesuai kontrak [1,3,256,256]." }
                        val copyWidth = minOf(CORE_SIZE, source.width - coreX)
                        val copyHeight = minOf(CORE_SIZE, source.height - coreY)
                        for (y in 0 until copyHeight) {
                            for (x in 0 until copyWidth) {
                                val index = (y + TILE_MARGIN) * TILE_SIZE + x + TILE_MARGIN
                                val r = (values[index].coerceIn(0f, 1f) * 255f).toInt()
                                val g = (values[TILE_PIXELS + index].coerceIn(0f, 1f) * 255f).toInt()
                                val b = (values[2 * TILE_PIXELS + index].coerceIn(0f, 1f) * 255f).toInt()
                                outputPixels[y * CORE_SIZE + x] = Color.rgb(r, g, b)
                            }
                            destination.setPixels(outputPixels, y * CORE_SIZE, CORE_SIZE, coreX, coreY + y, copyWidth, 1)
                        }
                        coreX += CORE_SIZE
                    }
                    coreY += CORE_SIZE
                }
                progress(ProcessingStage.COLOR_GRADING)
                progress(ProcessingStage.EXPORTING)
                output.parentFile?.mkdirs()
                FileOutputStream(output).use { check(destination.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it)) { "JPEG encode gagal." } }
                copyCaptureMetadata(original, output)
                ProcessingResult.Success(output, usedAi = true)
            } catch (e: Exception) {
                output.delete()
                ProcessingResult.Fallback(original, e.message ?: "LiteRT/model gagal; original dipertahankan.")
            } finally {
                inputs.forEach { runCatching { it.close() } }
                outputs.forEach { runCatching { it.close() } }
                runCatching { model?.close() }
                source?.recycle()
                destination?.recycle()
            }
        }

    private fun rotateFromExif(file: File, bitmap: Bitmap): Bitmap {
        val orientation = runCatching { ExifInterface(file).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL) }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.setScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> { matrix.setRotate(90f); matrix.postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_TRANSVERSE -> { matrix.setRotate(270f); matrix.postScale(-1f, 1f) }
            else -> return bitmap
        }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    private fun copyCaptureMetadata(original: File, output: File) {
        runCatching {
            val from = ExifInterface(original)
            val to = ExifInterface(output)
            listOf(ExifInterface.TAG_DATETIME, ExifInterface.TAG_DATETIME_ORIGINAL, ExifInterface.TAG_MAKE, ExifInterface.TAG_MODEL).forEach { tag -> from.getAttribute(tag)?.let { to.setAttribute(tag, it) } }
            to.setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL.toString())
            to.saveAttributes()
        }
    }

    companion object {
        const val MODEL_ASSET = "nafnet_sidd_width32_fp16.tflite"
        private const val TILE_SIZE = 256
        private const val TILE_PIXELS = TILE_SIZE * TILE_SIZE
        private const val TILE_MARGIN = 32
        private const val CORE_SIZE = TILE_SIZE - 2 * TILE_MARGIN
        private const val JPEG_QUALITY = 96
        private const val MAX_PIXELS = 16_000_000L
        private const val MODEL_WORKING_RESERVE_BYTES = 72L * 1024 * 1024
        private const val MAX_HEAP_FRACTION = 0.72
        private val modelDispatcher = Executors.newSingleThreadExecutor { Thread(it, "lcam-litert").apply { isDaemon = true } }.asCoroutineDispatcher()
    }
}
