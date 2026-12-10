package com.zaiti.review.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.PointF
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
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
    val draftTitle: String = "",
    val draftSubject: Subject = Subject.OTHER,
    val draftOcrText: String = "",
    val draftNote: String = "",
    val statusMessage: String? = null
) {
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
    private val _uiState = MutableStateFlow(ZaitiUiState())
    val uiState: StateFlow<ZaitiUiState> = _uiState.asStateFlow()
    private var eraseJob: Job? = null

    init {
        loadQuestions()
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
