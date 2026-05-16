package com.bltcy.aiart.ui.screens

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ElectricBolt
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import coil.compose.AsyncImage
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.bltcy.aiart.data.HistoryEntity
import com.bltcy.aiart.data.HistoryDao
import com.bltcy.aiart.data.AiRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@HiltViewModel
class GenerateViewModel @Inject constructor(
    private val repository: AiRepository,
    private val historyDao: HistoryDao
) : ViewModel() {
    var prompt by mutableStateOf("")
    var isI2I by mutableStateOf(false)
    var selectedImages = mutableStateListOf<Uri>()

    var aspectRatio by mutableStateOf("自动")
    var imageSize by mutableStateOf("1K")
    var batchCount by mutableStateOf("1")

    var isGenerating by mutableStateOf(false)
    var lastTaskId by mutableStateOf<String?>(null)
    var errorMessage by mutableStateOf<String?>(null)

    val latestHistories = historyDao.getAllHistories()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun deleteHistory(history: HistoryEntity) {
        viewModelScope.launch {
            historyDao.deleteHistory(history)
        }
    }

    /**
     * 根据质量档位映射为 API 要求的 image_size enum<string>。
     * 比例由 aspect_ratio 参数单独控制。
     */
    private fun resolveImageSize(quality: String): String {
        return when (quality.uppercase()) {
            "4K" -> "2048x2048"
            "2K" -> "1536x1536"
            else -> "1024x1024"  // 1K
        }
    }

    fun generate() {
        if (prompt.isBlank()) return
        isGenerating = true
        errorMessage = null
        lastTaskId = null

        viewModelScope.launch {
            try {
                val ratioToUse = if (aspectRatio == "自动") null else aspectRatio
                val imageSizeToUse = resolveImageSize(imageSize)
                val count = batchCount.toIntOrNull() ?: 1
                
                for (i in 0 until count) {
                    val result = repository.generateImage(
                        prompt = prompt,
                        isI2I = isI2I,
                        imageUris = selectedImages,
                        aspectRatio = ratioToUse,
                        imageSize = imageSizeToUse
                    )
                    result.onSuccess { taskId ->
                        lastTaskId = taskId
                    }.onFailure { error ->
                        errorMessage = error.localizedMessage ?: "生成失败"
                    }
                }
            } catch (e: Exception) {
                errorMessage = e.localizedMessage ?: "生成失败"
            } finally {
                isGenerating = false
            }
        }
    }
}

@Composable
fun SegmentedSwitch(
    options: List<String>,
    selected: String,
    onSelect: (String) -> Unit,
    activeBrush: Brush
) {
    Row(
        modifier = Modifier
            .background(Color(0xFFF4F5F9), RoundedCornerShape(50))
            .padding(4.dp)
    ) {
        options.forEach { option ->
            val isSelected = option == selected
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (isSelected) activeBrush else Brush.linearGradient(listOf(Color.Transparent, Color.Transparent)))
                    .clickable { onSelect(option) }
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = option,
                    color = if (isSelected) Color.White else Color(0xFF666666),
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    fontSize = 13.sp
                )
            }
        }
    }
}

@Composable
fun SectionTitle(text: String, brush: Brush) {
    Text(
        text = text,
        style = TextStyle(
            brush = brush,
            fontSize = 20.sp,
            fontWeight = FontWeight.ExtraBold
        )
    )
}

@Composable
fun LabelText(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        color = Color(0xFF757575),
        fontSize = 13.sp,
        fontWeight = FontWeight.Bold,
        modifier = modifier
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalAnimationApi::class)
@Composable
fun GenerateScreen(
    viewModel: GenerateViewModel = hiltViewModel()
) {
    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(8)
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            val remaining = 8 - viewModel.selectedImages.size
            viewModel.selectedImages.addAll(uris.take(remaining.coerceAtLeast(0)))
        }
    }

    val histories by viewModel.latestHistories.collectAsState()
    var viewingImage by remember { mutableStateOf<String?>(null) }
    var showGallery by remember { mutableStateOf(false) }

    Box(modifier = Modifier.fillMaxSize().background(Brush.verticalGradient(
        colors = listOf(Color(0xFFF2F5FE), Color(0xFFE4EBF6))
    ))) {
        // Soft backdrop
        androidx.compose.foundation.Canvas(modifier = Modifier.fillMaxSize()) {
            val canvasWidth = size.width
            val canvasHeight = size.height
            drawCircle(color = Color(0x33FFBCCA), radius = canvasWidth * 0.4f, center = Offset(0f, canvasHeight * 0.2f))
            drawCircle(color = Color(0x44BCE0FF), radius = canvasWidth * 0.5f, center = Offset(canvasWidth, canvasHeight * 0.6f))
            drawCircle(color = Color(0x33E1C5FF), radius = canvasWidth * 0.6f, center = Offset(canvasWidth * 0.2f, canvasHeight))
        }

        AnimatedContent(
            targetState = showGallery,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "create_gallery_switch"
        ) { isGallery ->
            if (isGallery) {
                // 画廊视图
                GalleryView(
                    histories = histories,
                    onBack = { showGallery = false },
                    onDelete = { viewModel.deleteHistory(it) },
                    onImageClick = { viewingImage = it }
                )
            } else {
                // 创作视图
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 13.dp, bottom = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        SettingsCard(viewModel, launcher)
                    }
                    item {
                        ConfigurationCard(viewModel)
                    }
                    item {
                        ResultsCard(
                            histories = histories,
                            onShowGallery = { showGallery = true },
                            onImageClick = { viewingImage = it }
                        )
                    }
                    item {
                        Spacer(modifier = Modifier.height(56.dp))
                    }
                }
            }
        }

        if (viewingImage != null) {
            ImageViewerDialog(
                imageUrl = viewingImage!!,
                onDismiss = { viewingImage = null }
            )
        }
    }
}

@Composable
fun SettingsCard(viewModel: GenerateViewModel, launcher: androidx.activity.compose.ManagedActivityResultLauncher<androidx.activity.result.PickVisualMediaRequest, List<@JvmSuppressWildcards Uri>>) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(6.dp, RoundedCornerShape(20.dp), spotColor = Color(0x1A000000))
            .background(Color.White.copy(alpha = 0.85f), RoundedCornerShape(20.dp))
            .padding(16.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                SectionTitle(
                    text = "生成设置",
                    brush = Brush.linearGradient(listOf(Color(0xFFFF3388), Color(0xFF3F51B5)))
                )
                SegmentedSwitch(
                    options = listOf("文生图", "图生图"),
                    selected = if (viewModel.isI2I) "图生图" else "文生图",
                    onSelect = { viewModel.isI2I = (it == "图生图") },
                    activeBrush = Brush.horizontalGradient(listOf(Color(0xFF8E2DE2), Color(0xFF4A00E0)))
                )
            }

            // Prompt Input
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LabelText("输入提示词")
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(110.dp)
                        .background(Color(0xFFFFF7FA), RoundedCornerShape(14.dp))
                        .border(1.dp, Color(0xFFFCE4EC), RoundedCornerShape(14.dp))
                        .padding(14.dp)
                ) {
                    BasicTextField(
                        value = viewModel.prompt,
                        onValueChange = { viewModel.prompt = it },
                        modifier = Modifier.fillMaxSize().padding(bottom = 20.dp),
                        textStyle = TextStyle(color = Color(0xFF333333), fontSize = 14.sp),
                        decorationBox = { innerTextField ->
                            if (viewModel.prompt.isEmpty()) {
                                Text("描述您想要生成的图片...", color = Color(0xFF999999), fontSize = 14.sp)
                            }
                            innerTextField()
                        }
                    )
                    Text(
                        text = "${viewModel.prompt.length}/1000",
                        modifier = Modifier.align(Alignment.BottomEnd),
                        color = Color(0xFF999999),
                        fontSize = 12.sp
                    )
                }
            }

            // Clear & Load Example
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color(0xFFF2F2F2))
                        .clickable { viewModel.prompt = "" }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp), tint = Color(0xFF666666))
                    Spacer(Modifier.width(4.dp))
                    Text("清空", color = Color(0xFF666666), fontSize = 13.sp, fontWeight = FontWeight.Medium)
                }

                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Brush.horizontalGradient(listOf(Color(0xFFFFB74D), Color(0xFFFF9800))))
                        .clickable { viewModel.prompt = "一个赛博朋克风格的未来城市，霓虹灯，8k，细节丰富" }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.ElectricBolt, contentDescription = null, modifier = Modifier.size(16.dp), tint = Color.White)
                    Spacer(Modifier.width(4.dp))
                    Text("加载示例", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                }
            }

            // Image Upload
            if (viewModel.isI2I) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LabelText("参考图片")
                        Row(
                            modifier = Modifier
                                .background(Color(0xFFF0F0F5), RoundedCornerShape(50))
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text("${viewModel.selectedImages.size}/8 张", color = Color(0xFF666666), fontSize = 11.sp)
                        }
                    }

                    if (viewModel.selectedImages.isEmpty()) {
                        // 无图片时显示选择按钮
                        val pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(80.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .drawBehind {
                                    drawRoundRect(
                                        color = Color(0xFFCE93D8),
                                        style = Stroke(width = 2f, pathEffect = pathEffect),
                                        cornerRadius = CornerRadius(14.dp.toPx())
                                    )
                                }
                                .clickable { launcher.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                            contentAlignment = Alignment.Center
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Default.CloudUpload, contentDescription = null, tint = Color(0xFF9C27B0), modifier = Modifier.size(24.dp))
                                Text("选择参考图片", color = Color(0xFF9C27B0), fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                        Text("支持 JPG, PNG, WebP, GIF（单张最大 5MB）", color = Color(0xFFBDBDBD), fontSize = 11.sp)
                    } else {
                        // 有图片时显示缩略图网格 + 添加按钮
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(viewModel.selectedImages.size) { index ->
                                Box(modifier = Modifier.size(72.dp)) {
                                    AsyncImage(
                                        model = viewModel.selectedImages[index],
                                        contentDescription = null,
                                        modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(10.dp)),
                                        contentScale = ContentScale.Crop
                                    )
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(3.dp)
                                            .size(20.dp)
                                            .background(Color.Black.copy(alpha = 0.5f), CircleShape)
                                            .clickable { viewModel.selectedImages.removeAt(index) },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Default.Close, contentDescription = "删除", tint = Color.White, modifier = Modifier.size(12.dp))
                                    }
                                }
                            }

                            // 添加更多按钮（未满8张时）
                            if (viewModel.selectedImages.size < 8) {
                                item {
                                    Box(
                                        modifier = Modifier
                                            .size(72.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(Color(0xFFF5F0FA))
                                            .border(1.dp, Color(0xFFCE93D8), RoundedCornerShape(10.dp))
                                            .clickable { launcher.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Default.Add, contentDescription = "添加", tint = Color(0xFF9C27B0), modifier = Modifier.size(24.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ConfigurationCard(viewModel: GenerateViewModel) {
    var ratioExpanded by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(6.dp, RoundedCornerShape(20.dp), spotColor = Color(0x1A000000))
            .background(Color.White.copy(alpha = 0.85f), RoundedCornerShape(20.dp))
            .padding(16.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // Quantity
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LabelText("数量")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("1", "2", "3", "4").forEach { item ->
                        val isSelected = item == viewModel.batchCount
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .background(
                                    if (isSelected) Brush.horizontalGradient(listOf(Color(0xFFFF8A65), Color(0xFFFF5252)))
                                    else Brush.horizontalGradient(listOf(Color(0xFFF5F5F5), Color(0xFFF5F5F5))),
                                    RoundedCornerShape(8.dp)
                                )
                                .border(
                                    if (isSelected) 0.dp else 1.dp,
                                    if (isSelected) Color.Transparent else Color(0xFFE0E0E0),
                                    RoundedCornerShape(8.dp)
                                )
                                .clickable { viewModel.batchCount = item },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(item, color = if(isSelected) Color.White else Color(0xFF666666), fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }

            // Quality
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LabelText("质量")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("1K", "2K", "4K").forEach { item ->
                        val isSelected = viewModel.imageSize.equals(item, ignoreCase = true)
                        Box(
                            modifier = Modifier
                                .height(36.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    if (isSelected) Brush.horizontalGradient(listOf(Color(0xFFDA22FF), Color(0xFF9733EE)))
                                    else Brush.horizontalGradient(listOf(Color(0xFFF5F5F5), Color(0xFFF5F5F5)))
                                )
                                .border(
                                    if (isSelected) 0.dp else 1.dp,
                                    if (isSelected) Color.Transparent else Color(0xFFE0E0E0),
                                    RoundedCornerShape(8.dp)
                                )
                                .clickable { viewModel.imageSize = item }
                                .padding(horizontal = 16.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(item, color = if(isSelected) Color.White else Color(0xFF666666), fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }

            // Ratio
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LabelText("比例")
                Box {
                    Row(
                        modifier = Modifier
                            .background(Color(0xFFF5F5F5), RoundedCornerShape(8.dp))
                            .border(1.dp, Color(0xFFE0E0E0), RoundedCornerShape(8.dp))
                            .clickable { ratioExpanded = true }
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(viewModel.aspectRatio, color = Color(0xFF333333), fontSize = 14.sp)
                        Spacer(Modifier.width(24.dp))
                        Icon(Icons.Default.ArrowDropDown, contentDescription = null, tint = Color.Gray)
                    }
                    DropdownMenu(expanded = ratioExpanded, onDismissRequest = { ratioExpanded = false }) {
                        listOf("自动", "1:1", "2:3", "3:2", "3:4", "4:3", "4:5", "5:4", "9:16", "16:9", "21:9").forEach { ratio ->
                            DropdownMenuItem(
                                text = { Text(ratio) },
                                onClick = { viewModel.aspectRatio = ratio; ratioExpanded = false }
                            )
                        }
                    }
                }
            }

            // Generate Button
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                val isButtonEnabled = !viewModel.isGenerating && viewModel.prompt.isNotBlank()
                Button(
                    onClick = { viewModel.generate() },
                    enabled = isButtonEnabled,
                    colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent, disabledContainerColor = Color.Transparent),
                    contentPadding = PaddingValues(),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.width(130.dp).height(42.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                if (isButtonEnabled) Brush.horizontalGradient(listOf(Color(0xFF9DA8B5), Color(0xFF8692A2))) 
                                else Brush.horizontalGradient(listOf(Color(0xFFDEDFE1), Color(0xFFE6E8EA))),
                                RoundedCornerShape(12.dp)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.ElectricBolt, contentDescription = null, modifier = Modifier.size(16.dp), tint = Color.White)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(if (viewModel.isGenerating) "生成中..." else "生成 (${viewModel.batchCount}张)", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            
            if (viewModel.errorMessage != null) {
                Text(text = viewModel.errorMessage!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
fun ResultsCard(histories: List<HistoryEntity>, onShowGallery: () -> Unit, onImageClick: (String) -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(6.dp, RoundedCornerShape(20.dp), spotColor = Color(0x1A000000))
            .background(Color.White.copy(alpha = 0.85f), RoundedCornerShape(20.dp))
            .padding(16.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                SectionTitle(
                    text = "生成结果",
                    brush = Brush.linearGradient(listOf(Color(0xFFFF3388), Color(0xFF3F51B5)))
                )
                SegmentedSwitch(
                    options = listOf("最新结果", "画廊"),
                    selected = "最新结果",
                    onSelect = { if (it == "画廊") onShowGallery() },
                    activeBrush = Brush.horizontalGradient(listOf(Color(0xFF00C9AA), Color(0xFF13E7C9)))
                )
            }
            
            if (histories.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(200.dp)
                        .background(Color(0xFFF5F5F5), RoundedCornerShape(20.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Text("暂无生成结果", color = Color.Gray) // fallback
                }
            } else {
                Row(modifier = Modifier.fillMaxWidth()) {
                    Box(
                        modifier = Modifier
                            .width(4.dp)
                            .height(200.dp) // Decorative line
                            .clip(RoundedCornerShape(50))
                            .background(Brush.verticalGradient(listOf(Color(0xFFFF3388), Color(0x33FF3388))))
                    )
                    Spacer(modifier = Modifier.width(16.dp))
                    
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.weight(1f)) {
                        histories.take(3).forEach { history ->
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(1f)
                                    .shadow(4.dp, RoundedCornerShape(20.dp), spotColor = Color(0x1A000000))
                                    .background(Color(0xFFF4F5F9), RoundedCornerShape(20.dp))
                                    .clip(RoundedCornerShape(20.dp))
                                    .clickable { if (history.localUri != null) onImageClick(history.localUri) }
                            ) {
                                if (history.localUri != null) {
                                    AsyncImage(
                                        model = history.localUri,
                                        contentDescription = null,
                                        modifier = Modifier.fillMaxSize(),
                                        contentScale = ContentScale.Crop
                                    )
                                } else {
                                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            CircularProgressIndicator(color = Color(0xFFD500F9))
                                            Spacer(modifier = Modifier.height(12.dp))
                                            Text("渲染中 (${history.status})...", color = Color.Gray, fontSize = 14.sp)
                                        }
                                    }
                                }
                                
                                val timeStr = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(history.createdAt))
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .padding(12.dp)
                                        .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(6.dp))
                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                ) {
                                    Text(timeStr, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GalleryView(
    histories: List<HistoryEntity>,
    onBack: () -> Unit,
    onDelete: (HistoryEntity) -> Unit,
    onImageClick: (String) -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        // 顶部标题栏
        TopAppBar(
            title = {
                Text(
                    "我的画廊",
                    style = TextStyle(
                        brush = Brush.linearGradient(listOf(Color(0xFFFF3388), Color(0xFF3F51B5))),
                        fontSize = 20.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                )
            },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = "返回",
                        tint = Color(0xFF666666)
                    )
                }
            },
            actions = {
                Text(
                    "${histories.size} 张作品",
                    color = Color(0xFF999999),
                    fontSize = 13.sp,
                    modifier = Modifier.padding(end = 16.dp)
                )
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = Color.Transparent
            )
        )

        if (histories.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("🎨", fontSize = 48.sp)
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        "暂无画作，快去创作吧！",
                        color = Color(0xFF999999),
                        fontSize = 15.sp
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Brush.horizontalGradient(listOf(Color(0xFF8E2DE2), Color(0xFF4A00E0))))
                            .clickable { onBack() }
                            .padding(horizontal = 24.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("去创作", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 150.dp),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(histories) { history ->
                    GalleryGridItem(
                        history = history,
                        onDelete = { onDelete(history) },
                        onImageClick = { history.localUri?.let { onImageClick(it) } }
                    )
                }
            }
        }
    }
}

@Composable
fun GalleryGridItem(
    history: HistoryEntity,
    onDelete: () -> Unit,
    onImageClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .shadow(4.dp, RoundedCornerShape(16.dp), spotColor = Color(0x1A000000))
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White)
            .clickable { onImageClick() }
    ) {
        if (history.localUri != null) {
            AsyncImage(
                model = history.localUri,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )

            // 底部渐变遮罩
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color.Transparent,
                                Color.Black.copy(alpha = 0.6f)
                            )
                        )
                    )
            )

            // 提示词预览
            Text(
                text = history.prompt,
                color = Color.White,
                fontSize = 11.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(8.dp)
            )

            // 时间戳
            val timeStr = SimpleDateFormat("MM/dd HH:mm", Locale.getDefault()).format(Date(history.createdAt))
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp)
                    .background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(4.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(timeStr, color = Color.White, fontSize = 10.sp)
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFFF5F5F5)),
                contentAlignment = Alignment.Center
            ) {
                if (history.status == "PENDING") {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(28.dp),
                            strokeWidth = 2.dp,
                            color = Color(0xFFD500F9)
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text("生成中...", fontSize = 11.sp, color = Color.Gray)
                    }
                } else {
                    Text(text = history.status, fontSize = 11.sp, color = Color.Gray)
                }
            }
        }

        // 删除按钮
        IconButton(
            onClick = onDelete,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .size(32.dp)
        ) {
            Icon(
                Icons.Default.Delete,
                contentDescription = "删除",
                tint = Color.White.copy(alpha = 0.8f),
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

/**
 * 图片查看器 Dialog —— 支持双指缩放、平移、双击放大/还原、保存到相册
 */
@Composable
fun ImageViewerDialog(imageUrl: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var scale by remember { mutableFloatStateOf(1f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black),
            contentAlignment = Alignment.Center
        ) {
            // 可缩放/平移的图片
            AsyncImage(
                model = imageUrl,
                contentDescription = null,
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer(
                        scaleX = scale,
                        scaleY = scale,
                        translationX = offsetX,
                        translationY = offsetY
                    )
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            scale = (scale * zoom).coerceIn(1f, 5f)
                            if (scale > 1f) {
                                offsetX += pan.x
                                offsetY += pan.y
                            } else {
                                offsetX = 0f
                                offsetY = 0f
                            }
                        }
                    }
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onDoubleTap = {
                                if (scale > 1.1f) {
                                    scale = 1f
                                    offsetX = 0f
                                    offsetY = 0f
                                } else {
                                    scale = 2.5f
                                }
                            },
                            onTap = {
                                if (scale <= 1f) onDismiss()
                            }
                        )
                    },
                contentScale = ContentScale.Fit
            )

            // 顶部操作栏
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 36.dp, end = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // 保存按钮
                IconButton(
                    onClick = {
                        scope.launch {
                            saveImageToGallery(context, imageUrl)
                        }
                    },
                    modifier = Modifier
                        .size(40.dp)
                        .background(Color.Black.copy(alpha = 0.5f), CircleShape)
                ) {
                    Icon(Icons.Default.SaveAlt, contentDescription = "保存", tint = Color.White)
                }
                // 关闭按钮
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .size(40.dp)
                        .background(Color.Black.copy(alpha = 0.5f), CircleShape)
                ) {
                    Icon(Icons.Default.Close, contentDescription = "关闭", tint = Color.White)
                }
            }
        }
    }
}

/**
 * 保存图片到系统相册
 */
private suspend fun saveImageToGallery(context: android.content.Context, imageUrl: String) {
    withContext(Dispatchers.IO) {
        try {
            val uri = Uri.parse(imageUrl)
            val inputStream = if (uri.scheme == "content" || uri.scheme == "file") {
                context.contentResolver.openInputStream(uri)
            } else {
                // 网络图片
                java.net.URL(imageUrl).openStream()
            }

            inputStream?.use { stream ->
                val fileName = "AiArt_${System.currentTimeMillis()}.jpg"
                val contentValues = android.content.ContentValues().apply {
                    put(android.provider.MediaStore.Images.Media.DISPLAY_NAME, fileName)
                    put(android.provider.MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                        put(android.provider.MediaStore.Images.Media.RELATIVE_PATH, "Pictures/AiArt")
                        put(android.provider.MediaStore.Images.Media.IS_PENDING, 1)
                    }
                }

                val imageUri = context.contentResolver.insert(
                    android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    contentValues
                )

                imageUri?.let { destUri ->
                    context.contentResolver.openOutputStream(destUri)?.use { outputStream ->
                        stream.copyTo(outputStream)
                    }
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                        contentValues.clear()
                        contentValues.put(android.provider.MediaStore.Images.Media.IS_PENDING, 0)
                        context.contentResolver.update(destUri, contentValues, null, null)
                    }
                }

                withContext(Dispatchers.Main) {
                    Toast.makeText(context, "已保存到相册", Toast.LENGTH_SHORT).show()
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
            withContext(Dispatchers.Main) {
                Toast.makeText(context, "保存失败: ${e.localizedMessage}", Toast.LENGTH_SHORT).show()
            }
        }
    }
}
