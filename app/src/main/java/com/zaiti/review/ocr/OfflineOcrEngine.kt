package com.zaiti.review.ocr

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.zaiti.review.model.Subject
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

data class OcrScanResult(
    val text: String,
    val suggestedTitle: String,
    val suggestedSubject: Subject
)

object OfflineOcrEngine {

    private val recognizer by lazy {
        TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
    }

    suspend fun recognize(bitmap: Bitmap): OcrScanResult {
        val rawText = suspendCancellableCoroutine<String> { cont ->
            val image = InputImage.fromBitmap(bitmap, 0)
            recognizer.process(image)
                .addOnSuccessListener { result ->
                    cont.resume(result.text.trim())
                }
                .addOnFailureListener {
                    cont.resume("")
                }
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
            "分子", "密度", "質量", "濃度", "細胞", "光合作用", "dna", "基因", "酸鹼", "ph"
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
