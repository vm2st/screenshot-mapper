package com.vm2st.screenshotmapper.data

import android.content.ContentValues
import android.content.Context
import android.graphics.*
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import com.vm2st.screenshotmapper.domain.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.max

class WireframeRepository(private val context: Context) {
    private val _recent = MutableStateFlow<List<Uri>>(loadRecentFromPrefs().take(10))
    val recent: StateFlow<List<Uri>> = _recent

    suspend fun renderAndSave(nodes: List<UiNode>, screenWidth: Int, screenHeight: Int): Uri = withContext(Dispatchers.Default) {
        val bitmap = Bitmap.createBitmap(screenWidth.coerceAtLeast(1), screenHeight.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Color.BLACK; strokeWidth = 1f }
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 24f; typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL) }

        nodes.filter { it.width > 0 && it.height > 0 }.forEach { node ->
            val shade = (200 - (node.depth * 18)).coerceIn(50, 200)
            fill.color = Color.rgb(shade, shade, shade)
            val rect = RectF(node.left.coerceIn(0, screenWidth).toFloat(), node.top.coerceIn(0, screenHeight).toFloat(), node.right.coerceIn(0, screenWidth).toFloat(), node.bottom.coerceIn(0, screenHeight).toFloat())
            if (rect.width() <= 0f || rect.height() <= 0f) return@forEach
            if (node.isProbablyRound()) canvas.drawOval(rect, fill) else canvas.drawRect(rect, fill)
            val strokeRect = RectF(rect).apply { inset(stroke.strokeWidth / 2f, stroke.strokeWidth / 2f) }
            if (node.isProbablyRound()) canvas.drawOval(strokeRect, stroke) else canvas.drawRect(strokeRect, stroke)
            drawWrappedLabel(canvas, node.text?.takeIf { it.isNotBlank() } ?: node.className.orEmpty().substringAfterLast('.'), rect, textPaint)
        }

        val uri = saveBitmapToGallery(bitmap)
        bitmap.recycle()
        addRecent(uri)
        uri
    }

    private fun drawWrappedLabel(canvas: Canvas, label: String, rect: RectF, paint: Paint) {
        if (label.isBlank() || rect.width() < 16f || rect.height() < 14f) return
        val padding = 4f
        val maxWidth = rect.width() - padding * 2
        var size = minOf(24f, max(10f, rect.height() / 4f))
        paint.textSize = size
        val words = label.split(Regex("\\s+")).filter { it.isNotBlank() }
        fun linesFor(): List<String> {
            val lines = mutableListOf<String>()
            var current = ""
            words.forEach { word ->
                val candidate = if (current.isEmpty()) word else "$current $word"
                if (paint.measureText(candidate) <= maxWidth) current = candidate else {
                    if (current.isNotEmpty()) lines += current
                    current = word
                }
            }
            if (current.isNotEmpty()) lines += current
            return lines
        }
        var lines = linesFor()
        while (size > 8f && lines.size * (size + 2f) > rect.height() - padding * 2) {
            size -= 1f; paint.textSize = size; lines = linesFor()
        }
        val lineHeight = size + 2f
        var y = rect.top + padding - paint.ascent()
        val maxY = rect.bottom - padding
        lines.forEach { line ->
            if (y <= maxY) canvas.drawText(line, rect.left + padding, y, paint)
            y += lineHeight
        }
    }

    private fun saveBitmapToGallery(bitmap: Bitmap): Uri {
        val name = "wireframe_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())}.png"
        return if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, name)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/ScreenshotMapper")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = requireNotNull(resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values))
            resolver.openOutputStream(uri)?.use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            values.clear(); values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            uri
        } else {
            @Suppress("DEPRECATION")
            val dir = File(android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_PICTURES), "ScreenshotMapper").apply { mkdirs() }
            val file = File(dir, name)
            FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DATA, file.absolutePath)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.DISPLAY_NAME, name)
            }
            context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: Uri.fromFile(file)
        }
    }

    fun addExternalRecent(uri: Uri) = addRecent(uri)

    private fun addRecent(uri: Uri) {
        val allSaved = loadRecentFromPrefs()
        val updatedAll = listOf(uri) + allSaved.filterNot { it == uri }
        _recent.value = updatedAll.take(10)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_RECENT, updatedAll.joinToString("\n") { it.toString() })
            .apply()
    }

    private fun loadRecentFromPrefs(): List<Uri> {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val raw = prefs.all[KEY_RECENT]
        return when (raw) {
            is String -> raw.lineSequence()
                .filter { it.isNotBlank() }
                .map(Uri::parse)
                .toList()
            is Set<*> -> raw.filterIsInstance<String>()
                .map(Uri::parse)
                .also { migrated ->
                    prefs.edit()
                        .putString(KEY_RECENT, migrated.joinToString("\n") { it.toString() })
                        .apply()
                }
            else -> emptyList()
        }
    }

    companion object {
        private const val PREFS = "wireframes"
        private const val KEY_RECENT = "recent"
    }
}
