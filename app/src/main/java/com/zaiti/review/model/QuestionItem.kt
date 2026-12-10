package com.zaiti.review.model

enum class Subject(val label: String) {
    MATH("數學"),
    ENGLISH("英文"),
    SCIENCE("理化"),
    CHINESE("國文"),
    SOCIAL("社會"),
    OTHER("其他")
}

enum class ReviewRating(val label: String) {
    FORGOT("忘了"),
    FUZZY("模糊"),
    REMEMBERED("記住了")
}

data class QuestionItem(
    val id: String,
    val subject: Subject,
    val title: String,
    val ocrText: String,
    val noteText: String,
    val aiHint: String = "",
    val aiExplanation: String = "",
    val cleanImagePath: String,
    val originalImagePath: String,
    val createdAtMs: Long,
    val nextReviewAtMs: Long,
    val intervalDays: Int,
    val reviewCount: Int
) {
    fun isDueForReview(nowMs: Long = System.currentTimeMillis()): Boolean {
        return nextReviewAtMs <= nowMs
    }
}
