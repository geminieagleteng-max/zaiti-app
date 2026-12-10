package com.zaiti.review.data

import android.content.Context
import android.graphics.Bitmap
import com.zaiti.review.model.QuestionItem
import com.zaiti.review.model.ReviewRating
import com.zaiti.review.model.Subject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

class QuestionRepository(context: Context) {

    private val questionsDir = File(context.filesDir, "questions").apply {
        if (!exists()) mkdirs()
    }
    private val metaFile = File(questionsDir, "questions.json")

    suspend fun loadAll(): List<QuestionItem> = withContext(Dispatchers.IO) {
        if (!metaFile.exists()) return@withContext emptyList()
        val raw = runCatching { metaFile.readText() }.getOrDefault("[]")
        val arr = runCatching { JSONArray(raw) }.getOrElse { JSONArray() }
        val list = mutableListOf<QuestionItem>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val subject = runCatching {
                Subject.valueOf(obj.optString("subject", Subject.OTHER.name))
            }.getOrDefault(Subject.OTHER)
            list.add(
                QuestionItem(
                    id = obj.optString("id"),
                    subject = subject,
                    title = obj.optString("title", "未命名錯題"),
                    ocrText = obj.optString("ocrText", ""),
                    noteText = obj.optString("noteText", ""),
                    aiHint = obj.optString("aiHint", ""),
                    aiExplanation = obj.optString("aiExplanation", ""),
                    cleanImagePath = obj.optString("cleanImagePath", ""),
                    originalImagePath = obj.optString("originalImagePath", ""),
                    createdAtMs = obj.optLong("createdAtMs", 0L),
                    nextReviewAtMs = obj.optLong("nextReviewAtMs", 0L),
                    intervalDays = obj.optInt("intervalDays", 0),
                    reviewCount = obj.optInt("reviewCount", 0)
                )
            )
        }
        list.sortedByDescending { it.createdAtMs }
    }

    private fun saveAllSync(items: List<QuestionItem>) {
        val arr = JSONArray()
        items.forEach { item ->
            arr.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("subject", item.subject.name)
                    put("title", item.title)
                    put("ocrText", item.ocrText)
                    put("noteText", item.noteText)
                    put("aiHint", item.aiHint)
                    put("aiExplanation", item.aiExplanation)
                    put("cleanImagePath", item.cleanImagePath)
                    put("originalImagePath", item.originalImagePath)
                    put("createdAtMs", item.createdAtMs)
                    put("nextReviewAtMs", item.nextReviewAtMs)
                    put("intervalDays", item.intervalDays)
                    put("reviewCount", item.reviewCount)
                }
            )
        }
        metaFile.writeText(arr.toString())
    }

    suspend fun addQuestion(
        subject: Subject,
        title: String,
        ocrText: String,
        noteText: String,
        aiHint: String = "",
        aiExplanation: String = "",
        cleanBitmap: Bitmap,
        originalBitmap: Bitmap
    ): QuestionItem = withContext(Dispatchers.IO) {
        val id = UUID.randomUUID().toString()
        val cleanFile = File(questionsDir, "clean_$id.jpg")
        val origFile = File(questionsDir, "orig_$id.jpg")

        FileOutputStream(cleanFile).use { fos ->
            cleanBitmap.compress(Bitmap.CompressFormat.JPEG, 92, fos)
        }
        FileOutputStream(origFile).use { fos ->
            originalBitmap.compress(Bitmap.CompressFormat.JPEG, 90, fos)
        }

        val now = System.currentTimeMillis()
        val newItem = QuestionItem(
            id = id,
            subject = subject,
            title = title.ifBlank { "未命名錯題" },
            ocrText = ocrText,
            noteText = noteText,
            aiHint = aiHint,
            aiExplanation = aiExplanation,
            cleanImagePath = cleanFile.absolutePath,
            originalImagePath = origFile.absolutePath,
            createdAtMs = now,
            nextReviewAtMs = now, // Due immediately for first review
            intervalDays = 0,
            reviewCount = 0
        )

        val current = loadAll().toMutableList()
        current.add(0, newItem)
        saveAllSync(current)
        newItem
    }

    suspend fun updateQuestionAi(
        id: String,
        subject: Subject,
        title: String,
        ocrText: String,
        aiHint: String,
        aiExplanation: String
    ): List<QuestionItem> = withContext(Dispatchers.IO) {
        val current = loadAll().map { item ->
            if (item.id != id) {
                item
            } else {
                item.copy(
                    subject = subject,
                    title = title.ifBlank { item.title },
                    ocrText = ocrText.ifBlank { item.ocrText },
                    aiHint = aiHint,
                    aiExplanation = aiExplanation
                )
            }
        }
        saveAllSync(current)
        current
    }

    suspend fun applyReview(id: String, rating: ReviewRating): List<QuestionItem> =
        withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val dayMs = 24L * 60L * 60L * 1000L
            val current = loadAll().map { item ->
                if (item.id != id) {
                    item
                } else {
                    val nextInterval = when (rating) {
                        ReviewRating.FORGOT -> 1
                        ReviewRating.FUZZY -> max(1, (item.intervalDays * 1.5).roundToInt())
                        ReviewRating.REMEMBERED -> when (item.intervalDays) {
                            0 -> 1
                            1 -> 3
                            3 -> 7
                            else -> (item.intervalDays * 2).coerceAtMost(30)
                        }
                    }
                    item.copy(
                        intervalDays = nextInterval,
                        reviewCount = item.reviewCount + 1,
                        nextReviewAtMs = now + nextInterval * dayMs
                    )
                }
            }
            saveAllSync(current)
            current
        }

    suspend fun deleteQuestion(id: String): List<QuestionItem> = withContext(Dispatchers.IO) {
        val current = loadAll()
        val target = current.find { it.id == id }
        target?.let {
            runCatching { File(it.cleanImagePath).delete() }
            runCatching { File(it.originalImagePath).delete() }
        }
        val remaining = current.filterNot { it.id == id }
        saveAllSync(remaining)
        remaining
    }
}
