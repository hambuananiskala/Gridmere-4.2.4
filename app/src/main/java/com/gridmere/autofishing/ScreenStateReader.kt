package com.gridmere.autofishing

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.min

/** On-device OCR for screen-state labels, not challenge answers. */
class ScreenStateReader {
    data class Point(val x: Float, val y: Float)
    data class State(val at: Long, val kind: String, val sell: Point? = null,
                     val keep: Point? = null, val nice: Point? = null)
    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    private val busy = AtomicBoolean(false)
    private val generation = AtomicLong(0L)
    @Volatile private var latest: State? = null
    @Volatile private var closed = false
    private var lastScan = 0L

    fun invalidate() { generation.incrementAndGet(); latest = null }

    fun scan(frame: Bitmap, now: Long): State? {
        if (!closed && now - lastScan >= 250L && busy.compareAndSet(false, true)) {
            lastScan = now
            val epoch = generation.get()
            val factor = min(1f, 1600f / frame.width)
            val scaled = Bitmap.createScaledBitmap(frame,
                (frame.width * factor).toInt().coerceAtLeast(1),
                (frame.height * factor).toInt().coerceAtLeast(1), true)
            val copy = if (scaled === frame) frame.copy(Bitmap.Config.ARGB_8888, false) else scaled
            if (copy == null) { busy.set(false); return null }
            val w = copy.width.toFloat(); val h = copy.height.toFloat()
            try {
                recognizer.process(InputImage.fromBitmap(copy, 0)).addOnCompleteListener { task ->
                    try {
                        if (!closed && generation.get() == epoch && task.isSuccessful) {
                            val result = task.result ?: return@addOnCompleteListener
                            val all = result.text.lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")
                            val lines = result.textBlocks.flatMap { it.lines }
                            fun point(label: String): Point? {
                                val line = lines.firstOrNull { it.text.trim().equals(label, true) } ?: return null
                                val b = line.boundingBox ?: return null
                                if (b.centerY() < h * .35f || b.centerY() > h * .9f ||
                                    b.centerX() < w * .12f || b.centerX() > w * .88f) return null
                                return Point(b.centerX() * 100f / w, b.centerY() * 100f / h)
                            }
                            val challenge = listOf("quick check", "still there", "tap the", "which fish",
                                "which is", "choose the", "select the", "pick the", "manakah", "submit",
                                "pilih ikan", "smallest fish", "largest fish", "middle fish")
                                .any { all.contains(it) }
                            val sell = point("Sell") ?: point("Jual")
                            val keep = point("Keep") ?: point("Simpan")
                            val nice = point("Nice")
                            val centerText = lines.any {
                                val b = it.boundingBox
                                b != null && b.centerX() > w * .25f && b.centerX() < w * .75f &&
                                    b.centerY() > h * .25f && b.centerY() < h * .75f && it.text.trim().length >= 5
                            }
                            // A small player-name label is not a dialog. For bite detection only,
                            // require the normal day HUD and absence of substantial central text.
                            val largeCenterText = lines.any {
                                val b = it.boundingBox
                                b != null && b.centerX() > w * .20f && b.centerX() < w * .80f &&
                                    b.centerY() > h * .20f && b.centerY() < h * .80f &&
                                    it.text.trim().length >= 5 && (b.height() >= h * .035f || b.width() >= w * .19f)
                            }
                            // HUD OCR may split Day and its number into separate lines.
                            val hudText = lines.filter {
                                val b = it.boundingBox
                                b != null && b.centerX() < w * .25f && b.centerY() < h * .25f
                            }.joinToString(" ") { it.text }
                            val day = Regex("(?i)(day|hari)[ :]*[0-9]+").containsMatchIn(hudText)
                            val fishingTitle = lines.filter {
                                val b = it.boundingBox
                               b != null && b.centerX().toFloat() in (w * .25f)..(w * .75f) && b.centerY() < h * .12f
                            }.joinToString(" ") { it.text.lowercase(Locale.ROOT) }
                                .replace(Regex("[^a-z ]"), " ").replace(Regex(" +"), " ")
                            latest = when {
                                challenge -> State(now, "MANUAL")
                                all.contains("fish caught") && sell != null && keep != null -> State(now, "FISH", sell, keep)
                                all.contains("something on the line") && nice != null -> State(now, "ITEM", nice = nice)
                                (all.contains("catch the fish") || all.contains("tangkap ikan") || fishingTitle.contains("catch the fish") || fishingTitle.contains("tangkap ikan")) -> State(now, "FISHING")
                                day && !centerText -> State(now, "NORMAL")
                                day && !largeCenterText -> State(now, "BITE_CANDIDATE")
                                else -> State(now, "UNKNOWN")
                            }
                        } else if (generation.get() == epoch) latest = null
                    } finally { copy.recycle(); busy.set(false) }
                }
            } catch (_: Exception) { copy.recycle(); busy.set(false); latest = null }
        }
        return latest?.takeIf { now - it.at <= 850L }
    }
    fun close() { closed = true; invalidate(); recognizer.close() }
}
