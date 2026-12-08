package id.lyytzy.lcam.processing

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import com.google.ai.edge.litert.Accelerator
import com.google.ai.edge.litert.CompiledModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.Executors

/** Real-image denoising with NAFNet-SIDD-width32. Model/TensorBuffer calls share one worker thread. */
class LiteRtNafNetPhotoProcessor : PhotoProcessor {
    override suspend fun process(context: Context, original: File, output: File, progress: suspend (ProcessingStage) -> Unit): ProcessingResult = withContext(modelDispatcher) {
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
            if (pixels > MAX_PIXELS || estimatedBytes > Runtime.getRuntime().maxMemory() * MAX_HEAP_FRACTION) return@withContext ProcessingResult.Fallback(original, "Resolusi foto melebihi batas memori aman untuk AI pada perangkat ini.")
            val decoded = BitmapFactory.decodeFile(original.absolutePath, BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888; inScaled = false }) ?: return@withContext ProcessingResult.Fallback(original, "Dekode foto gagal.")
            val oriented = rotateFromExif(original, decoded)
            source = oriented
            if (oriented !== decoded) decoded.recycle()
            val enhanced = Bitmap.createBitmap(oriented.width, oriented.height, Bitmap.Config.ARGB_8888)
            destination = enhanced
            progress(ProcessingStage.DENOISING)
            val modelFile = ensureModelDownloaded(context)
            currentCoroutineContext().ensureActive()
            val activeModel = CompiledModel.create(modelFile.absolutePath, CompiledModel.Options(Accelerator.GPU, Accelerator.CPU), null)
            model = activeModel
            inputs = activeModel.createInputBuffers()
            outputs = activeModel.createOutputBuffers()
            check(inputs.isNotEmpty() && outputs.isNotEmpty()) { "Model tidak menyediakan tensor input/output." }
            val input = FloatArray(TILE_PIXELS * CHANNELS)
            val row = IntArray(TILE_SIZE)
            val outputPixels = IntArray(CORE_SIZE * CORE_SIZE)
            progress(ProcessingStage.ENHANCING)
            var coreY = 0
            while (coreY < oriented.height) {
                currentCoroutineContext().ensureActive()
                var coreX = 0
                while (coreX < oriented.width) {
                    currentCoroutineContext().ensureActive()
                    val tileX = coreX - TILE_MARGIN
                    val tileY = coreY - TILE_MARGIN
                    for (ty in 0 until TILE_SIZE) {
                        val sy = (tileY + ty).coerceIn(0, oriented.height - 1)
                        val firstX = tileX.coerceIn(0, oriented.width - 1)
                        val count = (oriented.width - firstX).coerceIn(1, TILE_SIZE)
                        oriented.getPixels(row, 0, TILE_SIZE, firstX, sy, count, 1)
                        for (tx in 0 until TILE_SIZE) {
                            val sx = (tileX + tx).coerceIn(0, oriented.width - 1)
                            val pixel = row[(sx - firstX).coerceIn(0, count - 1)]
                            val i = ty * TILE_SIZE + tx
                            input[i] = Color.red(pixel) / 255f
                            input[TILE_PIXELS + i] = Color.green(pixel) / 255f
                            input[2 * TILE_PIXELS + i] = Color.blue(pixel) / 255f
                        }
                    }
                    inputs[0].writeFloat(input)
                    activeModel.run(inputs, outputs)
                    val values = outputs[0].readFloat()
                    check(values.size == TILE_PIXELS * CHANNELS) { "Dimensi keluaran NAFNet bukan [1,3,256,256]." }
                    val copyWidth = minOf(CORE_SIZE, oriented.width - coreX)
                    val copyHeight = minOf(CORE_SIZE, oriented.height - coreY)
                    for (y in 0 until copyHeight) {
                        for (x in 0 until copyWidth) {
                            val i = (y + TILE_MARGIN) * TILE_SIZE + x + TILE_MARGIN
                            val r = (values[i].coerceIn(0f, 1f) * 255f).toInt()
                            val g = (values[TILE_PIXELS + i].coerceIn(0f, 1f) * 255f).toInt()
                            val b = (values[2 * TILE_PIXELS + i].coerceIn(0f, 1f) * 255f).toInt()
                            outputPixels[y * CORE_SIZE + x] = Color.rgb(r, g, b)
                        }
                        enhanced.setPixels(outputPixels, y * CORE_SIZE, CORE_SIZE, coreX, coreY + y, copyWidth, 1)
                    }
                    coreX += CORE_SIZE
                }
                coreY += CORE_SIZE
            }
            progress(ProcessingStage.COLOR_GRADING)
            progress(ProcessingStage.EXPORTING)
            output.parentFile?.mkdirs()
            FileOutputStream(output).use { stream -> check(enhanced.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, stream)) { "Encoding JPEG gagal." } }
            copyCaptureMetadata(original, output)
            ProcessingResult.Success(output, usedAi = true)
        } catch (e: CancellationException) {
            output.delete(); throw e
        } catch (e: Exception) {
            output.delete(); ProcessingResult.Fallback(original, e.message ?: "Model LiteRT gagal; original tetap digunakan.")
        } finally {
            inputs.forEach { runCatching { it.close() } }
            outputs.forEach { runCatching { it.close() } }
            runCatching { model?.close() }
            source?.recycle()
            destination?.recycle()
        }
    }

    private suspend fun ensureModelDownloaded(context: Context): File = withContext(Dispatchers.IO) {
        val directory = File(context.noBackupFilesDir, "models").apply { mkdirs() }
        val target = File(directory, "nafnet-sidd-width32-$MODEL_REVISION.tflite")
        if (target.isFile && target.length() == MODEL_SIZE_BYTES && sha256(target) == MODEL_SHA256) return@withContext target
        target.delete()
        val temporary = File(directory, "${target.name}.download").apply { delete() }
        val connection = (URL(MODEL_URL).openConnection() as HttpURLConnection).apply { connectTimeout = 20_000; readTimeout = 60_000; instanceFollowRedirects = true }
        try {
            connection.connect()
            check(connection.responseCode in 200..299) { "Unduhan model gagal (HTTP ${connection.responseCode})." }
            check(connection.contentLengthLong == MODEL_SIZE_BYTES) { "Ukuran model yang diunduh tidak sesuai." }
            connection.inputStream.use { input -> FileOutputStream(temporary).use { output ->
                val buffer = ByteArray(1024 * 1024); var total = 0L
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val count = input.read(buffer); if (count < 0) break
                    total += count; check(total <= MODEL_SIZE_BYTES) { "Unduhan model melebihi ukuran yang diharapkan." }
                    output.write(buffer, 0, count)
                }
                output.fd.sync(); check(total == MODEL_SIZE_BYTES) { "Unduhan model tidak lengkap." }
            } }
            check(sha256(temporary) == MODEL_SHA256) { "SHA-256 model tidak cocok; model ditolak." }
            check(temporary.renameTo(target)) { "Tidak dapat memasang berkas model." }
            target
        } catch (e: Exception) { temporary.delete(); throw e } finally { connection.disconnect() }
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input -> val buffer = ByteArray(64 * 1024); while (true) { val count = input.read(buffer); if (count < 0) break; digest.update(buffer, 0, count) } }
        return digest.digest().joinToString("") { "%02x".format(it) }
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

    private fun copyCaptureMetadata(original: File, output: File) = runCatching {
        val from = ExifInterface(original); val to = ExifInterface(output)
        listOf(ExifInterface.TAG_DATETIME, ExifInterface.TAG_DATETIME_ORIGINAL, ExifInterface.TAG_MAKE, ExifInterface.TAG_MODEL).forEach { tag -> from.getAttribute(tag)?.let { to.setAttribute(tag, it) } }
        to.setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL.toString()); to.saveAttributes()
    }

    companion object {
        private const val MODEL_REVISION = "780c44a552597e7befb66f97ac71d2b44ad0fbc6"
        private const val MODEL_URL = "https://huggingface.co/litert-community/NAFNet-SIDD-width32-LiteRT/resolve/780c44a552597e7befb66f97ac71d2b44ad0fbc6/nafnet_sidd_width32_fp16.tflite?download=true"
        private const val MODEL_SIZE_BYTES = 62_454_048L
        private const val MODEL_SHA256 = "f8fbaa422411683c53e802cf7cc7cf9be0a0de00886ad4af057232e26b172a0c"
        private const val TILE_SIZE = 256; private const val TILE_PIXELS = TILE_SIZE * TILE_SIZE; private const val CHANNELS = 3
        private const val TILE_MARGIN = 32; private const val CORE_SIZE = TILE_SIZE - 2 * TILE_MARGIN
        private const val JPEG_QUALITY = 96; private const val MAX_PIXELS = 16_000_000L
        private const val MODEL_WORKING_RESERVE_BYTES = 72L * 1024 * 1024; private const val MAX_HEAP_FRACTION = 0.72
        private val modelDispatcher = Executors.newSingleThreadExecutor { Thread(it, "lcam-litert").apply { isDaemon = true } }.asCoroutineDispatcher()
    }
}
