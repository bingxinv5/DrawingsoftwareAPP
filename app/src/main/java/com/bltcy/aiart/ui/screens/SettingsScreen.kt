package com.bltcy.aiart.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bltcy.aiart.data.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val repository: SettingsRepository
) : ViewModel() {
    var baseUrl by mutableStateOf("")
    var apiKey by mutableStateOf("")
    var model by mutableStateOf("")
    var chatModel by mutableStateOf("")
    var chatImageModel by mutableStateOf("")
    var chatSystemPrompt by mutableStateOf("")
    var videoModel by mutableStateOf("")
    var geekBaseUrl by mutableStateOf("")
    var geekApiKey by mutableStateOf("")
    var geekImageModel by mutableStateOf("")
    var geekChatModel by mutableStateOf("")
    var geekChatImageModel by mutableStateOf("")
    var geekVideoModel by mutableStateOf("")

    init {
        viewModelScope.launch {
            baseUrl = repository.baseUrl.first()
            apiKey = repository.apiKey.first()
            model = repository.model.first()
            chatModel = repository.chatModel.first()
            chatImageModel = repository.chatImageModel.first()
            chatSystemPrompt = repository.chatSystemPrompt.first()
            videoModel = repository.videoModel.first()
            geekBaseUrl = repository.geekBaseUrl.first()
            geekApiKey = repository.geekApiKey.first()
            geekImageModel = repository.geekImageModel.first()
            geekChatModel = repository.geekChatModel.first()
            geekChatImageModel = repository.geekChatImageModel.first()
            geekVideoModel = repository.geekVideoModel.first()
        }
    }

    fun saveSettings(onSaved: () -> Unit) {
        viewModelScope.launch {
            repository.saveSettings(baseUrl, apiKey, model)
            repository.saveChatModel(chatModel)
            repository.saveChatImageModel(chatImageModel)
            repository.saveChatSystemPrompt(chatSystemPrompt)
            repository.saveVideoModel(videoModel)
            repository.saveGeekSettings(
                baseUrl = geekBaseUrl,
                apiKey = geekApiKey,
                imageModel = geekImageModel,
                chatModel = geekChatModel,
                chatImageModel = geekChatImageModel,
                videoModel = geekVideoModel
            )
            onSaved()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onNavigateToTaskTracker: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("设置/API配置") },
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
            Text(
                "Geek Al 设置",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )

            OutlinedTextField(
                value = viewModel.geekBaseUrl,
                onValueChange = { viewModel.geekBaseUrl = it },
                label = { Text("Geek Al Base URL") },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("例如: https://api.openai.com/") }
            )

            OutlinedTextField(
                value = viewModel.geekApiKey,
                onValueChange = { viewModel.geekApiKey = it },
                label = { Text("Geek Al API Key") },
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = viewModel.geekImageModel,
                onValueChange = { viewModel.geekImageModel = it },
                label = { Text("Geek Al 生图模型") },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("例如: gpt-image-2-pro") }
            )

            OutlinedTextField(
                value = viewModel.geekChatModel,
                onValueChange = { viewModel.geekChatModel = it },
                label = { Text("Geek Al 聊天模型") },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("例如: gpt-4o") }
            )

            OutlinedTextField(
                value = viewModel.geekChatImageModel,
                onValueChange = { viewModel.geekChatImageModel = it },
                label = { Text("Geek Al 聊天生图模型") },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("例如: gpt-image-2") }
            )

            OutlinedTextField(
                value = viewModel.geekVideoModel,
                onValueChange = { viewModel.geekVideoModel = it },
                label = { Text("Geek Al 视频模型") },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("例如: doubao-seedance-2-0-260128") }
            )

            Divider(modifier = Modifier.padding(vertical = 8.dp))

            Text(
                "柏拉图设置（保留）",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )

            OutlinedTextField(
                value = viewModel.baseUrl,
                onValueChange = { viewModel.baseUrl = it },
                label = { Text("柏拉图 Base URL") },
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = viewModel.apiKey,
                onValueChange = { viewModel.apiKey = it },
                label = { Text("柏拉图 API Key") },
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = viewModel.model,
                onValueChange = { viewModel.model = it },
                label = { Text("柏拉图生图模型名称") },
                modifier = Modifier.fillMaxWidth()
            )

            Divider(modifier = Modifier.padding(vertical = 8.dp))

            Text(
                "聊天设置",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )

            OutlinedTextField(
                value = viewModel.chatModel,
                onValueChange = { viewModel.chatModel = it },
                label = { Text("聊天模型名称") },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("例如: gemini-3.1-pro-preview") }
            )

            OutlinedTextField(
                value = viewModel.chatImageModel,
                onValueChange = { viewModel.chatImageModel = it },
                label = { Text("聊天生图模型名称") },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("例如: gpt-4o-image") },
                supportingText = { Text("在对话中调用AI生图能力时使用的模型") }
            )

            OutlinedTextField(
                value = viewModel.chatSystemPrompt,
                onValueChange = { viewModel.chatSystemPrompt = it },
                label = { Text("系统提示词 (可选)") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2,
                maxLines = 4,
                placeholder = { Text("例如: 你是一个有用的AI助手。") }
            )

            Divider(modifier = Modifier.padding(vertical = 8.dp))

            Text(
                "视频设置",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )

            OutlinedTextField(
                value = viewModel.videoModel,
                onValueChange = { viewModel.videoModel = it },
                label = { Text("视频模型名称") },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("例如: video-gen-v1") }
            )

            Button(
                onClick = { viewModel.saveSettings(onSaved = onBack) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("保存设置")
            }
            
            OutlinedButton(
                onClick = onNavigateToTaskTracker,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("手动查询任务状态 (Task ID)")
            }
        }
    }
}
