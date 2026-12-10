package com.zaiti.review.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.PointF
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.zaiti.review.ai.AiSettingsStore
import com.zaiti.review.ai.GeminiClient
import com.zaiti.review.data.QuestionRepository
import com.zaiti.review.image.ImageProcessor
import com.zaiti.review.image.InkEraseOptions
import com.zaiti.review.model.QuestionItem
import com.zaiti.review.model.ReviewRating
import com.zaiti.review.model.Subject
import com.zaiti.review.ocr.OfflineOcrEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class ZaitiUiState(
    val activeTab: Int = 0,
    val questions: List<QuestionItem> = emptyList(),
    val subjectFilter: Subject? = null,
    val searchQuery: String = "",
    val practiceAllInReview: Boolean = false,

    // Scan & Ink-Erase Workbench
    val rawBitmap: Bitmap? = null,
    val corners: List<PointF> = defaultCorners(),
    val warpedBitmap: Bitmap? = null,
    val erasedBitmap: Bitmap? = null,
    val eraseOptions: InkEraseOptions = InkEraseOptions(),
    val isProcessing: Boolean = false,
    val isAiLoading: Boolean = false,
    val draftTitle: String = "",
    val draftSubject: Subject = Subject.OTHER,
    val draftOcrText: String = "",
    val draftNote: String = "",
    val draftAiHint: String = "",
    val draftAiExplanation: String = "",
    val geminiApiKey: String = "",
    val geminiModel: String = AiSettingsStore.DEFAULT_MODEL,
    val statusMessage: String? = null
) {
    val hasAiKey: Boolean get() = geminiApiKey.isNotBlank()
    val filteredQuestions: List<QuestionItem>
        get() = questions.filter { item ->
            val matchSubject = subjectFilter == null || item.subject == subjectFilter
            val q = searchQuery.trim()
            val matchQuery = q.isEmpty() ||
                item.title.contains(q, ignoreCase = true) ||
                item.ocrText.contains(q, ignoreCase = true) ||
                item.noteText.contains(q, ignoreCase = true)
            matchSubject && matchQuery
        }

    val dueQuestions: List<QuestionItem>
        get() {
            val now = System.currentTimeMillis()
            return questions.filter { it.isDueForReview(now) }
        }
}

private fun defaultCorners() = listOf(
    PointF(0.06f, 0.06f),
    PointF(0.94f, 0.06f),
    PointF(0.94f, 0.94f),
    PointF(0.06f, 0.94f)
)

class ZaitiViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = QuestionRepository(application)
    private val aiSettings = AiSettingsStore(application)
    private val _uiState = MutableStateFlow(
        ZaitiUiState(
            geminiApiKey = aiSettings.getApiKey(),
            geminiModel = aiSettings.getModel()
        )
    )
    val uiState: StateFlow<ZaitiUiState> = _uiState.asStateFlow()
    private var eraseJob: Job? = null

    init {
        loadQuestions()
    }

    fun saveAiSettings(apiKey: String, model: String) {
        aiSettings.save(apiKey, model)
        _uiState.update {
            it.copy(
                geminiApiKey = aiSettings.getApiKey(),
                geminiModel = aiSettings.getModel(),
                statusMessage = if (apiKey.isNotBlank()) "已儲存 Gemini AI 設定" else "已清除 API Key（維持離線模式）"
            )
        }
    }

    fun loadQuestions() {
        viewModelScope.launch {
            val list = repository.loadAll()
            _uiState.update { it.copy(questions = list) }
        }
    }

    fun selectTab(tab: Int) {
        _uiState.update { it.copy(activeTab = tab, statusMessage = null) }
    }

    fun setSubjectFilter(subject: Subject?) {
        _uiState.update { it.copy(subjectFilter = subject) }
    }

    fun setSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun setPracticeAllInReview(practiceAll: Boolean) {
        _uiState.update { it.copy(practiceAllInReview = practiceAll) }
    }

    fun createCameraUri(): Uri {
        val ctx = getApplication<Application>()
        val dir = File(ctx.cacheDir, "camera").apply { if (!exists()) mkdirs() }
        val file = File(dir, "scan_${System.currentTimeMillis()}.jpg")
        return FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
    }

    fun loadImageFromUri(uri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(isProcessing = true, statusMessage = "載入圖片中…") }
            val bmp = withContext(Dispatchers.IO) {
                ImageProcessor.loadBitmapWithExif(getApplication(), uri)
            }
            if (bmp == null) {
                _uiState.update {
                    it.copy(isProcessing = false, statusMessage = "無法讀取圖片，請重試")
                }
            } else {
                _uiState.update {
                    it.copy(
                        activeTab = 1,
                        rawBitmap = bmp,
                        corners = defaultCorners(),
                        warpedBitmap = null,
                        erasedBitmap = null,
                        isProcessing = false,
                        draftTitle = "",
                        draftOcrText = "",
                        draftNote = "",
                        draftAiHint = "",
                        draftAiExplanation = "",
                        statusMessage = null
                    )
                }
            }
        }
    }

    fun updateCorner(index: Int, point: PointF) {
        _uiState.update { state ->
            val updated = state.corners.toMutableList()
            if (index in updated.indices) {
                updated[index] = PointF(
                    point.x.coerceIn(0.02f, 0.98f),
                    point.y.coerceIn(0.02f, 0.98f)
                )
            }
            state.copy(corners = updated)
        }
    }

    fun resetToCrop() {
        _uiState.update {
            it.copy(warpedBitmap = null, erasedBitmap = null, statusMessage = null)
        }
    }

    fun clearDraft() {
        _uiState.update {
            it.copy(
                rawBitmap = null,
                warpedBitmap = null,
                erasedBitmap = null,
                draftTitle = "",
                draftOcrText = "",
                draftNote = "",
                draftAiHint = "",
                draftAiExplanation = "",
                statusMessage = null
            )
        }
    }

    fun applyCropAndErase() {
        val raw = _uiState.value.rawBitmap ?: return
        val corners = _uiState.value.corners
        val options = _uiState.value.eraseOptions
        viewModelScope.launch {
            _uiState.update { it.copy(isProcessing = true, statusMessage = "正在拉直考卷並擦除手寫筆跡…") }
            val (warped, erased) = withContext(Dispatchers.Default) {
                val w = ImageProcessor.perspectiveWarp(raw, corners)
                val e = ImageProcessor.eraseHandwriting(w, options)
                w to e
            }
            _uiState.update {
                it.copy(
                    warpedBitmap = warped,
                    erasedBitmap = erased,
                    statusMessage = "正在離線辨識題目文字…"
                )
            }
            val ocr = OfflineOcrEngine.recognize(erased)
            _uiState.update {
                it.copy(
                    isProcessing = false,
                    draftTitle = ocr.suggestedTitle,
                    draftSubject = ocr.suggestedSubject,
                    draftOcrText = ocr.text,
                    statusMessage = null
                )
            }
        }
    }

    fun rotateRawBitmap() {
        val raw = _uiState.value.rawBitmap ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isProcessing = true) }
            val rotated = withContext(Dispatchers.Default) {
                ImageProcessor.rotate90(raw)
            }
            _uiState.update {
                it.copy(
                    rawBitmap = rotated,
                    corners = defaultCorners(),
                    isProcessing = false
                )
            }
        }
    }

    fun rotateResultBitmap() {
        val warped = _uiState.value.warpedBitmap ?: return
        val erased = _uiState.value.erasedBitmap ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isProcessing = true, statusMessage = "旋轉並重新辨識文字…") }
            val (rotWarped, rotErased) = withContext(Dispatchers.Default) {
                ImageProcessor.rotate90(warped) to ImageProcessor.rotate90(erased)
            }
            _uiState.update {
                it.copy(
                    warpedBitmap = rotWarped,
                    erasedBitmap = rotErased
                )
            }
            val ocr = OfflineOcrEngine.recognize(rotErased)
            _uiState.update {
                it.copy(
                    isProcessing = false,
                    draftTitle = ocr.suggestedTitle,
                    draftSubject = ocr.suggestedSubject,
                    draftOcrText = ocr.text,
                    statusMessage = null
                )
            }
        }
    }

    fun updateEraseOptions(options: InkEraseOptions) {
        val warped = _uiState.value.warpedBitmap ?: return
        _uiState.update { it.copy(eraseOptions = options) }
        eraseJob?.cancel()
        eraseJob = viewModelScope.launch {
            delay(60)
            val erased = withContext(Dispatchers.Default) {
                ImageProcessor.eraseHandwriting(warped, options)
            }
            _uiState.update { it.copy(erasedBitmap = erased) }
        }
    }

    fun updateDraftTitle(title: String) {
        _uiState.update { it.copy(draftTitle = title) }
    }

    fun updateDraftSubject(subject: Subject) {
        _uiState.update { it.copy(draftSubject = subject) }
    }

    fun updateDraftNote(note: String) {
        _uiState.update { it.copy(draftNote = note) }
    }

    fun updateDraftAiHint(hint: String) {
        _uiState.update { it.copy(draftAiHint = hint) }
    }

    fun updateDraftAiExplanation(explanation: String) {
        _uiState.update { it.copy(draftAiExplanation = explanation) }
    }

    fun analyzeDraftWithAi() {
        val state = _uiState.value
        val clean = state.erasedBitmap ?: return
        val orig = state.warpedBitmap
        if (state.geminiApiKey.isBlank()) {
            _uiState.update { it.copy(statusMessage = "請先點右上角「AI 設定」填入 Gemini API Key") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isAiLoading = true, statusMessage = "Gemini AI 正在精準讀題與撰寫詳解…") }
            val result = GeminiClient.analyzeQuestion(
                apiKey = state.geminiApiKey,
                model = state.geminiModel,
                cleanBitmap = clean,
                originalBitmap = orig
            )
            result.onSuccess { ai ->
                _uiState.update {
                    it.copy(
                        isAiLoading = false,
                        draftTitle = ai.title,
                        draftSubject = ai.subject,
                        draftOcrText = ai.questionText.ifBlank { it.draftOcrText },
                        draftAiHint = ai.hint,
                        draftAiExplanation = ai.explanation,
                        statusMessage = "AI 讀題與詳解已完成"
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isAiLoading = false,
                        statusMessage = err.message ?: "AI 解析失敗，請稍後再試"
                    )
                }
            }
        }
    }

    fun analyzeSavedQuestionWithAi(item: QuestionItem, onUpdated: (QuestionItem) -> Unit) {
        val state = _uiState.value
        if (state.geminiApiKey.isBlank()) {
            _uiState.update { it.copy(statusMessage = "請先點右上角「AI 設定」填入 Gemini API Key") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isAiLoading = true, statusMessage = "Gemini AI 正在重新讀題與解析…") }
            val (cleanBmp, origBmp) = withContext(Dispatchers.IO) {
                val c = runCatching { BitmapFactory.decodeFile(item.cleanImagePath) }.getOrNull()
                val o = runCatching { BitmapFactory.decodeFile(item.originalImagePath) }.getOrNull()
                c to o
            }
            if (cleanBmp == null) {
                origBmp?.recycle()
                _uiState.update { it.copy(isAiLoading = false, statusMessage = "找不到題目圖片檔案") }
                return@launch
            }
            val result = try {
                GeminiClient.analyzeQuestion(
                    apiKey = state.geminiApiKey,
                    model = state.geminiModel,
                    cleanBitmap = cleanBmp,
                    originalBitmap = origBmp
                )
            } finally {
                cleanBmp.recycle()
                origBmp?.recycle()
            }
            result.onSuccess { ai ->
                val updatedList = repository.updateQuestionAi(
                    id = item.id,
                    subject = ai.subject,
                    title = ai.title,
                    ocrText = ai.questionText,
                    aiHint = ai.hint,
                    aiExplanation = ai.explanation
                )
                val updatedItem = updatedList.find { it.id == item.id }
                _uiState.update {
                    it.copy(
                        questions = updatedList,
                        isAiLoading = false,
                        statusMessage = "已更新 AI 讀題與詳解"
                    )
                }
                if (updatedItem != null) onUpdated(updatedItem)
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isAiLoading = false,
                        statusMessage = err.message ?: "AI 解析失敗，請稍後再試"
                    )
                }
            }
        }
    }

    fun saveDraftQuestion() {
        val state = _uiState.value
        val clean = state.erasedBitmap ?: return
        val orig = state.warpedBitmap ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isProcessing = true, statusMessage = "儲存錯題中…") }
            repository.addQuestion(
                subject = state.draftSubject,
                title = state.draftTitle,
                ocrText = state.draftOcrText,
                noteText = state.draftNote,
                aiHint = state.draftAiHint,
                aiExplanation = state.draftAiExplanation,
                cleanBitmap = clean,
                originalBitmap = orig
            )
            val all = repository.loadAll()
            _uiState.update {
                it.copy(
                    questions = all,
                    activeTab = 0,
                    rawBitmap = null,
                    warpedBitmap = null,
                    erasedBitmap = null,
                    draftTitle = "",
                    draftOcrText = "",
                    draftNote = "",
                    draftAiHint = "",
                    draftAiExplanation = "",
                    isProcessing = false,
                    statusMessage = "已收錄至錯題本"
                )
            }
        }
    }

    fun submitReview(id: String, rating: ReviewRating) {
        viewModelScope.launch {
            val updated = repository.applyReview(id, rating)
            _uiState.update { it.copy(questions = updated) }
        }
    }

    fun deleteQuestion(id: String) {
        viewModelScope.launch {
            val updated = repository.deleteQuestion(id)
            _uiState.update { it.copy(questions = updated) }
        }
    }
}
