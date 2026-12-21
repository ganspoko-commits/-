package app.platform.base.feedback

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.InputStream
import kotlin.coroutines.resume

/** Готовый к отправке снимок: jpeg для загрузки и уменьшенный bitmap для превью. */
class Attachment(val jpeg: ByteArray, val preview: Bitmap)

/** Передаёт снимок от кнопки «Сообщить» к форме. Снимок забирается один раз. */
class AttachmentHolder {
    @Volatile
    private var value: Attachment? = null

    fun set(attachment: Attachment?) {
        value = attachment
    }

    fun take(): Attachment? {
        val current = value
        value = null
        return current
    }
}

/**
 * Снимок окна приложения (PixelCopy, разрешения не нужны, системные панели и чужие окна не попадают)
 * и подготовка картинки к отправке. Проверяется только на устройстве: JVM-тестов нет.
 */
object ScreenshotCapture {
    private const val JPEG_QUALITY = 80
    private const val DECODE_LIMIT = 2560

    /** null, если снимок сделать не удалось (форма тогда работает без него). */
    suspend fun captureWindow(activity: Activity): Bitmap? = suspendCancellableCoroutine { cont ->
        val view = activity.window.decorView
        if (view.width <= 0 || view.height <= 0) {
            cont.resume(null)
            return@suspendCancellableCoroutine
        }
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        try {
            PixelCopy.request(
                activity.window,
                bitmap,
                PixelCopy.OnPixelCopyFinishedListener { result ->
                    if (cont.isActive) cont.resume(if (result == PixelCopy.SUCCESS) bitmap else null)
                },
                Handler(Looper.getMainLooper()),
            )
        } catch (e: IllegalArgumentException) {
            if (cont.isActive) cont.resume(null)
        }
    }

    /** Уменьшает до FeedbackRules.MAX_IMAGE_SIDE по длинной стороне и сжимает в JPEG. */
    suspend fun prepare(source: Bitmap): Attachment = withContext(Dispatchers.Default) {
        val size = FeedbackRules.scaleSize(source.width, source.height)
        val scaled = if (size.width == source.width && size.height == source.height) {
            source
        } else {
            Bitmap.createScaledBitmap(source, size.width, size.height, true)
        }
        val bytes = ByteArrayOutputStream().use { out ->
            scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
            out.toByteArray()
        }
        Attachment(bytes, scaled)
    }

    /** Картинка из системного выбора фото. Большие снимки читаются с уменьшением, поворот по EXIF учитывается. */
    suspend fun decodeUri(context: Context, uri: Uri): Bitmap? = withContext(Dispatchers.IO) {
        try {
            val resolver = context.contentResolver
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / sample > DECODE_LIMIT) sample *= 2
            val options = BitmapFactory.Options().apply { inSampleSize = sample }
            val decoded = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
                ?: return@withContext null
            val rotation = resolver.openInputStream(uri)?.use { exifRotation(it) } ?: 0
            if (rotation == 0) {
                decoded
            } else {
                val matrix = Matrix().apply { postRotate(rotation.toFloat()) }
                Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        } catch (e: OutOfMemoryError) {
            null
        }
    }

    private fun exifRotation(stream: InputStream): Int = try {
        when (ExifInterface(stream).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90
            ExifInterface.ORIENTATION_ROTATE_180 -> 180
            ExifInterface.ORIENTATION_ROTATE_270 -> 270
            else -> 0
        }
    } catch (e: Exception) {
        0
    }
}
