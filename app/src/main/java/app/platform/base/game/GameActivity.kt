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
        addBalanceEditor()
    }

    private fun addBalanceEditor() {
        val button = Button(this).apply {
            text = "Характеристики"
            setOnClickListener {
                if (intent.getBooleanExtra("balance_admin", false)) showBalanceEditor()
                else android.app.AlertDialog.Builder(this@GameActivity)
                    .setMessage("Роль администратора не подтверждена. Проверьте подключение и повторно откройте игру.")
                    .setPositiveButton("OK", null).show()
            }
        }
        addContentView(button, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.TOP or Gravity.END,
        ).apply {
            val density = resources.displayMetrics.density
            setMargins(0, (72 * density).toInt(), (16 * density).toInt(), 0)
        })
    }

    private fun showBalanceEditor() {
        val file = android.util.AtomicFile(File(filesDir, "balance-local.json"))
        val current = try {
            org.json.JSONObject(file.readFully().decodeToString())
        } catch (_: Exception) { org.json.JSONObject() }
        val server = try {
            org.json.JSONObject(File(filesDir, "balance-inbox.json").readText())
        } catch (_: Exception) { org.json.JSONObject() }
        val params = server.optJSONObject("parameters") ?: org.json.JSONObject()
        val actor = server.optJSONObject("characters")?.optJSONObject("player") ?: org.json.JSONObject()
        val keys = listOf("strength", "agility", "mass_kg")
        val defaults = listOf(10.0, 10.0, 80.0)
        val labels = listOf("Сила", "Ловкость", "Масса, кг")
        val layout = android.widget.LinearLayout(this).apply { orientation = android.widget.LinearLayout.VERTICAL }
        val fields = keys.mapIndexed { i, key ->
            layout.addView(android.widget.TextView(this).apply { text = labels[i] })
            android.widget.EditText(this).apply {
                inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
                setText(current.optDouble(key, actor.optDouble(key, params.optDouble(key, defaults[i]))).toString())
                layout.addView(this)
            }
        }
        val dialog = android.app.AlertDialog.Builder(this).setTitle("Админ: характеристики")
            .setView(layout).setNegativeButton("Отмена", null)
            .setNeutralButton("Сброс", null).setPositiveButton("Применить", null).create()
        fun save(value: org.json.JSONObject) {
            try {
                val stream = file.startWrite()
                try {
                    stream.write(value.toString().encodeToByteArray())
                    file.finishWrite(stream)
                } catch (e: Exception) { file.failWrite(stream); throw e }
                dialog.dismiss()
            } catch (_: Exception) {
                android.widget.Toast.makeText(this, "Не удалось сохранить", android.widget.Toast.LENGTH_SHORT).show()
            }
        }
        dialog.setOnShowListener {
            dialog.getButton(android.app.AlertDialog.BUTTON_NEUTRAL).setOnClickListener { save(org.json.JSONObject()) }
            dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val value = org.json.JSONObject()
                for ((i, key) in keys.withIndex()) {
                    val number = fields[i].text.toString().replace(',', '.').toDoubleOrNull()
                    val min = params.optDouble(key + "_min", if (i == 2) 10.0 else 1.0)
                    val max = params.optDouble(key + "_max", if (i == 2) 500.0 else 100.0)
                    if (number == null || !number.isFinite() || number !in min..max) {
                        fields[i].error = "Допустимо: $min–$max"
                        return@setOnClickListener
                    }
                    value.put(key, number)
                }
                save(value)
            }
        }
        dialog.show()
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
