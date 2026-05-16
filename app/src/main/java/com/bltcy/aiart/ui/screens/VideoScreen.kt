package com.bltcy.aiart.ui.screens

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ElectricBolt
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.bltcy.aiart.data.VideoDao
import com.bltcy.aiart.data.VideoHistoryEntity
import com.bltcy.aiart.data.VideoRepository
import com.bltcy.aiart.data.VideoSaver
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject

// ========== ViewModel ==========

enum class VideoMode(val label: String) {
    TEXT_TO_VIDEO("文生视频"),
    IMAGE_TO_VIDEO("图生视频")
}

/** 屏幕方向 */
enum class Orientation(val label: String) {
    LANDSCAPE("横屏"),
    PORTRAIT("竖屏")
}

/** 分辨率级别 */
enum class Resolution(val label: String, val landscape: String, val portrait: String) {
    RES_480P("480P", "832x480", "480x832"),
    RES_720P("720P", "1280x720", "720x1280"),
    RES_1080P("1080P", "1920x1080", "1080x1920")
}

/** 支持的视频时长(秒) */
val SUPPORTED_DURATIONS = listOf(5, 8, 10, 15, 25)

/** 参考图片最大文件大小 (5MB) */
const val MAX_IMAGE_SIZE_BYTES = 5L * 1024 * 1024

/** 参考图片最大数量 */
const val MAX_REFERENCE_IMAGES = 8

@HiltViewModel
class VideoViewModel @Inject constructor(
    private val repository: VideoRepository,
    private val videoDao: VideoDao,
    private val videoSaver: VideoSaver,
    @dagger.hilt.android.qualifiers.ApplicationContext private val appContext: android.content.Context
) : ViewModel() {
    /** 正在保存的视频 taskId */
    var savingTaskId by mutableStateOf<String?>(null)
        private set
    var prompt by mutableStateOf("")
    var mode by mutableStateOf(VideoMode.TEXT_TO_VIDEO)
    var duration by mutableStateOf(5)
    var orientation by mutableStateOf(Orientation.LANDSCAPE)
    var resolution by mutableStateOf(Resolution.RES_720P)

    /** 首帧图片 (单张) */
    var firstFrameImage by mutableStateOf<Uri?>(null)
    var firstFrameError by mutableStateOf<String?>(null)

    /** 尾帧图片 (单张) */
    var lastFrameImage by mutableStateOf<Uri?>(null)
    var lastFrameError by mutableStateOf<String?>(null)

    /** 参考图片 (多张, 最多8张) */
    var referenceImages = mutableStateListOf<Uri>()
    var referenceImageError by mutableStateOf<String?>(null)

    var isGenerating by mutableStateOf(false)
    var lastTaskId by mutableStateOf<String?>(null)
    var lastTaskStatus by mutableStateOf<String?>(null) // PENDING, SUCCESS, FAILED
    var errorMessage by mutableStateOf<String?>(null)

    /** 根据 orientation + resolution 计算实际 size */
    val size: String
        get() = if (orientation == Orientation.LANDSCAPE) resolution.landscape else resolution.portrait

    /** 根据 orientation 计算 aspectRatio */
    val aspectRatio: String
        get() = if (orientation == Orientation.LANDSCAPE) "16:9" else "9:16"

    fun onModeChanged(newMode: VideoMode) {
        mode = newMode
        if (newMode == VideoMode.TEXT_TO_VIDEO) {
            firstFrameImage = null
            firstFrameError = null
            lastFrameImage = null
            lastFrameError = null
            referenceImages.clear()
            referenceImageError = null
        }
    }

    /** 选择单张图片并校验大小 (不超过5MB) */
    private fun validateAndSetImage(
        uri: Uri?,
        context: android.content.Context,
        errorLabel: String,
        onError: (String?) -> Unit,
        onSuccess: (Uri?) -> Unit
    ) {
        onError(null)
        if (uri == null) {
            onSuccess(null)
            return
        }
        val fileSize = try {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize } ?: 0
        } catch (_: Exception) { 0 }
        if (fileSize > MAX_IMAGE_SIZE_BYTES) {
            onError("${errorLabel}超过5MB限制")
            onSuccess(null)
        } else {
            onSuccess(uri)
        }
    }

    fun onFirstFrameSelected(uri: Uri?, context: android.content.Context) {
        validateAndSetImage(uri, context, "首帧图片",
            onError = { firstFrameError = it },
            onSuccess = { firstFrameImage = it }
        )
    }

    fun onLastFrameSelected(uri: Uri?, context: android.content.Context) {
        validateAndSetImage(uri, context, "尾帧图片",
            onError = { lastFrameError = it },
            onSuccess = { lastFrameImage = it }
        )
    }

    fun onReferenceImagesSelected(uris: List<Uri>, context: android.content.Context) {
        referenceImageError = null
        val remaining = MAX_REFERENCE_IMAGES - referenceImages.size
        if (remaining <= 0) {
            referenceImageError = "最多只能选择${MAX_REFERENCE_IMAGES}张参考图片"
            return
        }
        val toAdd = uris.take(remaining)
        for (uri in toAdd) {
            val fileSize = try {
                context.contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize } ?: 0
            } catch (_: Exception) { 0 }
            if (fileSize > MAX_IMAGE_SIZE_BYTES) {
                referenceImageError = "部分图片超过5MB限制，已跳过"
                continue
            }
            referenceImages.add(uri)
        }
        if (referenceImages.size >= MAX_REFERENCE_IMAGES && uris.size > remaining) {
            referenceImageError = "最多只能选择${MAX_REFERENCE_IMAGES}张参考图片"
        }
    }

    fun removeReferenceImage(index: Int) {
        if (index in referenceImages.indices) {
            referenceImages.removeAt(index)
            referenceImageError = null
        }
    }

    val videoHistory = videoDao.getAllVideos()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun deleteVideo(video: VideoHistoryEntity) {
        viewModelScope.launch {
            videoDao.deleteVideo(video)
        }
    }

    /** 将视频保存/导出到系统相册 */
    fun saveVideoToGallery(video: VideoHistoryEntity) {
        if (video.localUri == null || savingTaskId != null) return
        savingTaskId = video.taskId

        viewModelScope.launch {
            try {
                val uri = video.localUri
                if (uri.startsWith("content://")) {
                    // 已经在 MediaStore 中，提示用户
                    withContext(Dispatchers.Main) {
                        Toast.makeText(appContext, "视频已保存在相册 Movies/AiArt 中", Toast.LENGTH_SHORT).show()
                    }
                } else if (uri.startsWith("http")) {
                    // 远程 URL，需要下载保存
                    val savedUri = videoSaver.saveVideoFromUrl(
                        appContext,
                        uri,
                        "AI_Video_${video.taskId}"
                    )
                    if (savedUri != null) {
                        // 更新数据库中的 localUri 为本地路径
                        videoDao.updateVideoSuccess(video.taskId, savedUri.toString(), video.coverUri)
                        withContext(Dispatchers.Main) {
                            Toast.makeText(appContext, "视频已保存到相册", Toast.LENGTH_SHORT).show()
                        }
                    } else {
                        withContext(Dispatchers.Main) {
                            Toast.makeText(appContext, "保存失败，请重试", Toast.LENGTH_SHORT).show()
                        }
                    }
                } else {
                    withContext(Dispatchers.Main) {
                        Toast.makeText(appContext, "无法识别的视频路径", Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(appContext, "保存失败: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            } finally {
                savingTaskId = null
            }
        }
    }

    fun generate() {
        if (prompt.isBlank()) return
        isGenerating = true
        errorMessage = null
        lastTaskId = null

        viewModelScope.launch {
            val result = repository.generateVideo(
                prompt = prompt,
                duration = duration,
                size = size,
                aspectRatio = aspectRatio,
                firstFrameUri = if (mode == VideoMode.IMAGE_TO_VIDEO) firstFrameImage else null,
                lastFrameUri = if (mode == VideoMode.IMAGE_TO_VIDEO) lastFrameImage else null,
                referenceImageUris = if (mode == VideoMode.IMAGE_TO_VIDEO) referenceImages.toList() else emptyList()
            )
            result.onSuccess { taskId ->
                lastTaskId = taskId
                lastTaskStatus = "PENDING"
                observeTaskStatus(taskId)
            }.onFailure { error ->
                errorMessage = error.localizedMessage ?: "视频生成失败"
            }
            isGenerating = false
        }
    }

    /** 监听任务状态变化，完成后自动更新提示并延时清除 */
    private fun observeTaskStatus(taskId: String) {
        viewModelScope.launch {
            videoDao.observeVideoByTaskId(taskId).collect { entity ->
                if (entity != null) {
                    lastTaskStatus = entity.status
                    if (entity.status == "SUCCESS" || entity.status == "FAILED") {
                        // 完成后 5 秒自动清除提示
                        kotlinx.coroutines.delay(5000)
                        if (lastTaskId == taskId) {
                            lastTaskId = null
                            lastTaskStatus = null
                        }
                        return@collect
                    }
                }
            }
        }
    }
}

// ========== Composable UI ==========

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideoScreen(
    viewModel: VideoViewModel = hiltViewModel()
) {
    val context = LocalContext.current

    // 首帧图片选择器
    val firstFrameLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        viewModel.onFirstFrameSelected(uri, context)
    }

    // 尾帧图片选择器
    val lastFrameLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        viewModel.onLastFrameSelected(uri, context)
    }

    // 参考图片选择器 (多张, 最多8张)
    val refImageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = MAX_REFERENCE_IMAGES)
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            viewModel.onReferenceImagesSelected(uris, context)
        }
    }

    val histories by viewModel.videoHistory.collectAsState()
    val savingTaskId = viewModel.savingTaskId
    var playingVideoUri by remember { mutableStateOf<String?>(null) }
    var playingVideo by remember { mutableStateOf<VideoHistoryEntity?>(null) }

    val accentBrush = Brush.linearGradient(
        colors = listOf(Color(0xFF7C3AED), Color(0xFFDB2777))
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFFF3F0FF), Color(0xFFEDE4F6))
                )
            )
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 37.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // 标题
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Default.Videocam,
                        contentDescription = null,
                        tint = Color(0xFF7C3AED),
                        modifier = Modifier.size(28.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "AI 视频生成",
                        style = TextStyle(
                            brush = accentBrush,
                            fontSize = 24.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    )
                }
            }

            // 模式切换
            item {
                Text(
                    "生成模式",
                    color = Color(0xFF757575),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .background(Color(0xFFF4F5F9), RoundedCornerShape(50))
                        .padding(4.dp)
                ) {
                    VideoMode.entries.forEach { videoMode ->
                        val isSelected = videoMode == viewModel.mode
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(
                                    if (isSelected) accentBrush
                                    else Brush.linearGradient(listOf(Color.Transparent, Color.Transparent))
                                )
                                .clickable { viewModel.onModeChanged(videoMode) }
                                .padding(horizontal = 20.dp, vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = videoMode.label,
                                color = if (isSelected) Color.White else Color(0xFF666666),
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 14.sp
                            )
                        }
                    }
                }
            }

            // 提示词输入
            item {
                Text(
                    "描述提示词",
                    color = Color(0xFF757575),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(8.dp))
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    elevation = CardDefaults.cardElevation(2.dp)
                ) {
                    BasicTextField(
                        value = viewModel.prompt,
                        onValueChange = { viewModel.prompt = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 100.dp)
                            .padding(16.dp),
                        textStyle = TextStyle(fontSize = 15.sp, color = Color(0xFF333333)),
                        decorationBox = { innerTextField ->
                            Box {
                                if (viewModel.prompt.isEmpty()) {
                                    Text(
                                        "描述你想要生成的视频内容...",
                                        color = Color(0xFFBBBBBB),
                                        fontSize = 15.sp
                                    )
                                }
                                innerTextField()
                            }
                        }
                    )
                }
            }

            // 图生视频 - 首帧图片
            if (viewModel.mode == VideoMode.IMAGE_TO_VIDEO) {
                item {
                    Text(
                        "首帧图片",
                        color = Color(0xFF757575),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        "视频的起始画面，不超过5MB",
                        color = Color(0xFFAAAAAA),
                        fontSize = 11.sp
                    )
                    if (viewModel.firstFrameError != null) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(viewModel.firstFrameError!!, color = Color(0xFFCC0000), fontSize = 12.sp)
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    FrameImagePicker(
                        imageUri = viewModel.firstFrameImage,
                        label = "选择首帧图片",
                        onPick = {
                            firstFrameLauncher.launch(
                                androidx.activity.result.PickVisualMediaRequest(
                                    ActivityResultContracts.PickVisualMedia.ImageOnly
                                )
                            )
                        },
                        onRemove = { viewModel.firstFrameImage = null }
                    )
                }
            }

            // 图生视频 - 尾帧图片
            if (viewModel.mode == VideoMode.IMAGE_TO_VIDEO) {
                item {
                    Text(
                        "尾帧图片（可选）",
                        color = Color(0xFF757575),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        "视频的结束画面，AI会从首帧过渡到尾帧，不超过5MB",
                        color = Color(0xFFAAAAAA),
                        fontSize = 11.sp
                    )
                    if (viewModel.lastFrameError != null) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(viewModel.lastFrameError!!, color = Color(0xFFCC0000), fontSize = 12.sp)
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    FrameImagePicker(
                        imageUri = viewModel.lastFrameImage,
                        label = "选择尾帧图片",
                        onPick = {
                            lastFrameLauncher.launch(
                                androidx.activity.result.PickVisualMediaRequest(
                                    ActivityResultContracts.PickVisualMedia.ImageOnly
                                )
                            )
                        },
                        onRemove = { viewModel.lastFrameImage = null }
                    )
                }
            }

            // 图生视频 - 参考图片
            if (viewModel.mode == VideoMode.IMAGE_TO_VIDEO) {
                item {
                    Text(
                        "参考图片（可选）",
                        color = Color(0xFF757575),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        "参考风格/内容的图片，不超过5MB，最多${MAX_REFERENCE_IMAGES}张",
                        color = Color(0xFFAAAAAA),
                        fontSize = 11.sp
                    )
                    if (viewModel.referenceImageError != null) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(viewModel.referenceImageError!!, color = Color(0xFFCC0000), fontSize = 12.sp)
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    ReferenceImageGrid(
                        images = viewModel.referenceImages,
                        onPick = {
                            refImageLauncher.launch(
                                androidx.activity.result.PickVisualMediaRequest(
                                    ActivityResultContracts.PickVisualMedia.ImageOnly
                                )
                            )
                        },
                        onRemove = { index -> viewModel.removeReferenceImage(index) }
                    )
                }
            }

            // 视频时长 (下拉列表)
            item {
                Text(
                    "视频时长",
                    color = Color(0xFF757575),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(8.dp))
                var durationExpanded by remember { mutableStateOf(false) }
                ExposedDropdownMenuBox(
                    expanded = durationExpanded,
                    onExpandedChange = { durationExpanded = !durationExpanded }
                ) {
                    OutlinedTextField(
                        value = "${viewModel.duration}秒",
                        onValueChange = {},
                        readOnly = true,
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = durationExpanded) },
                        modifier = Modifier.menuAnchor().fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            unfocusedContainerColor = Color.White,
                            focusedContainerColor = Color.White
                        )
                    )
                    ExposedDropdownMenu(
                        expanded = durationExpanded,
                        onDismissRequest = { durationExpanded = false }
                    ) {
                        SUPPORTED_DURATIONS.forEach { d ->
                            DropdownMenuItem(
                                text = { Text("${d}秒", fontSize = 14.sp) },
                                onClick = {
                                    viewModel.duration = d
                                    durationExpanded = false
                                }
                            )
                        }
                    }
                }
            }

            // 屏幕方向
            item {
                Text(
                    "屏幕方向",
                    color = Color(0xFF757575),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .background(Color(0xFFF4F5F9), RoundedCornerShape(50))
                        .padding(4.dp)
                ) {
                    Orientation.entries.forEach { o ->
                        val isSelected = o == viewModel.orientation
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(
                                    if (isSelected) accentBrush
                                    else Brush.linearGradient(listOf(Color.Transparent, Color.Transparent))
                                )
                                .clickable { viewModel.orientation = o }
                                .padding(horizontal = 20.dp, vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = o.label,
                                color = if (isSelected) Color.White else Color(0xFF666666),
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 14.sp
                            )
                        }
                    }
                }
            }

            // 分辨率
            item {
                Text(
                    "分辨率",
                    color = Color(0xFF757575),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .background(Color(0xFFF4F5F9), RoundedCornerShape(50))
                        .padding(4.dp)
                ) {
                    Resolution.entries.forEach { r ->
                        val isSelected = r == viewModel.resolution
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(
                                    if (isSelected) accentBrush
                                    else Brush.linearGradient(listOf(Color.Transparent, Color.Transparent))
                                )
                                .clickable { viewModel.resolution = r }
                                .padding(horizontal = 20.dp, vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = r.label,
                                color = if (isSelected) Color.White else Color(0xFF666666),
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 14.sp
                            )
                        }
                    }
                }
            }

            // 生成按钮
            item {
                Button(
                    onClick = { viewModel.generate() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                    enabled = !viewModel.isGenerating && viewModel.prompt.isNotBlank(),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF7C3AED)
                    )
                ) {
                    if (viewModel.isGenerating) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(24.dp),
                            color = Color.White,
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("生成中...", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    } else {
                        Icon(Icons.Default.ElectricBolt, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("生成视频", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            // 错误信息
            if (viewModel.errorMessage != null) {
                item {
                    Card(
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFFFFF0F0))
                    ) {
                        Text(
                            text = viewModel.errorMessage!!,
                            color = Color(0xFFCC0000),
                            fontSize = 13.sp,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }

            // 任务状态提示
            if (viewModel.lastTaskId != null) {
                item {
                    val status = viewModel.lastTaskStatus
                    val (bgColor, textColor, message) = when (status) {
                        "SUCCESS" -> Triple(
                            Color(0xFFF0FFF4), Color(0xFF00AA44),
                            "✓ 视频生成成功 (${viewModel.lastTaskId})"
                        )
                        "FAILED" -> Triple(
                            Color(0xFFFFF0F0), Color(0xFFCC0000),
                            "✗ 视频生成失败 (${viewModel.lastTaskId})"
                        )
                        else -> Triple(
                            Color(0xFFFFF8E1), Color(0xFFE68A00),
                            "⏳ 任务已提交 (${viewModel.lastTaskId})，后台生成中..."
                        )
                    }
                    Card(
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = bgColor)
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (status != "SUCCESS" && status != "FAILED") {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    color = textColor,
                                    strokeWidth = 2.dp
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                            }
                            Text(
                                text = message,
                                color = textColor,
                                fontSize = 13.sp
                            )
                        }
                    }
                }
            }

            // 历史记录标题
            if (histories.isNotEmpty()) {
                item {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "生成记录",
                        style = TextStyle(
                            brush = accentBrush,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    )
                }
            }

            // 历史记录列表
            items(histories, key = { it.taskId }) { video ->
                VideoHistoryCard(
                    video = video,
                    isSaving = savingTaskId == video.taskId,
                    onPlay = { uri ->
                        playingVideoUri = uri
                        playingVideo = video
                    },
                    onSave = { viewModel.saveVideoToGallery(it) },
                    onDelete = { viewModel.deleteVideo(it) }
                )
            }

            // 底部间距
            item { Spacer(modifier = Modifier.height(16.dp)) }
        }

        // 视频播放弹窗
        if (playingVideoUri != null) {
            VideoPlayerDialog(
                videoUri = playingVideoUri!!,
                video = playingVideo,
                isSaving = savingTaskId == playingVideo?.taskId,
                onSave = { v -> if (v != null) viewModel.saveVideoToGallery(v) },
                onDismiss = {
                    playingVideoUri = null
                    playingVideo = null
                }
            )
        }
    }
}

@Composable
fun VideoHistoryCard(
    video: VideoHistoryEntity,
    isSaving: Boolean = false,
    onPlay: (String) -> Unit,
    onSave: (VideoHistoryEntity) -> Unit = {},
    onDelete: (VideoHistoryEntity) -> Unit
) {
    val dateFormat = remember { SimpleDateFormat("MM/dd HH:mm", Locale.getDefault()) }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(2.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 左侧封面/状态
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        when (video.status) {
                            "SUCCESS" -> Color(0xFFE8F5E9)
                            "FAILED" -> Color(0xFFFFEBEE)
                            else -> Color(0xFFF3E5F5)
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                when (video.status) {
                    "SUCCESS" -> {
                        if (video.coverUri != null) {
                            AsyncImage(
                                model = video.coverUri,
                                contentDescription = null,
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop
                            )
                            // 播放图标覆盖
                            Icon(
                                Icons.Default.PlayCircle,
                                contentDescription = "播放",
                                tint = Color.White.copy(alpha = 0.9f),
                                modifier = Modifier.size(32.dp)
                            )
                        } else {
                            Icon(
                                Icons.Default.PlayCircle,
                                contentDescription = "播放",
                                tint = Color(0xFF4CAF50),
                                modifier = Modifier.size(36.dp)
                            )
                        }
                    }
                    "FAILED" -> {
                        Text("✕", color = Color(0xFFE53935), fontSize = 28.sp, fontWeight = FontWeight.Bold)
                    }
                    else -> {
                        CircularProgressIndicator(
                            modifier = Modifier.size(28.dp),
                            color = Color(0xFF7C3AED),
                            strokeWidth = 3.dp
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            // 中间信息
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = video.prompt,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color(0xFF333333)
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (video.mode == "text2video") "文生视频" else "图生视频",
                        fontSize = 11.sp,
                        color = Color(0xFF7C3AED),
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .background(Color(0xFFF3E5F5), RoundedCornerShape(4.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                    Text(
                        text = "${video.duration}s · ${video.resolution}",
                        fontSize = 11.sp,
                        color = Color(0xFF999999)
                    )
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = dateFormat.format(Date(video.createdAt)),
                    fontSize = 11.sp,
                    color = Color(0xFFBBBBBB)
                )
            }

            // 右侧操作
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (video.status == "SUCCESS" && video.localUri != null) {
                    IconButton(
                        onClick = { onPlay(video.localUri) },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            Icons.Default.PlayCircle,
                            contentDescription = "播放",
                            tint = Color(0xFF7C3AED),
                            modifier = Modifier.size(28.dp)
                        )
                    }
                    // 保存按钮
                    IconButton(
                        onClick = { onSave(video) },
                        enabled = !isSaving,
                        modifier = Modifier.size(36.dp)
                    ) {
                        if (isSaving) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = Color(0xFF7C3AED)
                            )
                        } else {
                            Icon(
                                Icons.Default.SaveAlt,
                                contentDescription = "保存到相册",
                                tint = Color(0xFF4CAF50),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
                IconButton(
                    onClick = { onDelete(video) },
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        Icons.Default.Delete,
                        contentDescription = "删除",
                        tint = Color(0xFFCCCCCC),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun VideoPlayerDialog(
    videoUri: String,
    video: VideoHistoryEntity? = null,
    isSaving: Boolean = false,
    onSave: (VideoHistoryEntity?) -> Unit = {},
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var hasError by remember { mutableStateOf(false) }

    val exoPlayer = remember {
        ExoPlayer.Builder(context).build().apply {
            addListener(object : androidx.media3.common.Player.Listener {
                override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                    android.util.Log.e("VideoPlayer", "播放失败: ${error.message}, URI: $videoUri")
                    hasError = true
                }
            })
            val mediaItem = MediaItem.fromUri(Uri.parse(videoUri))
            setMediaItem(mediaItem)
            prepare()
            playWhenReady = true
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            exoPlayer.release()
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(16.dp))
                .background(Color.Black)
        ) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        player = exoPlayer
                        useController = true
                    }
                },
                modifier = Modifier.fillMaxSize()
            )

            // 播放失败提示
            if (hasError) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.7f)),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            "播放失败",
                            color = Color.White,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            "视频文件可能已过期或下载失败",
                            color = Color(0xFFAAAAAA),
                            fontSize = 13.sp
                        )
                    }
                }
            }

            // 顶部按钮行
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // 保存按钮
                if (video != null) {
                    IconButton(
                        onClick = { onSave(video) },
                        enabled = !isSaving,
                        modifier = Modifier
                            .size(32.dp)
                            .background(Color.Black.copy(alpha = 0.5f), CircleShape)
                    ) {
                        if (isSaving) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = Color.White
                            )
                        } else {
                            Icon(
                                Icons.Default.Download,
                                contentDescription = "保存到相册",
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
                // 关闭按钮
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .size(32.dp)
                        .background(Color.Black.copy(alpha = 0.5f), CircleShape)
                ) {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = "关闭",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

/** 通用的单张图片选择器组件 (首帧/尾帧/参考图) */
@Composable
private fun FrameImagePicker(
    imageUri: Uri?,
    label: String,
    onPick: () -> Unit,
    onRemove: () -> Unit
) {
    if (imageUri == null) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(100.dp)
                .drawBehind {
                    drawRoundRect(
                        color = Color(0xFF7C3AED),
                        cornerRadius = CornerRadius(16.dp.toPx()),
                        style = Stroke(
                            width = 2.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(
                                floatArrayOf(10f, 10f), 0f
                            )
                        )
                    )
                }
                .clip(RoundedCornerShape(16.dp))
                .clickable { onPick() },
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    Icons.Default.CloudUpload,
                    contentDescription = null,
                    tint = Color(0xFF7C3AED),
                    modifier = Modifier.size(28.dp)
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(label, color = Color(0xFF7C3AED), fontSize = 14.sp)
            }
        }
    } else {
        Box(modifier = Modifier.size(100.dp)) {
            AsyncImage(
                model = imageUri,
                contentDescription = null,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(12.dp)),
                contentScale = ContentScale.Crop
            )
            IconButton(
                onClick = onRemove,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(24.dp)
                    .background(Color.Black.copy(alpha = 0.5f), CircleShape)
            ) {
                Icon(
                    Icons.Default.Close,
                    contentDescription = "移除",
                    tint = Color.White,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

/** 多张参考图片网格选择器 (最多8张) */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReferenceImageGrid(
    images: List<Uri>,
    onPick: () -> Unit,
    onRemove: (Int) -> Unit
) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // 已选图片
        images.forEachIndexed { index, uri ->
            Box(modifier = Modifier.size(80.dp)) {
                AsyncImage(
                    model = uri,
                    contentDescription = null,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(12.dp)),
                    contentScale = ContentScale.Crop
                )
                IconButton(
                    onClick = { onRemove(index) },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(22.dp)
                        .background(Color.Black.copy(alpha = 0.5f), CircleShape)
                ) {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = "移除",
                        tint = Color.White,
                        modifier = Modifier.size(12.dp)
                    )
                }
                // 序号标签
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(4.dp)
                        .background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(4.dp))
                        .padding(horizontal = 4.dp, vertical = 1.dp)
                ) {
                    Text(
                        "${index + 1}",
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // 添加按钮 (未满8张时显示)
        if (images.size < MAX_REFERENCE_IMAGES) {
            Box(
                modifier = Modifier
                    .size(80.dp)
                    .drawBehind {
                        drawRoundRect(
                            color = Color(0xFF7C3AED),
                            cornerRadius = CornerRadius(12.dp.toPx()),
                            style = Stroke(
                                width = 2.dp.toPx(),
                                pathEffect = PathEffect.dashPathEffect(
                                    floatArrayOf(8f, 8f), 0f
                                )
                            )
                        )
                    }
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onPick() },
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        Icons.Default.CloudUpload,
                        contentDescription = null,
                        tint = Color(0xFF7C3AED),
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        if (images.isEmpty()) "选择参考图片" else "${images.size}/$MAX_REFERENCE_IMAGES",
                        color = Color(0xFF7C3AED),
                        fontSize = 10.sp
                    )
                }
            }
        }
    }
}
