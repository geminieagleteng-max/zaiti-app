package com.zaiti.review.ui

import android.graphics.Bitmap
import android.graphics.PointF
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.CheckCircleOutline
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.RotateRight
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.zaiti.review.image.InkEraseOptions
import com.zaiti.review.model.QuestionItem
import com.zaiti.review.model.ReviewRating
import com.zaiti.review.model.Subject
import com.zaiti.review.ui.theme.ZaitiColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.hypot
import kotlin.math.max

@Composable
fun ZaitiScreen(viewModel: ZaitiViewModel) {
    val state by viewModel.uiState.collectAsState()
    var showSplash by remember { mutableStateOf(true) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var detailItem by remember { mutableStateOf<QuestionItem?>(null) }
    var zoomedImage by remember { mutableStateOf<Any?>(null) }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = pendingCameraUri
        if (success && uri != null) {
            viewModel.loadImageFromUri(uri)
        }
    }

    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            viewModel.loadImageFromUri(uri)
        }
    }

    Scaffold(
        containerColor = ZaitiColors.PaperBg
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(innerPadding)
                .padding(horizontal = 20.dp)
        ) {
            Spacer(modifier = Modifier.height(8.dp))
            ZaitiHeader(dueCount = state.dueQuestions.size)
            Spacer(modifier = Modifier.height(10.dp))

            ZaitiTabSwitcher(
                selectedTab = state.activeTab,
                totalCount = state.questions.size,
                dueCount = state.dueQuestions.size,
                onSelect = viewModel::selectTab
            )

            state.statusMessage?.let { msg ->
                Spacer(modifier = Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(ZaitiColors.MujiRedSoft, RoundedCornerShape(3.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Text(text = msg, color = ZaitiColors.MujiRed, fontSize = 12.sp)
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            when (state.activeTab) {
                0 -> LibraryTab(
                    questions = state.filteredQuestions,
                    subjectFilter = state.subjectFilter,
                    searchQuery = state.searchQuery,
                    onSubjectChange = viewModel::setSubjectFilter,
                    onSearchChange = viewModel::setSearchQuery,
                    onOpenDetail = { detailItem = it },
                    onGoScan = { viewModel.selectTab(1) }
                )
                1 -> ScanWorkbenchTab(
                    state = state,
                    onLaunchCamera = {
                        val uri = viewModel.createCameraUri()
                        pendingCameraUri = uri
                        cameraLauncher.launch(uri)
                    },
                    onLaunchGallery = { galleryLauncher.launch("image/*") },
                    onUpdateCorner = viewModel::updateCorner,
                    onRotateRaw = viewModel::rotateRawBitmap,
                    onRotateResult = viewModel::rotateResultBitmap,
                    onApplyCropAndErase = viewModel::applyCropAndErase,
                    onResetToCrop = viewModel::resetToCrop,
                    onClearDraft = viewModel::clearDraft,
                    onUpdateEraseOptions = viewModel::updateEraseOptions,
                    onTitleChange = viewModel::updateDraftTitle,
                    onSubjectChange = viewModel::updateDraftSubject,
                    onNoteChange = viewModel::updateDraftNote,
                    onZoomBitmap = { zoomedImage = it },
                    onSave = viewModel::saveDraftQuestion
                )
                else -> ReviewTab(
                    dueQuestions = state.dueQuestions,
                    allQuestions = state.questions,
                    practiceAll = state.practiceAllInReview,
                    onTogglePracticeAll = viewModel::setPracticeAllInReview,
                    onSubmitReview = viewModel::submitReview,
                    onZoomFile = { zoomedImage = it },
                    onGoScan = { viewModel.selectTab(1) }
                )
            }
        }
    }

    detailItem?.let { item ->
        QuestionDetailDialog(
            item = item,
            onZoomFile = { zoomedImage = it },
            onDelete = {
                viewModel.deleteQuestion(item.id)
                detailItem = null
            },
            onDismiss = { detailItem = null }
        )
    }

    zoomedImage?.let { source ->
        ZoomableImageDialog(
            imageSource = source,
            onDismiss = { zoomedImage = null }
        )
    }

    AnimatedVisibility(
        visible = showSplash,
        exit = fadeOut(animationSpec = tween(380))
    ) {
        ZaitiSplashOverlay(onFinished = { showSplash = false })
    }
}

@Composable
private fun ZaitiSplashOverlay(onFinished: () -> Unit) {
    val borderProgress = remember { Animatable(0f) }
    val contentAlpha = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        borderProgress.animateTo(1f, tween(480, easing = FastOutSlowInEasing))
        contentAlpha.animateTo(1f, tween(340))
        delay(550)
        onFinished()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ZaitiColors.PaperBg),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(modifier = Modifier.size(72.dp), contentAlignment = Alignment.Center) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val r = 12.dp.toPx()
                    drawRoundRect(
                        color = ZaitiColors.MujiRed.copy(alpha = borderProgress.value),
                        cornerRadius = CornerRadius(r, r),
                        style = Stroke(width = 2.5.dp.toPx())
                    )
                }
                Text(
                    text = "再",
                    color = ZaitiColors.MujiRed,
                    fontSize = 30.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.alpha(contentAlpha.value)
                )
            }
            Spacer(modifier = Modifier.height(18.dp))
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.alpha(contentAlpha.value)
            ) {
                Text(
                    text = "再題",
                    color = ZaitiColors.InkPrimary,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 4.sp
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "ZAITI  ·  擦掉答案，再寫一次",
                    color = ZaitiColors.InkMuted,
                    fontSize = 11.sp,
                    letterSpacing = 1.4.sp
                )
            }
        }
    }
}

@Composable
private fun ZaitiHeader(dueCount: Int) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .border(1.5.dp, ZaitiColors.MujiRed, RoundedCornerShape(6.dp))
                    .background(ZaitiColors.PaperBg, RoundedCornerShape(6.dp)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "再",
                    color = ZaitiColors.MujiRed,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = "再題",
                color = ZaitiColors.InkPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 1.sp
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "ZAITI",
                color = ZaitiColors.InkMuted,
                fontSize = 10.sp,
                letterSpacing = 1.5.sp
            )
        }
        Box(
            modifier = Modifier
                .background(
                    if (dueCount > 0) ZaitiColors.MujiRedSoft else ZaitiColors.SoftSurface,
                    RoundedCornerShape(3.dp)
                )
                .padding(horizontal = 8.dp, vertical = 4.dp)
        ) {
            Text(
                text = if (dueCount > 0) "今日待複習 $dueCount 題" else "今日已清空",
                color = if (dueCount > 0) ZaitiColors.MujiRed else ZaitiColors.InkSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
private fun ZaitiTabSwitcher(
    selectedTab: Int,
    totalCount: Int,
    dueCount: Int,
    onSelect: (Int) -> Unit
) {
    val tabs = listOf(
        "錯題本 ($totalCount)",
        "拍題擦字",
        if (dueCount > 0) "複習 ($dueCount)" else "複習"
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, ZaitiColors.Hairline, RoundedCornerShape(2.dp))
            .background(ZaitiColors.CardBg, RoundedCornerShape(2.dp))
    ) {
        tabs.forEachIndexed { idx, label ->
            val selected = selectedTab == idx
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp)
                    .background(if (selected) ZaitiColors.PaperBg else ZaitiColors.CardBg)
                    .clickable { onSelect(idx) },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    color = if (selected) ZaitiColors.MujiRed else ZaitiColors.InkSecondary,
                    fontSize = 12.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                )
                if (selected) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .height(2.dp)
                            .background(ZaitiColors.MujiRed)
                    )
                }
            }
            if (idx < tabs.lastIndex) {
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(40.dp)
                        .background(ZaitiColors.Hairline)
                )
            }
        }
    }
}

@Composable
private fun LibraryTab(
    questions: List<QuestionItem>,
    subjectFilter: Subject?,
    searchQuery: String,
    onSubjectChange: (Subject?) -> Unit,
    onSearchChange: (String) -> Unit,
    onOpenDetail: (QuestionItem) -> Unit,
    onGoScan: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchChange,
            placeholder = { Text("搜尋題目關鍵字或筆記…", fontSize = 13.sp) },
            leadingIcon = {
                Icon(Icons.Outlined.Search, contentDescription = null, tint = ZaitiColors.InkMuted)
            },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FilterChip(
                selected = subjectFilter == null,
                onClick = { onSubjectChange(null) },
                label = { Text("全部", fontSize = 11.sp) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = ZaitiColors.MujiRedSoft,
                    selectedLabelColor = ZaitiColors.MujiRed
                )
            )
            Subject.entries.forEach { subj ->
                FilterChip(
                    selected = subjectFilter == subj,
                    onClick = { onSubjectChange(if (subjectFilter == subj) null else subj) },
                    label = { Text(subj.label, fontSize = 11.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = ZaitiColors.MujiRedSoft,
                        selectedLabelColor = ZaitiColors.MujiRed
                    )
                )
            }
        }
        Spacer(modifier = Modifier.height(8.dp))

        if (questions.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("還沒有收錄錯題", color = ZaitiColors.InkSecondary, fontSize = 15.sp)
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        "拍一張考卷，把紅字藍字擦掉後存進來吧",
                        color = ZaitiColors.InkMuted,
                        fontSize = 12.sp
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Button(
                        onClick = onGoScan,
                        colors = ButtonDefaults.buttonColors(containerColor = ZaitiColors.MujiRed),
                        shape = RoundedCornerShape(3.dp)
                    ) {
                        Text("去拍第一題", color = Color.White, fontSize = 13.sp)
                    }
                }
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                items(questions, key = { it.id }) { item ->
                    QuestionRowCard(item = item, onClick = { onOpenDetail(item) })
                }
            }
        }
    }
}

@Composable
private fun QuestionRowCard(item: QuestionItem, onClick: () -> Unit) {
    val isDue = item.isDueForReview()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(ZaitiColors.CardBg, RoundedCornerShape(4.dp))
            .border(1.dp, ZaitiColors.Hairline, RoundedCornerShape(4.dp))
            .clickable { onClick() }
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AsyncImage(
            model = File(item.cleanImagePath),
            contentDescription = item.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(64.dp)
                .clip(RoundedCornerShape(3.dp))
                .border(1.dp, ZaitiColors.Hairline, RoundedCornerShape(3.dp))
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .background(ZaitiColors.MujiRedSoft, RoundedCornerShape(2.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = item.subject.label,
                        color = ZaitiColors.MujiRed,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
                Text(
                    text = if (isDue) "待複習" else "${item.intervalDays} 天週期",
                    color = if (isDue) ZaitiColors.MujiRed else ZaitiColors.InkMuted,
                    fontSize = 10.sp
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = item.title,
                color = ZaitiColors.InkPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (item.noteText.isNotBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = item.noteText,
                    color = ZaitiColors.InkSecondary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun ScanWorkbenchTab(
    state: ZaitiUiState,
    onLaunchCamera: () -> Unit,
    onLaunchGallery: () -> Unit,
    onUpdateCorner: (Int, PointF) -> Unit,
    onRotateRaw: () -> Unit,
    onRotateResult: () -> Unit,
    onApplyCropAndErase: () -> Unit,
    onResetToCrop: () -> Unit,
    onClearDraft: () -> Unit,
    onUpdateEraseOptions: (InkEraseOptions) -> Unit,
    onTitleChange: (String) -> Unit,
    onSubjectChange: (Subject) -> Unit,
    onNoteChange: (String) -> Unit,
    onZoomBitmap: (Bitmap) -> Unit,
    onSave: () -> Unit
) {
    if (state.rawBitmap == null) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "把寫過的考卷變回乾淨空白題",
                color = ZaitiColors.InkPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "支援四點拉直、紅藍筆跡擦除與離線文字辨識",
                color = ZaitiColors.InkMuted,
                fontSize = 12.sp
            )
            Spacer(modifier = Modifier.height(24.dp))
            Button(
                onClick = onLaunchCamera,
                colors = ButtonDefaults.buttonColors(containerColor = ZaitiColors.MujiRed),
                shape = RoundedCornerShape(4.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Icon(Icons.Outlined.CameraAlt, contentDescription = null, tint = Color.White)
                Spacer(modifier = Modifier.width(8.dp))
                Text("拍照掃描考卷", color = Color.White, fontSize = 14.sp)
            }
            Spacer(modifier = Modifier.height(12.dp))
            OutlinedButton(
                onClick = onLaunchGallery,
                shape = RoundedCornerShape(4.dp),
                border = BorderStroke(1.dp, ZaitiColors.Hairline),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Icon(Icons.Outlined.PhotoLibrary, contentDescription = null, tint = ZaitiColors.InkPrimary)
                Spacer(modifier = Modifier.width(8.dp))
                Text("從相簿選擇照片", color = ZaitiColors.InkPrimary, fontSize = 14.sp)
            }
        }
        return
    }

    if (state.erasedBitmap == null) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "拖曳四個紅點框選題目（先轉正文字再裁切）",
                    color = ZaitiColors.InkSecondary,
                    fontSize = 12.sp,
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    onClick = onRotateRaw,
                    enabled = !state.isProcessing
                ) {
                    Icon(
                        Icons.Outlined.RotateRight,
                        contentDescription = "旋轉 90°",
                        tint = ZaitiColors.MujiRed,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("旋轉 90°", color = ZaitiColors.MujiRed, fontSize = 12.sp)
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(Color(0xFF1F1F1F), RoundedCornerShape(4.dp)),
                contentAlignment = Alignment.Center
            ) {
                PerspectiveCropCanvas(
                    bitmap = state.rawBitmap,
                    corners = state.corners,
                    onUpdateCorner = onUpdateCorner
                )
                if (state.isProcessing) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.45f)),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = Color.White)
                    }
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onClearDraft,
                    shape = RoundedCornerShape(4.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("重選照片", color = ZaitiColors.InkSecondary)
                }
                Button(
                    onClick = onApplyCropAndErase,
                    enabled = !state.isProcessing,
                    colors = ButtonDefaults.buttonColors(containerColor = ZaitiColors.MujiRed),
                    shape = RoundedCornerShape(4.dp),
                    modifier = Modifier.weight(2f)
                ) {
                    Text("拉直並擦除筆跡", color = Color.White)
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
        }
        return
    }

    // Preview erased result + tweak sliders + save
    var showOriginalCompare by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        val displayBmp = if (showOriginalCompare) state.warpedBitmap!! else state.erasedBitmap
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(240.dp)
                .background(ZaitiColors.CardBg, RoundedCornerShape(4.dp))
                .border(1.dp, ZaitiColors.Hairline, RoundedCornerShape(4.dp)),
            contentAlignment = Alignment.Center
        ) {
            Image(
                bitmap = displayBmp.asImageBitmap(),
                contentDescription = "預覽",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .clickable { onZoomBitmap(displayBmp) }
                    .padding(6.dp)
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(8.dp)
                    .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(3.dp))
                    .clickable { onZoomBitmap(displayBmp) }
                    .padding(horizontal = 6.dp, vertical = 3.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Outlined.ZoomIn,
                        contentDescription = "放大",
                        tint = Color.White,
                        modifier = Modifier.size(13.dp)
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    Text("點擊放大", color = Color.White, fontSize = 10.sp)
                }
            }
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
                    .background(
                        if (showOriginalCompare) ZaitiColors.InkPrimary else ZaitiColors.MujiRed,
                        RoundedCornerShape(3.dp)
                    )
                    .clickable { showOriginalCompare = !showOriginalCompare }
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text(
                    text = if (showOriginalCompare) "目前：原圖（點此看去字）" else "目前：已擦除（點此看原圖）",
                    color = Color.White,
                    fontSize = 10.sp
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(
                selected = state.eraseOptions.eraseRed,
                onClick = {
                    onUpdateEraseOptions(state.eraseOptions.copy(eraseRed = !state.eraseOptions.eraseRed))
                },
                label = { Text("擦除紅筆", fontSize = 12.sp) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = ZaitiColors.MujiRedSoft,
                    selectedLabelColor = ZaitiColors.MujiRed
                )
            )
            FilterChip(
                selected = state.eraseOptions.eraseBlue,
                onClick = {
                    onUpdateEraseOptions(state.eraseOptions.copy(eraseBlue = !state.eraseOptions.eraseBlue))
                },
                label = { Text("擦除藍筆", fontSize = 12.sp) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = ZaitiColors.MujiRedSoft,
                    selectedLabelColor = ZaitiColors.MujiRed
                )
            )
            TextButton(
                onClick = onRotateResult,
                enabled = !state.isProcessing
            ) {
                Icon(
                    Icons.Outlined.RotateRight,
                    contentDescription = "旋轉",
                    tint = ZaitiColors.MujiRed,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(modifier = Modifier.width(3.dp))
                Text("轉正", color = ZaitiColors.MujiRed, fontSize = 12.sp)
            }
            TextButton(onClick = onResetToCrop) {
                Text("重新框選", color = ZaitiColors.InkSecondary, fontSize = 12.sp)
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(ZaitiColors.CardBg, RoundedCornerShape(4.dp))
                .border(1.dp, ZaitiColors.Hairline, RoundedCornerShape(4.dp))
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Text(
                "鉛筆／淺字淡化強度 (${(state.eraseOptions.pencilCleanup * 100).toInt()}%)",
                color = ZaitiColors.InkSecondary,
                fontSize = 11.sp
            )
            Slider(
                value = state.eraseOptions.pencilCleanup,
                onValueChange = {
                    onUpdateEraseOptions(state.eraseOptions.copy(pencilCleanup = it))
                },
                colors = SliderDefaults.colors(
                    thumbColor = ZaitiColors.MujiRed,
                    activeTrackColor = ZaitiColors.MujiRed
                )
            )
            Text(
                "印刷黑字銳利度 (${(state.eraseOptions.contrastBoost * 100).toInt()}%)",
                color = ZaitiColors.InkSecondary,
                fontSize = 11.sp
            )
            Slider(
                value = state.eraseOptions.contrastBoost,
                onValueChange = {
                    onUpdateEraseOptions(state.eraseOptions.copy(contrastBoost = it))
                },
                colors = SliderDefaults.colors(
                    thumbColor = ZaitiColors.MujiRed,
                    activeTrackColor = ZaitiColors.MujiRed
                )
            )
        }

        OutlinedTextField(
            value = state.draftTitle,
            onValueChange = onTitleChange,
            label = { Text("題目標題（OCR 自動帶入）") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Subject.entries.forEach { subj ->
                FilterChip(
                    selected = state.draftSubject == subj,
                    onClick = { onSubjectChange(subj) },
                    label = { Text(subj.label, fontSize = 11.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = ZaitiColors.MujiRedSoft,
                        selectedLabelColor = ZaitiColors.MujiRed
                    )
                )
            }
        }

        OutlinedTextField(
            value = state.draftNote,
            onValueChange = onNoteChange,
            label = { Text("訂正筆記／解題提醒（選填）") },
            minLines = 2,
            maxLines = 4,
            modifier = Modifier.fillMaxWidth()
        )

        Button(
            onClick = onSave,
            enabled = !state.isProcessing,
            colors = ButtonDefaults.buttonColors(containerColor = ZaitiColors.MujiRed),
            shape = RoundedCornerShape(4.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
        ) {
            Text("存入錯題本", color = Color.White, fontSize = 14.sp)
        }
        Spacer(modifier = Modifier.height(16.dp))
    }
}

@Composable
private fun PerspectiveCropCanvas(
    bitmap: Bitmap,
    corners: List<PointF>,
    onUpdateCorner: (Int, PointF) -> Unit
) {
    val ratio = bitmap.width.toFloat() / max(1, bitmap.height).toFloat()
    var draggingIndex by remember { mutableStateOf(-1) }
    val currentCorners by rememberUpdatedState(corners)
    val currentOnUpdate by rememberUpdatedState(onUpdateCorner)
    val density = LocalDensity.current
    val hitRadiusPx = with(density) { 56.dp.toPx() }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(ratio.coerceIn(0.45f, 1.8f))
    ) {
        val wPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val hPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)

        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = Modifier.fillMaxSize()
        )

        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(wPx, hPx) {
                    var activeIdx = -1
                    detectDragGestures(
                        onDragStart = { offset ->
                            var bestIdx = -1
                            var bestDist = Float.MAX_VALUE
                            currentCorners.forEachIndexed { idx, pt ->
                                val dx = pt.x * wPx - offset.x
                                val dy = pt.y * hPx - offset.y
                                val dist = hypot(dx, dy)
                                if (dist < hitRadiusPx && dist < bestDist) {
                                    bestDist = dist
                                    bestIdx = idx
                                }
                            }
                            activeIdx = bestIdx
                            draggingIndex = bestIdx
                        },
                        onDragEnd = {
                            activeIdx = -1
                            draggingIndex = -1
                        },
                        onDragCancel = {
                            activeIdx = -1
                            draggingIndex = -1
                        },
                        onDrag = { change, _ ->
                            change.consume()
                            val idx = activeIdx
                            if (idx in currentCorners.indices) {
                                currentOnUpdate(
                                    idx,
                                    PointF(
                                        change.position.x / wPx,
                                        change.position.y / hPx
                                    )
                                )
                            }
                        }
                    )
                }
        ) {
            val pts = corners.map { Offset(it.x * size.width, it.y * size.height) }
            val quadPath = Path().apply {
                moveTo(pts[0].x, pts[0].y)
                lineTo(pts[1].x, pts[1].y)
                lineTo(pts[2].x, pts[2].y)
                lineTo(pts[3].x, pts[3].y)
                close()
            }
            drawPath(
                path = quadPath,
                color = ZaitiColors.MujiRed.copy(alpha = 0.14f)
            )
            drawPath(
                path = quadPath,
                color = ZaitiColors.MujiRed,
                style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
            pts.forEachIndexed { idx, p ->
                val isDragging = idx == draggingIndex
                if (isDragging) {
                    drawCircle(
                        color = ZaitiColors.MujiRed.copy(alpha = 0.25f),
                        radius = 22.dp.toPx(),
                        center = p
                    )
                }
                drawCircle(
                    color = Color.White,
                    radius = if (isDragging) 13.dp.toPx() else 11.dp.toPx(),
                    center = p
                )
                drawCircle(
                    color = ZaitiColors.MujiRed,
                    radius = if (isDragging) 9.dp.toPx() else 7.5.dp.toPx(),
                    center = p
                )
            }
        }
    }
}

@Composable
private fun ReviewTab(
    dueQuestions: List<QuestionItem>,
    allQuestions: List<QuestionItem>,
    practiceAll: Boolean,
    onTogglePracticeAll: (Boolean) -> Unit,
    onSubmitReview: (String, ReviewRating) -> Unit,
    onZoomFile: (File) -> Unit,
    onGoScan: () -> Unit
) {
    val activeList = if (practiceAll) allQuestions else dueQuestions
    var showAnswer by remember { mutableStateOf(false) }

    if (allQuestions.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("錯題本還是空的", color = ZaitiColors.InkSecondary, fontSize = 15.sp)
                Spacer(modifier = Modifier.height(12.dp))
                Button(
                    onClick = onGoScan,
                    colors = ButtonDefaults.buttonColors(containerColor = ZaitiColors.MujiRed),
                    shape = RoundedCornerShape(3.dp)
                ) {
                    Text("先去拍一題", color = Color.White)
                }
            }
        }
        return
    }

    if (activeList.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    imageVector = Icons.Outlined.CheckCircleOutline,
                    contentDescription = null,
                    tint = ZaitiColors.MujiRed,
                    modifier = Modifier.size(48.dp)
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text("今日複習全部完成！", color = ZaitiColors.InkPrimary, fontSize = 17.sp, fontWeight = FontWeight.Medium)
                Spacer(modifier = Modifier.height(6.dp))
                Text("記憶曲線會自動在適當的日子提醒你再寫一次", color = ZaitiColors.InkMuted, fontSize = 12.sp)
                Spacer(modifier = Modifier.height(16.dp))
                OutlinedButton(
                    onClick = { onTogglePracticeAll(true) },
                    shape = RoundedCornerShape(3.dp),
                    border = BorderStroke(1.dp, ZaitiColors.MujiRed)
                ) {
                    Text("提前練習全部題目 (${allQuestions.size})", color = ZaitiColors.MujiRed, fontSize = 13.sp)
                }
            }
        }
        return
    }

    val current = activeList.first()
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .background(ZaitiColors.MujiRedSoft, RoundedCornerShape(2.dp))
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(current.subject.label, color = ZaitiColors.MujiRed, fontSize = 11.sp)
                }
                Text(
                    text = "剩餘 ${activeList.size} 題",
                    color = ZaitiColors.InkMuted,
                    fontSize = 12.sp
                )
            }
            if (practiceAll) {
                TextButton(onClick = { onTogglePracticeAll(false) }) {
                    Text("回到今日到期", color = ZaitiColors.InkSecondary, fontSize = 11.sp)
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(ZaitiColors.CardBg, RoundedCornerShape(4.dp))
                .border(1.dp, ZaitiColors.Hairline, RoundedCornerShape(4.dp))
                .padding(12.dp)
        ) {
            Text(
                text = if (showAnswer) "原圖手寫解答與筆記" else "空白題目 — 先自己重算一次",
                color = if (showAnswer) ZaitiColors.MujiRed else ZaitiColors.InkSecondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
            Spacer(modifier = Modifier.height(8.dp))
            val displayFile = File(if (showAnswer) current.originalImagePath else current.cleanImagePath)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clickable { onZoomFile(displayFile) }
            ) {
                AsyncImage(
                    model = displayFile,
                    contentDescription = current.title,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(3.dp))
                        .padding(horizontal = 6.dp, vertical = 3.dp)
                ) {
                    Text("點擊放大", color = Color.White, fontSize = 10.sp)
                }
            }
            if (showAnswer && current.noteText.isNotBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(ZaitiColors.PaperBg, RoundedCornerShape(3.dp))
                        .padding(10.dp)
                ) {
                    Text(
                        text = "筆記：${current.noteText}",
                        color = ZaitiColors.InkPrimary,
                        fontSize = 12.sp
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedButton(
                onClick = { showAnswer = !showAnswer },
                shape = RoundedCornerShape(3.dp),
                border = BorderStroke(1.dp, ZaitiColors.Hairline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = if (showAnswer) "翻回空白題目" else "翻面看原圖解答與筆記",
                    color = ZaitiColors.InkPrimary,
                    fontSize = 13.sp
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ReviewRating.entries.forEach { rating ->
                val isRemembered = rating == ReviewRating.REMEMBERED
                Button(
                    onClick = {
                        showAnswer = false
                        onSubmitReview(current.id, rating)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isRemembered) ZaitiColors.MujiRed else ZaitiColors.CardBg
                    ),
                    border = if (isRemembered) null else BorderStroke(1.dp, ZaitiColors.Hairline),
                    shape = RoundedCornerShape(3.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = rating.label,
                        color = if (isRemembered) Color.White else ZaitiColors.InkPrimary,
                        fontSize = 13.sp
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
    }
}

@Composable
private fun QuestionDetailDialog(
    item: QuestionItem,
    onZoomFile: (File) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    var showOriginal by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ZaitiColors.CardBg,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${item.subject.label} · ${item.title}",
                    color = ZaitiColors.InkPrimary,
                    fontSize = 15.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onDelete) {
                    Icon(
                        Icons.Outlined.DeleteOutline,
                        contentDescription = "刪除",
                        tint = ZaitiColors.InkMuted
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val detailFile = File(if (showOriginal) item.originalImagePath else item.cleanImagePath)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp)
                        .background(ZaitiColors.PaperBg, RoundedCornerShape(3.dp))
                        .clickable { onZoomFile(detailFile) }
                ) {
                    AsyncImage(
                        model = detailFile,
                        contentDescription = item.title,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(6.dp)
                            .background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(3.dp))
                            .padding(horizontal = 6.dp, vertical = 3.dp)
                    ) {
                        Text("點擊放大", color = Color.White, fontSize = 10.sp)
                    }
                }
                OutlinedButton(
                    onClick = { showOriginal = !showOriginal },
                    shape = RoundedCornerShape(3.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = if (showOriginal) "顯示：空白還原題" else "顯示：原圖手寫批改",
                        color = ZaitiColors.MujiRed,
                        fontSize = 12.sp
                    )
                }
                if (item.noteText.isNotBlank()) {
                    Text("筆記：${item.noteText}", color = ZaitiColors.InkPrimary, fontSize = 12.sp)
                }
                if (item.ocrText.isNotBlank()) {
                    Text("OCR 辨識文字：\n${item.ocrText}", color = ZaitiColors.InkSecondary, fontSize = 11.sp)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("關閉", color = ZaitiColors.MujiRed)
            }
        }
    )
}

@Composable
private fun ZoomableImageDialog(
    imageSource: Any,
    onDismiss: () -> Unit
) {
    var scale by remember { mutableStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.94f))
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        val newScale = (scale * zoom).coerceIn(1f, 5f)
                        scale = newScale
                        offset = if (newScale > 1f) {
                            Offset(offset.x + pan.x, offset.y + pan.y)
                        } else {
                            Offset.Zero
                        }
                    }
                }
        ) {
            val imageModifier = Modifier
                .fillMaxSize()
                .graphicsLayer(
                    scaleX = scale,
                    scaleY = scale,
                    translationX = offset.x,
                    translationY = offset.y
                )

            when (imageSource) {
                is Bitmap -> Image(
                    bitmap = imageSource.asImageBitmap(),
                    contentDescription = "放大檢視",
                    contentScale = ContentScale.Fit,
                    modifier = imageModifier
                )
                is File -> AsyncImage(
                    model = imageSource,
                    contentDescription = "放大檢視",
                    contentScale = ContentScale.Fit,
                    modifier = imageModifier
                )
            }

            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (scale > 1.05f) {
                    TextButton(
                        onClick = {
                            scale = 1f
                            offset = Offset.Zero
                        }
                    ) {
                        Text("重設縮放", color = Color.White, fontSize = 13.sp)
                    }
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .background(Color.White.copy(alpha = 0.16f), CircleShape)
                ) {
                    Icon(
                        Icons.Outlined.Close,
                        contentDescription = "關閉",
                        tint = Color.White
                    )
                }
            }

            Text(
                text = "雙指縮放與拖曳檢視（${String.format("%.1f", scale)}x）",
                color = Color.White.copy(alpha = 0.72f),
                fontSize = 11.sp,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 20.dp)
            )
        }
    }
}
