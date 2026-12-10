package com.zaiti.review.ai

import android.graphics.Bitmap
import android.util.Base64
import com.zaiti.review.model.Subject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.max
import kotlin.math.roundToInt

data class AiAnalysisResult(
    val title: String,
    val subject: Subject,
    val questionText: String,
    val hint: String,
    val explanation: String
)

object GeminiClient {

    suspend fun analyzeQuestion(
        apiKey: String,
        model: String,
        cleanBitmap: Bitmap,
        originalBitmap: Bitmap? = null
    ): Result<AiAnalysisResult> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanKey = apiKey.trim()
            if (cleanKey.isEmpty()) {
                error("請先在右上角 AI 設定填入 Gemini API Key")
            }
            val cleanModel = model.trim().ifBlank { AiSettingsStore.DEFAULT_MODEL }

            val parts = JSONArray().apply {
                put(
                    JSONObject().put(
                        "text",
                        """
                        你是台灣國高中課業家教與專業考卷辨識助手。
                        我提供了一張「已擦除筆跡的空白題目圖」${if (originalBitmap != null) "，以及一張「原始含手寫算式/批改的考卷圖」" else ""}。
                        請仔細閱讀圖片中的題目（包含多選題選項、數學公式、理化符號），以繁體中文回傳嚴格的 JSON 物件，欄位如下：
                        {
                          "title": "簡短精準的題目標題（含核心考點，最多 28 字）",
                          "subject": "只能是 MATH, ENGLISH, SCIENCE, CHINESE, SOCIAL, OTHER 之一",
                          "questionText": "完整且精準辨識後的題幹與選項（保留合理換行，修正 OCR 常見錯字與符號）",
                          "hint": "一句不直接爆雷答案的解題提示（引導思考關鍵觀念或公式，45 字內）",
                          "explanation": "【正確答案】...\n【分步詳解】條列清楚推導過程與各選項對錯原因\n【錯因與提醒】針對原圖手寫算式或本題最易錯觀念給出簡短提醒"
                        }
                        """.trimIndent()
                    )
                )
                put(imagePart(cleanBitmap))
                if (originalBitmap != null) {
                    put(imagePart(originalBitmap))
                }
            }

            val requestBody = JSONObject().apply {
                put(
                    "contents",
                    JSONArray().put(
                        JSONObject()
                            .put("role", "user")
                            .put("parts", parts)
                    )
                )
                put(
                    "generationConfig",
                    JSONObject()
                        .put("temperature", 0.2)
                        .put("responseMimeType", "application/json")
                )
            }

            val encodedKey = URLEncoder.encode(cleanKey, "UTF-8")
            val endpoint =
                "https://generativelanguage.googleapis.com/v1beta/models/$cleanModel:generateContent?key=$encodedKey"

            val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 20_000
                readTimeout = 60_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }

            try {
                conn.outputStream.use { os ->
                    os.write(requestBody.toString().toByteArray(Charsets.UTF_8))
                }

                val code = conn.responseCode
                val responseText = (if (code in 200..299) conn.inputStream else conn.errorStream)
                    ?.bufferedReader(Charsets.UTF_8)
                    ?.use { it.readText() }
                    .orEmpty()

                if (code !in 200..299) {
                    val serverMsg = runCatching {
                        JSONObject(responseText).optJSONObject("error")?.optString("message").orEmpty()
                    }.getOrDefault("")
                    val friendly = when (code) {
                        400, 401, 403 -> "API Key 無效或權限不足（HTTP $code）"
                        404 -> "找不到模型「$cleanModel」，請在 AI 設定確認模型名稱"
                        429 -> "Gemini 免費額度暫時達上限，請稍等一下再試"
                        else -> "AI 連線失敗（HTTP $code）"
                    }
                    error(if (serverMsg.isNotBlank()) "$friendly：$serverMsg" else friendly)
                }

                parseGeminiResponse(responseText)
            } finally {
                conn.disconnect()
            }
        }
    }

    private fun imagePart(bitmap: Bitmap): JSONObject {
        val scaled = downscaleForApi(bitmap, maxDim = 1400)
        val baos = ByteArrayOutputStream()
        try {
            scaled.compress(Bitmap.CompressFormat.JPEG, 84, baos)
        } finally {
            if (scaled != bitmap) scaled.recycle()
        }
        val b64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
        return JSONObject().put(
            "inline_data",
            JSONObject()
                .put("mime_type", "image/jpeg")
                .put("data", b64)
        )
    }

    private fun downscaleForApi(src: Bitmap, maxDim: Int): Bitmap {
        val maxSide = max(src.width, src.height)
        if (maxSide <= maxDim) return src
        val scale = maxDim.toFloat() / maxSide.toFloat()
        val w = (src.width * scale).roundToInt().coerceAtLeast(1)
        val h = (src.height * scale).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(src, w, h, true)
    }

    private fun parseGeminiResponse(rawJson: String): AiAnalysisResult {
        val root = JSONObject(rawJson)
        val candidates = root.optJSONArray("candidates")
            ?: error("AI 未回傳結果，請重試")
        val first = candidates.optJSONObject(0)
            ?: error("AI 回傳內容為空，請重試")
        val parts = first.optJSONObject("content")?.optJSONArray("parts")
            ?: error("AI 回傳格式異常")

        val textBuilder = StringBuilder()
        for (i in 0 until parts.length()) {
            val t = parts.optJSONObject(i)?.optString("text", "").orEmpty()
            if (t.isNotBlank()) textBuilder.append(t)
        }
        val content = textBuilder.toString()
            .trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()

        val jsonObj = JSONObject(content)
        val subjectName = jsonObj.optString("subject", Subject.OTHER.name).trim().uppercase()
        val subject = runCatching { Subject.valueOf(subjectName) }.getOrDefault(Subject.OTHER)

        return AiAnalysisResult(
            title = jsonObj.optString("title", "").trim().ifBlank { "未命名錯題" },
            subject = subject,
            questionText = jsonObj.optString("questionText", "").trim(),
            hint = jsonObj.optString("hint", "").trim(),
            explanation = jsonObj.optString("explanation", "").trim()
        )
    }
}
