package com.bltcy.aiart.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import coil.compose.AsyncImage
import com.bltcy.aiart.data.*
import com.bltcy.aiart.ui.components.MarkdownText
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*
import javax.inject.Inject

// ========== ViewModel ==========

@HiltViewModel
class ChatViewModel @Inject constructor(
    private val chatRepository: ChatRepository,
    private val settingsRepository: SettingsRepository
) : ViewModel() {

    val sessions = chatRepository.getAllSessions()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _currentSessionId = MutableStateFlow<String?>(null)
    val currentSessionId: StateFlow<String?> = _currentSessionId.asStateFlow()

    private val _messages = MutableStateFlow<List<ChatMessageEntity>>(emptyList())
    val messages: StateFlow<List<ChatMessageEntity>> = _messages.asStateFlow()

    private val _streamingText = MutableStateFlow("")
    val streamingText: StateFlow<String> = _streamingText.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _selectedImageUris = MutableStateFlow<List<Uri>>(emptyList())
    val selectedImageUris: StateFlow<List<Uri>> = _selectedImageUris.asStateFlow()

    private val _selectedFileUris = MutableStateFlow<List<Uri>>(emptyList())
    val selectedFileUris: StateFlow<List<Uri>> = _selectedFileUris.asStateFlow()

    private val _isDrawerOpen = MutableStateFlow(false)
    val isDrawerOpen: StateFlow<Boolean> = _isDrawerOpen.asStateFlow()

    private val _useImageModel = MutableStateFlow(false)
    val useImageModel: StateFlow<Boolean> = _useImageModel.asStateFlow()

    private var streamJob: Job? = null
    private var messageCollectionJob: Job? = null

    init {
        // 自动创建或选择第一个会话
        viewModelScope.launch {
            // 直接从 Room 数据库查询，避免 stateIn 的 emptyList() 初始值误判
            val list = chatRepository.getAllSessions().first()
            if (list.isEmpty()) {
                val newId = chatRepository.createSession()
                switchSession(newId)
            } else {
                switchSession(list.first().id)
            }
        }
    }

    fun switchSession(sessionId: String) {
        _currentSessionId.value = sessionId
        _streamingText.value = ""
        _selectedImageUris.value = emptyList()
        _selectedFileUris.value = emptyList()

        // 取消旧的消息收集
        messageCollectionJob?.cancel()
        messageCollectionJob = viewModelScope.launch {
            chatRepository.getMessages(sessionId).collect { msgs ->
                _messages.value = msgs
            }
        }
    }

    fun createNewSession() {
        viewModelScope.launch {
            val newId = chatRepository.createSession()
            switchSession(newId)
            _isDrawerOpen.value = false
        }
    }

    fun deleteSession(sessionId: String) {
        viewModelScope.launch {
            chatRepository.deleteSession(sessionId)
            // 如果删除的是当前会话，切换到其他会话或创建新会话
            if (_currentSessionId.value == sessionId) {
                val remaining = sessions.value.filter { it.id != sessionId }
                if (remaining.isNotEmpty()) {
                    switchSession(remaining.first().id)
                } else {
                    val newId = chatRepository.createSession()
                    switchSession(newId)
                }
            }
        }
    }

    fun sendMessage(text: String) {
        val sessionId = _currentSessionId.value ?: return
        if (text.isBlank() && _selectedImageUris.value.isEmpty() && _selectedFileUris.value.isEmpty()) return

        val imageUris = _selectedImageUris.value.toList()
        val fileUris = _selectedFileUris.value.toList()

        // 清空附件
        _selectedImageUris.value = emptyList()
        _selectedFileUris.value = emptyList()

        _isLoading.value = true
        _streamingText.value = ""

        streamJob = viewModelScope.launch {
            chatRepository.sendMessage(sessionId, text, imageUris, fileUris, useImageModel = _useImageModel.value)
                .collect { event -> handleStreamEvent(event) }
        }
    }

    fun stopGeneration() {
        streamJob?.cancel()
        _isLoading.value = false
        _streamingText.value = ""
    }

    fun addImageUri(uri: Uri) {
        _selectedImageUris.value = _selectedImageUris.value + uri
    }

    fun addImageUris(uris: List<Uri>) {
        _selectedImageUris.value = _selectedImageUris.value + uris
    }

    fun removeImageUri(uri: Uri) {
        _selectedImageUris.value = _selectedImageUris.value - uri
    }

    fun addFileUri(uri: Uri) {
        _selectedFileUris.value = _selectedFileUris.value + uri
    }

    fun removeFileUri(uri: Uri) {
        _selectedFileUris.value = _selectedFileUris.value - uri
    }

    fun toggleDrawer() {
        _isDrawerOpen.value = !_isDrawerOpen.value
    }

    fun closeDrawer() {
        _isDrawerOpen.value = false
    }

    fun toggleImageModel() {
        _useImageModel.value = !_useImageModel.value
    }

    // ========== 消息操作 ==========

    fun deleteMessage(messageId: String) {
        viewModelScope.launch {
            chatRepository.deleteMessage(messageId)
        }
    }

    fun retryMessage(message: ChatMessageEntity) {
        val sessionId = _currentSessionId.value ?: return
        if (_isLoading.value) return

        _isLoading.value = true
        _streamingText.value = ""

        streamJob = viewModelScope.launch {
            // 删除该消息及其后续所有消息
            chatRepository.deleteMessagesFrom(sessionId, message.createdAt)

            // 解析已保存的附件
            val imageUris = parseUriList(message.imageUris)
            val fileUris = parseUriList(message.fileUris)

            // 重新发送
            chatRepository.sendMessage(sessionId, message.content, imageUris, fileUris)
                .collect { event -> handleStreamEvent(event) }
        }
    }

    fun regenerateResponse(assistantMessage: ChatMessageEntity) {
        val sessionId = _currentSessionId.value ?: return
        if (_isLoading.value) return

        _isLoading.value = true
        _streamingText.value = ""

        streamJob = viewModelScope.launch {
            // 删除AI回复消息
            chatRepository.deleteMessage(assistantMessage.id)
            // 基于现有历史重新生成回复
            chatRepository.sendMessage(sessionId, "", isRegenerate = true)
                .collect { event -> handleStreamEvent(event) }
        }
    }

    private fun handleStreamEvent(event: StreamEvent) {
        when (event) {
            is StreamEvent.UserMessageSaved -> {}
            is StreamEvent.AssistantMessageCreated -> {}
            is StreamEvent.Delta -> { _streamingText.value = event.accumulatedText }
            is StreamEvent.Done -> { _streamingText.value = ""; _isLoading.value = false }
            is StreamEvent.Error -> { _streamingText.value = ""; _isLoading.value = false }
        }
    }

    private fun parseUriList(json: String?): List<Uri> {
        if (json.isNullOrBlank()) return emptyList()
        return try {
            val strs: List<String> = Gson().fromJson(json, object : TypeToken<List<String>>() {}.type)
            strs.map { Uri.parse(it) }
        } catch (_: Exception) { emptyList() }
    }
}

// ========== Chat Screen ==========

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(viewModel: ChatViewModel = hiltViewModel()) {
    val sessions by viewModel.sessions.collectAsState()
    val currentSessionId by viewModel.currentSessionId.collectAsState()
    val messages by viewModel.messages.collectAsState()
    val streamingText by viewModel.streamingText.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()
    val selectedImageUris by viewModel.selectedImageUris.collectAsState()
    val selectedFileUris by viewModel.selectedFileUris.collectAsState()
    val isDrawerOpen by viewModel.isDrawerOpen.collectAsState()
    val useImageModel by viewModel.useImageModel.collectAsState()

    val drawerState = rememberDrawerState(
        initialValue = if (isDrawerOpen) DrawerValue.Open else DrawerValue.Closed
    )

    // 同步 drawer 状态
    LaunchedEffect(isDrawerOpen) {
        if (isDrawerOpen) drawerState.open() else drawerState.close()
    }
    LaunchedEffect(drawerState.currentValue) {
        if (drawerState.currentValue == DrawerValue.Closed) viewModel.closeDrawer()
    }

    val currentSession = sessions.find { it.id == currentSessionId }

    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = true,
        drawerContent = {
            SessionDrawerContent(
                sessions = sessions,
                currentSessionId = currentSessionId,
                onSessionClick = { viewModel.switchSession(it); viewModel.closeDrawer() },
                onDeleteSession = { viewModel.deleteSession(it) },
                onNewSession = { viewModel.createNewSession() }
            )
        }
    ) {
        Scaffold(
            contentWindowInsets = WindowInsets(0),
            topBar = {
                ChatTopBar(
                    title = currentSession?.title ?: "新对话",
                    useImageModel = useImageModel,
                    onMenuClick = { viewModel.toggleDrawer() },
                    onNewChat = { viewModel.createNewSession() },
                    onToggleImageModel = { viewModel.toggleImageModel() }
                )
            }
        ) { paddingValues ->
            val focusManager = LocalFocusManager.current
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .clickable(
                        indication = null,
                        interactionSource = remember { MutableInteractionSource() }
                    ) {
                        focusManager.clearFocus()
                    }
            ) {
                // 消息列表
                Box(modifier = Modifier.weight(1f)) {
                    if (messages.isEmpty() && !isLoading) {
                        EmptyChatPlaceholder()
                    } else {
                        MessageList(
                            messages = messages,
                            streamingTextProvider = { streamingText },
                            isLoading = isLoading,
                            modifier = Modifier.fillMaxSize(),
                            onRetryMessage = { viewModel.retryMessage(it) },
                            onRegenerateResponse = { viewModel.regenerateResponse(it) },
                            onDeleteMessage = { viewModel.deleteMessage(it.id) }
                        )
                    }
                }

                // 生图模式提示条
                AnimatedVisibility(visible = useImageModel) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                Icons.Default.Brush,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                "🎨 生图模式已开启 — AI 将生成图片",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                }

                // 附件预览
                AttachmentPreview(
                    imageUris = selectedImageUris,
                    fileUris = selectedFileUris,
                    onRemoveImage = { viewModel.removeImageUri(it) },
                    onRemoveFile = { viewModel.removeFileUri(it) }
                )

                // 输入区域
                ChatInputBar(
                    isLoading = isLoading,
                    hasAttachments = selectedImageUris.isNotEmpty() || selectedFileUris.isNotEmpty(),
                    onSend = { viewModel.sendMessage(it) },
                    onStop = { viewModel.stopGeneration() },
                    onImagesSelected = { viewModel.addImageUris(it) },
                    onFileSelected = { viewModel.addFileUri(it) }
                )
            }
        }
    }
}

// ========== Top Bar ==========

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChatTopBar(
    title: String,
    useImageModel: Boolean = false,
    onMenuClick: () -> Unit,
    onNewChat: () -> Unit,
    onToggleImageModel: () -> Unit = {}
) {
    TopAppBar(
        modifier = Modifier.padding(top = 18.dp),
        title = {
            Text(
                text = title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                fontWeight = FontWeight.SemiBold
            )
        },
        navigationIcon = {
            IconButton(onClick = onMenuClick) {
                Icon(Icons.Default.Menu, contentDescription = "会话列表")
            }
        },
        actions = {
            // 生图模式切换按钮
            IconButton(onClick = onToggleImageModel) {
                Icon(
                    if (useImageModel) Icons.Default.Brush else Icons.Outlined.Brush,
                    contentDescription = if (useImageModel) "切换为文字对话" else "切换为生图模式",
                    tint = if (useImageModel) MaterialTheme.colorScheme.primary
                           else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onNewChat) {
                Icon(Icons.Default.Add, contentDescription = "新对话")
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        windowInsets = WindowInsets(0)
    )
}

// ========== Session Drawer ==========

@Composable
private fun SessionDrawerContent(
    sessions: List<ChatSessionEntity>,
    currentSessionId: String?,
    onSessionClick: (String) -> Unit,
    onDeleteSession: (String) -> Unit,
    onNewSession: () -> Unit
) {
    ModalDrawerSheet(
        modifier = Modifier.width(280.dp),
        windowInsets = WindowInsets(0)
    ) {
        Spacer(modifier = Modifier.height(24.dp))

        // 标题
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "对话列表",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            FilledTonalButton(
                onClick = onNewSession,
                contentPadding = PaddingValues(horizontal = 12.dp)
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("新对话", fontSize = 13.sp)
            }
        }

        Divider(modifier = Modifier.padding(vertical = 6.dp))

        if (sessions.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("暂无对话", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        // 按时间分组
        val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
        val today = dateFormat.format(Date())
        val yesterday = dateFormat.format(Date(System.currentTimeMillis() - 86400000))

        val grouped = sessions.groupBy { session ->
            val date = dateFormat.format(Date(session.updatedAt))
            when (date) {
                today -> "今天"
                yesterday -> "昨天"
                else -> date
            }
        }

        LazyColumn(modifier = Modifier.weight(1f)) {
            grouped.forEach { (dateLabel, sessionsInGroup) ->
                item {
                    Text(
                        text = dateLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
                items(sessionsInGroup, key = { it.id }) { session ->
                    SessionItem(
                        session = session,
                        isSelected = session.id == currentSessionId,
                        onClick = { onSessionClick(session.id) },
                        onDelete = { onDeleteSession(session.id) }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SessionItem(
    session: ChatSessionEntity,
    isSelected: Boolean,
    onClick: () -> Unit,
    onDelete: () -> Unit
) {
    var showDeleteDialog by remember { mutableStateOf(false) }

    NavigationDrawerItem(
        label = {
            Text(
                session.title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                fontSize = 14.sp
            )
        },
        selected = isSelected,
        onClick = onClick,
        icon = {
            Icon(Icons.Outlined.ChatBubbleOutline, contentDescription = null, modifier = Modifier.size(20.dp))
        },
        badge = {
            IconButton(
                onClick = { showDeleteDialog = true },
                modifier = Modifier.size(24.dp)
            ) {
                Icon(
                    Icons.Outlined.Delete,
                    contentDescription = "删除",
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        modifier = Modifier.padding(horizontal = 8.dp)
    )

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text("删除对话") },
            text = { Text("确定要删除「${session.title}」吗？此操作不可撤销。") },
            confirmButton = {
                TextButton(onClick = { onDelete(); showDeleteDialog = false }) {
                    Text("删除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) {
                    Text("取消")
                }
            }
        )
    }
}

// ========== Empty Placeholder ==========

@Composable
private fun EmptyChatPlaceholder() {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(32.dp)
        ) {
            Icon(
                Icons.Outlined.AutoAwesome,
                contentDescription = null,
                modifier = Modifier.size(48.dp),
                tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                "AI 对话助手",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f)
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                "发送消息开始对话\n支持文字、图片和文件",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                lineHeight = 22.sp
            )
        }
    }
}

// ========== Message List ==========

@Composable
private fun MessageList(
    messages: List<ChatMessageEntity>,
    streamingTextProvider: () -> String,
    isLoading: Boolean,
    modifier: Modifier = Modifier,
    onRetryMessage: (ChatMessageEntity) -> Unit = {},
    onRegenerateResponse: (ChatMessageEntity) -> Unit = {},
    onDeleteMessage: (ChatMessageEntity) -> Unit = {}
) {
    val listState = rememberLazyListState()
    val gson = remember { Gson() }

    // 预计算最后一条 assistant 消息的 id
    val lastAssistantId = remember(messages) {
        messages.lastOrNull { it.role == "assistant" }?.id
    }

    // 新消息到达时用动画滚动
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.size - 1)
        }
    }

    // 保持 messages.size 最新，供 LaunchedEffect(Unit) 内部使用
    val currentMessagesSize by rememberUpdatedState(messages.size)

    // 流式输出时节流自动滚动：通过 snapshotFlow 监听，每 200ms 最多滚动一次
    LaunchedEffect(Unit) {
        var lastScrollTime = 0L
        snapshotFlow { streamingTextProvider().length }
            .distinctUntilChanged()
            .collect { len ->
                if (len > 0 && currentMessagesSize > 0) {
                    val now = System.currentTimeMillis()
                    if (now - lastScrollTime >= 200) {
                        val layoutInfo = listState.layoutInfo
                        val lastVisible = layoutInfo.visibleItemsInfo.lastOrNull()
                        if (lastVisible != null && lastVisible.index >= layoutInfo.totalItemsCount - 2) {
                            listState.scrollToItem(currentMessagesSize - 1)
                            lastScrollTime = now
                        }
                    }
                }
            }
    }

    LazyColumn(
        state = listState,
        modifier = modifier.padding(horizontal = 10.dp),
        contentPadding = PaddingValues(vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        items(messages, key = { it.id }) { message ->
            val isThisLastAssistant = message.id == lastAssistantId

            // 仅最后一条 assistant 消息读取 streamingText，
            // 其余消息不订阅此 State，避免无关项重组
            val displayContent = if (isThisLastAssistant && message.isStreaming) {
                val st = streamingTextProvider()
                if (st.isNotEmpty()) st else message.content
            } else {
                message.content
            }

            MessageBubble(
                message = message,
                displayContent = displayContent,
                isStreaming = isThisLastAssistant && isLoading,
                gson = gson,
                onRetry = { onRetryMessage(message) },
                onRegenerate = { onRegenerateResponse(message) },
                onDelete = { onDeleteMessage(message) }
            )
        }

        // 加载指示器（当AI正在输入但还没有创建消息时）
        if (isLoading && messages.lastOrNull()?.role != "assistant") {
            item {
                TypingIndicator()
            }
        }
    }
}

// ========== Message Bubble ==========

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageBubble(
    message: ChatMessageEntity,
    displayContent: String,
    isStreaming: Boolean,
    gson: Gson,
    onRetry: () -> Unit = {},
    onRegenerate: () -> Unit = {},
    onDelete: () -> Unit = {}
) {
    val isUser = message.role == "user"
    var showMenu by remember { mutableStateOf(false) }
    val clipboardManager = LocalClipboardManager.current

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start
    ) {
        // 用户消息的附件图片
        if (isUser && !message.imageUris.isNullOrBlank()) {
            val uris: List<String> = try {
                gson.fromJson(message.imageUris, object : TypeToken<List<String>>() {}.type)
            } catch (_: Exception) { emptyList() }

            if (uris.isNotEmpty()) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(bottom = 4.dp)
                ) {
                    items(uris) { uriStr ->
                        AsyncImage(
                            model = Uri.parse(uriStr),
                            contentDescription = "附件图片",
                            modifier = Modifier
                                .size(80.dp)
                                .clip(RoundedCornerShape(8.dp)),
                            contentScale = ContentScale.Crop
                        )
                    }
                }
            }
        }

        // 用户消息的文件附件指示
        if (isUser && !message.fileUris.isNullOrBlank()) {
            val fileUriStrs: List<String> = try {
                gson.fromJson(message.fileUris, object : TypeToken<List<String>>() {}.type)
            } catch (_: Exception) { emptyList() }

            if (fileUriStrs.isNotEmpty()) {
                val context = LocalContext.current
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(bottom = 4.dp)
                ) {
                    items(fileUriStrs) { uriStr ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Default.InsertDriveFile,
                                    contentDescription = null,
                                    modifier = Modifier.size(14.dp),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    FileUtils.getFileName(context, Uri.parse(uriStr)),
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.widthIn(max = 100.dp),
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }
        }

        // 消息气泡（支持长按菜单）
        Box {
            Surface(
                shape = RoundedCornerShape(
                    topStart = 14.dp,
                    topEnd = 14.dp,
                    bottomStart = if (isUser) 14.dp else 4.dp,
                    bottomEnd = if (isUser) 4.dp else 14.dp
                ),
                color = if (isUser) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                },
                modifier = Modifier
                    .widthIn(max = 280.dp)
                    .combinedClickable(
                        onClick = {},
                        onLongClick = { if (!isStreaming) showMenu = true }
                    )
            ) {
                if (displayContent.isNotEmpty()) {
                    if (isUser) {
                        Text(
                            text = displayContent,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            color = MaterialTheme.colorScheme.onPrimary,
                            fontSize = 14.sp,
                            lineHeight = 20.sp
                        )
                    } else {
                        Box(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                            if (isStreaming) {
                                // 流式输出时用简单 Text，跳过昂贵的 Markdown 解析
                                Text(
                                    text = displayContent,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontSize = 14.sp,
                                    lineHeight = 20.sp
                                )
                            } else {
                                MarkdownText(
                                    text = displayContent,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontSize = 14.sp
                                )
                            }
                        }
                    }
                } else if (isStreaming) {
                    // 正在等待首个 token
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            "思考中...",
                            fontSize = 14.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // 长按弹出菜单
            DropdownMenu(
                expanded = showMenu,
                onDismissRequest = { showMenu = false }
            ) {
                if (isUser) {
                    DropdownMenuItem(
                        text = { Text("重试") },
                        onClick = { showMenu = false; onRetry() },
                        leadingIcon = { Icon(Icons.Default.Refresh, contentDescription = null) }
                    )
                } else {
                    DropdownMenuItem(
                        text = { Text("重新生成") },
                        onClick = { showMenu = false; onRegenerate() },
                        leadingIcon = { Icon(Icons.Default.Refresh, contentDescription = null) }
                    )
                }
                DropdownMenuItem(
                    text = { Text("复制") },
                    onClick = {
                        showMenu = false
                        clipboardManager.setText(AnnotatedString(displayContent))
                    },
                    leadingIcon = { Icon(Icons.Default.ContentCopy, contentDescription = null) }
                )
                DropdownMenuItem(
                    text = { Text("删除", color = MaterialTheme.colorScheme.error) },
                    onClick = { showMenu = false; onDelete() },
                    leadingIcon = {
                        Icon(
                            Icons.Default.Delete,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                )
            }
        }

        // 时间戳
        Text(
            text = formatTimestamp(message.createdAt),
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
            modifier = Modifier.padding(top = 2.dp, start = 4.dp, end = 4.dp)
        )
    }
}

@Composable
private fun TypingIndicator() {
    Row(
        modifier = Modifier.padding(start = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
        ) {
            Row(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    "AI 正在思考...",
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

// ========== Attachment Preview ==========

@Composable
private fun AttachmentPreview(
    imageUris: List<Uri>,
    fileUris: List<Uri>,
    onRemoveImage: (Uri) -> Unit,
    onRemoveFile: (Uri) -> Unit
) {
    val context = LocalContext.current

    if (imageUris.isEmpty() && fileUris.isEmpty()) return

    LazyRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // 图片附件
        items(imageUris) { uri ->
            Box {
                AsyncImage(
                    model = uri,
                    contentDescription = "选中图片",
                    modifier = Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(8.dp)),
                    contentScale = ContentScale.Crop
                )
                // 删除按钮
                IconButton(
                    onClick = { onRemoveImage(uri) },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(20.dp)
                        .background(Color.Black.copy(alpha = 0.5f), CircleShape)
                ) {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = "移除",
                        modifier = Modifier.size(12.dp),
                        tint = Color.White
                    )
                }
            }
        }

        // 文件附件
        items(fileUris) { uri ->
            val fileName = FileUtils.getFileName(context, uri)
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.height(56.dp)
            ) {
                Row(
                    modifier = Modifier.padding(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        Icons.Default.InsertDriveFile,
                        contentDescription = null,
                        modifier = Modifier.size(24.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = fileName,
                        fontSize = 12.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 100.dp)
                    )
                    IconButton(
                        onClick = { onRemoveFile(uri) },
                        modifier = Modifier.size(20.dp)
                    ) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = "移除",
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
        }
    }
}

// ========== Input Bar ==========

@Composable
private fun ChatInputBar(
    isLoading: Boolean,
    hasAttachments: Boolean = false,
    onSend: (String) -> Unit,
    onStop: () -> Unit,
    onImagesSelected: (List<Uri>) -> Unit,
    onFileSelected: (Uri) -> Unit
) {
    var inputText by remember { mutableStateOf("") }
    var showAttachMenu by remember { mutableStateOf(false) }
    val canSend = inputText.isNotBlank() || hasAttachments

    // 图片选择器
    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 5),
        onResult = { uris -> if (uris.isNotEmpty()) onImagesSelected(uris) }
    )

    // 文件选择器
    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri -> if (uri != null) onFileSelected(uri) }
    )

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shadowElevation = 4.dp,
        color = MaterialTheme.colorScheme.surface
    ) {
        Column {
            // 附件菜单
            AnimatedVisibility(visible = showAttachMenu) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    AttachOptionChip(
                        icon = Icons.Default.Image,
                        label = "图片",
                        onClick = {
                            imagePickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                            showAttachMenu = false
                        }
                    )
                    AttachOptionChip(
                        icon = Icons.Default.InsertDriveFile,
                        label = "文件",
                        onClick = {
                            filePickerLauncher.launch(arrayOf("*/*"))
                            showAttachMenu = false
                        }
                    )
                }
            }

            // 输入行
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // 附件按钮
                IconButton(
                    onClick = { showAttachMenu = !showAttachMenu },
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        if (showAttachMenu) Icons.Default.Close else Icons.Default.AttachFile,
                        contentDescription = "附件",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }

                // 输入框
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 38.dp, max = 110.dp),
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                ) {
                    BasicTextField(
                        value = inputText,
                        onValueChange = { inputText = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 9.dp),
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = 15.sp
                        ),
                        maxLines = 4,
                        decorationBox = { innerTextField ->
                            Box {
                                if (inputText.isEmpty()) {
                                    Text(
                                        "输入消息...",
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                        fontSize = 15.sp
                                    )
                                }
                                innerTextField()
                            }
                        }
                    )
                }

                // 发送/停止按钮
                if (isLoading) {
                    IconButton(
                        onClick = onStop,
                        modifier = Modifier
                            .size(36.dp)
                            .background(
                                color = MaterialTheme.colorScheme.error,
                                shape = CircleShape
                            )
                    ) {
                        Icon(
                            Icons.Default.Stop,
                            contentDescription = "停止",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                } else {
                    IconButton(
                        onClick = {
                            if (canSend) {
                                onSend(inputText)
                                inputText = ""
                            }
                        },
                        enabled = canSend,
                        modifier = Modifier
                            .size(36.dp)
                            .background(
                                color = if (canSend)
                                    MaterialTheme.colorScheme.primary
                                else
                                    MaterialTheme.colorScheme.surfaceVariant,
                                shape = CircleShape
                            )
                    ) {
                        Icon(
                            Icons.Default.Send,
                            contentDescription = "发送",
                            tint = if (canSend) Color.White
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AttachOptionChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit
) {
    AssistChip(
        onClick = onClick,
        label = { Text(label, fontSize = 13.sp) },
        leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp)) },
        shape = RoundedCornerShape(20.dp)
    )
}

// ========== Utility ==========

private fun formatTimestamp(timestamp: Long): String {
    val sdf = SimpleDateFormat("HH:mm", Locale.getDefault())
    return sdf.format(Date(timestamp))
}
