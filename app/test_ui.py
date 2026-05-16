import os

code = r'''package com.bltcy.aiart.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ElectricBolt
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import coil.compose.AsyncImage
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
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

    var aspectRatio by mutableStateOf("1:1")
    var imageSize by mutableStateOf("1K")

    var isGenerating by mutableStateOf(false)
    var lastTaskId by mutableStateOf<String?>(null)
    var errorMessage by mutableStateOf<String?>(null)

    val latestHistories = historyDao.getAllHistories()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun generate() {
        if (prompt.isBlank()) return
        isGenerating = true
        errorMessage = null
        lastTaskId = null

        viewModelScope.launch {
            val result = repository.generateImage(
                prompt = prompt,
                isI2I = isI2I,
                imageUris = selectedImages,
                aspectRatio = aspectRatio,
                imageSize = imageSize
            )
            isGenerating = false
            result.onSuccess { taskId ->
                lastTaskId = taskId
            }.onFailure { error ->
                errorMessage = error.localizedMessage ?: "生成失败"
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GenerateScreen(
    onNavigateToGallery: () -> Unit,
    viewModel: GenerateViewModel = hiltViewModel()
) {
    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(8)
    ) { uris: List<Uri> ->
        viewModel.selectedImages.clear()
        viewModel.selectedImages.addAll(uris)
    }

    val histories by viewModel.latestHistories.collectAsState()

    Box(modifier = Modifier.fillMaxSize().background(Brush.verticalGradient(
        colors = listOf(Color(0xFFF2F5FE), Color(0xFFE4EBF6))
    ))) {
        // Soft backdrop
        androidx.compose.foundation.Canvas(modifier = Modifier.fillMaxSize()) {
            val canvasWidth = size.width
            val canvasHeight = size.height
            drawCircle(color = Color(0x22FFBCCA), radius = canvasWidth * 0.4f, center = androidx.compose.ui.geometry.Offset(0f, canvasHeight * 0.2f))
            drawCircle(color = Color(0x33BCE0FF), radius = canvasWidth * 0.5f, center = androidx.compose.ui.geometry.Offset(canvasWidth, canvasHeight * 0.6f))
            drawCircle(color = Color(0x22E1C5FF), radius = canvasWidth * 0.6f, center = androidx.compose.ui.geometry.Offset(canvasWidth * 0.2f, canvasHeight))
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Spacer(modifier = Modifier.height(16.dp)) // Top padding
            }
            item {
                SettingsCard(viewModel, launcher)
            }
            item {
                ConfigurationCard(viewModel)
            }
            item {
                ResultsCard(histories, onNavigateToGallery)
            }
            item {
                Spacer(modifier = Modifier.height(120.dp)) // Extra padding for bottom nav
            }
        }
    }
}

@Composable
fun SettingsCard(viewModel: GenerateViewModel, launcher: androidx.activity.compose.ManagedActivityResultLauncher<androidx.activity.result.PickVisualMediaRequest, List<@JvmSuppressWildcards Uri>>) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(8.dp, RoundedCornerShape(24.dp), spotColor = Color(0x1A000000))
            .background(Color.White.copy(alpha = 0.85f), RoundedCornerShape(24.dp))
            .padding(20.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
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
                        .height(130.dp)
                        .background(Color(0xFFFFF7FA), RoundedCornerShape(16.dp))
                        .border(1.dp, Color(0xFFFCE4EC), RoundedCornerShape(16.dp))
                        .padding(16.dp)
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
                        text = "/1000",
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
                        Text("/8 张", color = Color(0xFF666666), fontSize = 11.sp)
                    }
                }

                val pathEffect = PathEffect.dashPathEffect(floatArrayOf(15f, 15f), 0f)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .drawBehind {
                            drawRoundRect(
                                color = Color(0xFFF48FB1),
                                style = Stroke(width = 4f, pathEffect = pathEffect),
                                cornerRadius = CornerRadius(16.dp.toPx())
                            )
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.CloudUpload, contentDescription = null, tint = Color(0xFF9E9E9E), modifier = Modifier.size(36.dp))
                        Text("拖拽图片到此处，或", color = Color(0xFF666666), fontSize = 13.sp)
                        Button(
                            onClick = { launcher.launch(androidx.activity.result.PickVisualMediaRequest(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                            colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent),
                            contentPadding = PaddingValues(),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.height(36.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Brush.horizontalGradient(listOf(Color(0xFFDA22FF), Color(0xFF9733EE))), RoundedCornerShape(8.dp))
                                    .padding(horizontal = 24.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("选择文件", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        Text("支持 JPG, PNG, WebP, GIF (最大 5MB)", color = Color(0xFFBDBDBD), fontSize = 11.sp)
                    }
                }

                if (viewModel.selectedImages.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(viewModel.selectedImages.size) { index ->
                            AsyncImage(
                                model = viewModel.selectedImages[index],
                                contentDescription = null,
                                modifier = Modifier
                                    .size(64.dp)
                                    .clip(RoundedCornerShape(8.dp)),
                                contentScale = ContentScale.Crop
                            )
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
            .shadow(8.dp, RoundedCornerShape(24.dp), spotColor = Color(0x1A000000))
            .background(Color.White.copy(alpha = 0.85f), RoundedCornerShape(24.dp))
            .padding(20.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
            // Quantity
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LabelText("数量")
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    listOf("1", "2", "3", "4").forEach { item ->
                        val isSelected = item == "1"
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
                                ),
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
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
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
                        Text(viewModel.aspectRatio.ifEmpty { "自动" }, color = Color(0xFF333333), fontSize = 14.sp)
                        Spacer(Modifier.width(8.dp))
                        Icon(Icons.Default.ArrowDropDown, contentDescription = null, tint = Color.Gray)
                    }
                    DropdownMenu(expanded = ratioExpanded, onDismissRequest = { ratioExpanded = false }) {
                        listOf("1:1", "4:3", "3:4", "16:9", "9:16").forEach { ratio ->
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
                            Text(if (viewModel.isGenerating) "生成中..." else "生成 (1张)", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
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
fun ResultsCard(histories: List<HistoryEntity>, onNavigateToGallery: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(8.dp, RoundedCornerShape(24.dp), spotColor = Color(0x1A000000))
            .background(Color.White.copy(alpha = 0.85f), RoundedCornerShape(24.dp))
            .padding(20.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(20.dp), modifier = Modifier.fillMaxWidth()) {
            // Header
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
                    options = listOf("最新结果", "历史记录"),
                    selected = "最新结果",
                    onSelect = { if (it == "历史记录") onNavigateToGallery() },
                    activeBrush = Brush.horizontalGradient(listOf(Color(0xFF00C9AA), Color(0xFF13E7C9)))
                )
            }
            
            // Show latest images
            if (histories.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(200.dp)
                        .background(Color(0xFFF5F5F5), RoundedCornerShape(20.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Text("暂无生成结果", color = Color.Gray)
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    histories.take(3).forEach { history ->
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(1f) // Makes it perfectly square like screenshot
                                .shadow(4.dp, RoundedCornerShape(24.dp), spotColor = Color(0x1A000000))
                                .background(Color(0xFFF4F5F9), RoundedCornerShape(24.dp))
                                .clip(RoundedCornerShape(24.dp))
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
                                        Text("渲染中 ()...", color = Color.Gray, fontSize = 14.sp)
                                    }
                                }
                            }
                            
                            // Timestamp badge
                            val timeStr = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(history.timestamp))
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .padding(12.dp)
                                    .background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text(timeStr, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
        
        // Removed the side decorative line as it visually interfered with clean borders.
    }
}
'''
with open(r"d:\test\DrawingsoftwareAPP\app\src\main\java\com\bltcy\aiart\ui\screens\GenerateScreen.kt", "w", encoding="utf-8") as f:
    f.write(code)
