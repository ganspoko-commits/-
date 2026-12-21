package app.platform.base.game

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.view.Gravity
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import app.platform.base.feedback.ScreenshotCapture
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import org.godotengine.godot.GodotActivity
import java.io.File

class GameActivity : GodotActivity() {
    private val reportScope = MainScope()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val button = Button(this).apply {
            text = "Сообщить"
            setOnClickListener {
                isEnabled = false
                reportScope.launch {
                    val file = File(cacheDir, REPORT_FILE)
                    file.delete()
                    try {
                        val bitmap = captureGame()
                        if (bitmap != null) {
                            file.writeBytes(ScreenshotCapture.prepare(bitmap).jpeg)
                        }
                    } catch (e: Exception) {
                        file.delete()
                        if (e is kotlinx.coroutines.CancellationException) throw e
                    }
                    setResult(Activity.RESULT_OK, Intent().putExtra(REPORT_EXTRA, true))
                    finish()
                }
            }
        }
        val margin = (16 * resources.displayMetrics.density).toInt()
        addContentView(button, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.TOP or Gravity.END,
        ).apply { setMargins(margin, margin, margin, margin) })
    }

    private fun findSurface(view: View): SurfaceView? {
        if (view is SurfaceView) return view
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                findSurface(view.getChildAt(i))?.let { return it }
            }
        }
        return null
    }

    private suspend fun captureGame(): Bitmap? {
        val surface = findSurface(window.decorView) ?: return ScreenshotCapture.captureWindow(this)
        if (surface.width <= 0 || surface.height <= 0) return null
        return suspendCancellableCoroutine { cont ->
            val bitmap = Bitmap.createBitmap(surface.width, surface.height, Bitmap.Config.ARGB_8888)
            try {
                PixelCopy.request(surface, bitmap, { result ->
                    if (cont.isActive) cont.resume(if (result == PixelCopy.SUCCESS) bitmap else null)
                }, Handler(Looper.getMainLooper()))
            } catch (e: IllegalArgumentException) {
                if (cont.isActive) cont.resume(null)
            }
        }
    }

    override fun onDestroy() {
        reportScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val REPORT_FILE = "pupu-feedback.jpg"
        const val REPORT_EXTRA = "pupu_report"
    }
}
