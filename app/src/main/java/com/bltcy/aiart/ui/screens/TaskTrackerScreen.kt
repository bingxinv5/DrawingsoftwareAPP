package com.bltcy.aiart.ui.screens

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import coil.compose.AsyncImage
import com.bltcy.aiart.api.GeekApi
import com.bltcy.aiart.data.HistoryDao
import com.bltcy.aiart.data.SettingsRepository
import com.google.gson.JsonObject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class TaskType(val label: String) {
    IMAGE("图片任务"),
    VIDEO("视频任务")
}

@HiltViewModel
class TaskTrackerViewModel @Inject constructor(
    private val geekApi: GeekApi,
    private val settings: SettingsRepository,
    private val historyDao: HistoryDao
) : ViewModel() {
    var taskId by mutableStateOf("")
    var taskType by mutableStateOf(TaskType.VIDEO)
    var resultText by mutableStateOf("")
    var imageUrl by mutableStateOf("")
    var videoUrl by mutableStateOf("")
    var isChecking by mutableStateOf(false)

    fun checkTask() {
        if (taskId.isBlank()) return
        isChecking = true
        resultText = ""
        imageUrl = ""
        videoUrl = ""

        viewModelScope.launch {
            try {
                when (taskType) {
                    TaskType.IMAGE -> checkLocalImageTask()
                    TaskType.VIDEO -> checkGeekVideoTask()
                }
            } catch (e: Exception) {
                resultText = "查询失败: ${e.localizedMessage ?: "未知错误"}"
            } finally {
                isChecking = false
            }
        }
    }

    private suspend fun checkLocalImageTask() {
        val task = historyDao.getTaskById(taskId)
        if (task == null) {
            resultText = "未找到本地图片任务。\n\nGeek Al OpenAI/GPT 生图接口返回 data[].url，没有远端 task_id 查询端点；当前应用会创建本地 taskId，并由后台任务完成后更新本地历史。"
            return
        }

        if (!task.localUri.isNullOrBlank()) {
            imageUrl = task.localUri
        }

        resultText = buildString {
            appendLine("状态: ${task.status}")
            appendLine("Task ID: ${task.taskId}")
            appendLine("模型: ${task.model}")
            appendLine("提示词: ${task.prompt}")
            if (!task.localUri.isNullOrBlank()) appendLine("\n图片地址:\n${task.localUri}")
            appendLine("\n说明: 这是应用本地异步任务状态，不是 Geek Al 远端图片任务查询。")
        }.trimEnd()
    }

    private suspend fun checkGeekVideoTask() {
        val apiKey = settings.geekApiKey.first()
        if (apiKey.isBlank()) {
            resultText = "请先在设置中填写 Geek Al API Key。"
            return
        }

        val response = geekApi.getVideo("Bearer $apiKey", taskId)
        if (!response.isJsonObject) {
            resultText = "查询失败: 收到非 JSON 对象响应\n$response"
            return
        }

        val root = response.asJsonObject
        val status = extractStatus(root)
        val progress = firstString(root, "progress")
        val video = extractVideoUrl(root)
        if (!video.isNullOrBlank()) videoUrl = video

        resultText = buildString {
            appendLine("状态: $status")
            if (!progress.isNullOrBlank()) appendLine("进度: $progress")
            firstString(root, "id")?.let { appendLine("Task ID: $it") }
            firstString(root, "model")?.let { appendLine("模型: $it") }
            firstString(root, "seconds")?.let { appendLine("时长: ${it}s") }
            firstString(root, "size")?.let { appendLine("尺寸: $it") }
            if (!video.isNullOrBlank()) appendLine("\n视频地址:\n$video")
            root.get("error")?.takeIf { it.isJsonObject }?.asJsonObject?.let { error ->
                firstString(error, "message")?.let { appendLine("\n错误: $it") }
                firstString(error, "code")?.let { appendLine("错误码: $it") }
            }
            appendLine("\n--- 原始响应 ---")
            appendLine(root.toString())
        }.trimEnd()
    }

    private fun extractStatus(root: JsonObject): String {
        firstString(root, "status")?.let { return it }
        root.get("data")?.takeIf { it.isJsonObject }?.asJsonObject?.let { data ->
            firstString(data, "status")?.let { return it }
        }
        return "Unknown"
    }

    private fun extractVideoUrl(root: JsonObject): String? {
        firstString(root, "url", "video_url", "output")?.let { return it }
        root.get("data")?.takeIf { it.isJsonObject }?.asJsonObject?.let { data ->
            firstString(data, "url", "video_url", "output")?.let { return it }
        }
        return null
    }

    private fun firstString(obj: JsonObject, vararg keys: String): String? {
        for (key in keys) {
            val value = obj.get(key)
            if (value != null && value.isJsonPrimitive) {
                val text = value.asString
                if (text.isNotBlank()) return text
            }
        }
        return null
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TaskTrackerScreen(
    onBack: () -> Unit,
    viewModel: TaskTrackerViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("任务查询") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .padding(16.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TaskType.entries.forEach { type ->
                    FilterChip(
                        selected = viewModel.taskType == type,
                        onClick = { viewModel.taskType = type },
                        label = { Text(type.label) }
                    )
                }
            }

            OutlinedTextField(
                value = viewModel.taskId,
                onValueChange = { viewModel.taskId = it },
                label = { Text("Task ID") },
                modifier = Modifier.fillMaxWidth()
            )

            Button(
                onClick = { viewModel.checkTask() },
                modifier = Modifier.fillMaxWidth(),
                enabled = !viewModel.isChecking
            ) {
                if (viewModel.isChecking) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        color = MaterialTheme.colorScheme.onPrimary,
                        strokeWidth = 2.dp
                    )
                } else {
                    Text("查询状态")
                }
            }

            if (viewModel.resultText.isNotEmpty()) {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        SelectionContainer {
                            Text(
                                text = viewModel.resultText,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        OutlinedButton(
                            onClick = {
                                clipboardManager.setText(AnnotatedString(viewModel.resultText))
                                Toast.makeText(context, "已复制查询结果", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("复制结果")
                        }
                    }
                }
            }

            if (viewModel.imageUrl.isNotEmpty()) {
                Card(modifier = Modifier.fillMaxWidth()) {
                    AsyncImage(
                        model = viewModel.imageUrl,
                        contentDescription = "任务生成图片",
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(260.dp)
                            .clickable {
                                openUrl(context, viewModel.imageUrl)
                            },
                        contentScale = ContentScale.Fit
                    )
                }
            }

            if (viewModel.videoUrl.isNotEmpty()) {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text("视频地址", style = MaterialTheme.typography.titleMedium)
                        SelectionContainer {
                            Text(viewModel.videoUrl, style = MaterialTheme.typography.bodyMedium)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    clipboardManager.setText(AnnotatedString(viewModel.videoUrl))
                                    Toast.makeText(context, "已复制视频地址", Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("复制")
                            }
                            OutlinedButton(
                                onClick = { openUrl(context, viewModel.videoUrl) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.OpenInBrowser, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("打开")
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun openUrl(context: android.content.Context, url: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    } catch (_: Exception) {
        Toast.makeText(context, "无法打开链接", Toast.LENGTH_SHORT).show()
    }
}