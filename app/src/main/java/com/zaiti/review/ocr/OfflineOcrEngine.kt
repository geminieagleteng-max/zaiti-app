package com.zaiti.review.ocr

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.zaiti.review.model.Subject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.math.max
import kotlin.math.roundToInt

data class OcrScanResult(
    val text: String,
    val suggestedTitle: String,
    val suggestedSubject: Subject
)

object OfflineOcrEngine {

    private val recognizer by lazy {
        TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
    }

    /**
     * Prepares a cropped bitmap for ML Kit Chinese OCR by upscaling small strips
     * and adding clean white margins so edge characters aren't clipped.
     */
    private fun prepareForOcr(src: Bitmap): Bitmap {
        val maxSide = max(src.width, src.height)
        val scale = if (maxSide < 1400) {
            (1600f / maxSide.coerceAtLeast(1)).coerceAtMost(2.5f)
        } else {
            1f
        }
        val targetW = (src.width * scale).roundToInt().coerceAtLeast(1)
        val targetH = (src.height * scale).roundToInt().coerceAtLeast(1)
        val pad = 36
        val out = Bitmap.createBitmap(targetW + pad * 2, targetH + pad * 2, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.WHITE)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(src, null, Rect(pad, pad, pad + targetW, pad + targetH), paint)
        return out
    }

    suspend fun recognize(bitmap: Bitmap): OcrScanResult {
        val ocrBitmap = withContext(Dispatchers.Default) { prepareForOcr(bitmap) }
        val rawText = try {
            suspendCancellableCoroutine<String> { cont ->
                val image = InputImage.fromBitmap(ocrBitmap, 0)
                recognizer.process(image)
                    .addOnSuccessListener { result ->
                        cont.resume(result.text.trim())
                    }
                    .addOnFailureListener {
                        cont.resume("")
                    }
            }
        } finally {
            if (ocrBitmap != bitmap) ocrBitmap.recycle()
        }

        val cleanedLines = rawText.lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        val title = cleanedLines.firstOrNull()
            ?.take(36)
            ?: "未命名錯題"

        val subject = guessSubject(rawText)
        return OcrScanResult(
            text = cleanedLines.joinToString("\n"),
            suggestedTitle = title,
            suggestedSubject = subject
        )
    }

    fun guessSubject(text: String): Subject {
        val lower = text.lowercase()
        val mathKeywords = listOf(
            "方程式", "三角形", "面積", "體積", "函數", "座標", "平方", "根號",
            "因式分解", "機率", "等差", "sin", "cos", "tan", "cm", "∠", "△"
        )
        if (mathKeywords.any { lower.contains(it) }) return Subject.MATH

        val scienceKeywords = listOf(
            "牛頓", "加速度", "電流", "電壓", "電阻", "莫耳", "mol", "化學", "原子",
            "分子", "密度", "質量", "濃度", "細胞", "光合作用", "dna", "基因", "酸鹼", "ph",
            "電磁", "磁鐵", "磁力", "磁場", "安培", "發電機", "電動機", "靜電", "電路",
            "折射", "反射", "透鏡", "頻率", "波長", "熱量", "比熱", "氧化", "還原", "離子"
        )
        if (scienceKeywords.any { lower.contains(it) }) return Subject.SCIENCE

        val socialKeywords = listOf(
            "朝代", "條約", "憲法", "民主", "地形", "氣候", "季風", "經緯", "gdp",
            "公民", "歷史", "地理", "選舉", "立法院"
        )
        if (socialKeywords.any { lower.contains(it) }) return Subject.SOCIAL

        val chineseKeywords = listOf(
            "文言", "修辭", "成語", "注音", "詩經", "唐詩", "絕句", "律詩", "作者", "古人", "通假"
        )
        if (chineseKeywords.any { lower.contains(it) }) return Subject.CHINESE

        // If mostly English letters, classify as English
        val letters = text.count { it in 'a'..'z' || it in 'A'..'Z' }
        val nonSpace = text.count { !it.isWhitespace() }.coerceAtLeast(1)
        if (letters.toFloat() / nonSpace.toFloat() > 0.55f) return Subject.ENGLISH

        return Subject.OTHER
    }
}
