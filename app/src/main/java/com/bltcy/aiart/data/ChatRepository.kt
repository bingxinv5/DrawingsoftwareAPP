package com.bltcy.aiart.data

import android.content.Context
import android.net.Uri
import android.util.Log
import com.bltcy.aiart.api.*
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.UUID
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.RequestBody.Companion.toRequestBody
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ChatRepository @Inject constructor(
    private val api: AiApi,
    private val chatDao: ChatDao,
    private val settings: SettingsRepository,
    @ApplicationContext private val context: Context
) {
    private val gson = Gson()
    private val TAG = "ChatRepository"

    companion object {
        /** 专用于 SSE 流式请求的 OkHttpClient，不带日志拦截器，超长读取超时 */
        val okHttpClientForStreaming: okhttp3.OkHttpClient by lazy {
            okhttp3.OkHttpClient.Builder()
                .retryOnConnectionFailure(true)
                .connectTimeout(60, java.util.concurrent.TimeUnit.SECONDS)
                .readTimeout(600, java.util.concurrent.TimeUnit.SECONDS)
                .writeTimeout(60, java.util.concurrent.TimeUnit.SECONDS)
                .build()
        }
    }

    // ========== Session Management ==========

    suspend fun createSession(): String {
        val chatModel = settings.geekChatModel.first()
        val id = UUID.randomUUID().toString()
        val session = ChatSessionEntity(
            id = id,
            title = "新对话",
            model = chatModel,
            createdAt = System.currentTimeMillis(),
            updatedAt = System.currentTimeMillis()
        )
        chatDao.insertSession(session)
        return id
    }

    fun getAllSessions(): Flow<List<ChatSessionEntity>> = chatDao.getAllSessions()

    suspend fun deleteSession(sessionId: String) {
        chatDao.deleteSession(sessionId)
    }

    suspend fun updateSessionTitle(sessionId: String, title: String) {
        chatDao.updateSessionTitle(sessionId, title)
    }

    fun getMessages(sessionId: String): Flow<List<ChatMessageEntity>> {
        return chatDao.getMessagesBySession(sessionId)
    }

    // ========== Send Message (Streaming) ==========

    /**
     * 发送消息并获取流式 AI 回复
     * @param useImageModel 是否使用生图模型（非流式请求）
     * @return Flow<String> 逐 chunk 返回 AI 回复文本（累积式）
     */
    fun sendMessage(
        sessionId: String,
        userText: String,
        imageUris: List<Uri> = emptyList(),
        fileUris: List<Uri> = emptyList(),
        isRegenerate: Boolean = false,
        useImageModel: Boolean = false
    ): Flow<StreamEvent> = flow {
        // 1. 保存用户消息到 Room（重新生成时跳过）
        if (!isRegenerate) {
            val userMsgId = UUID.randomUUID().toString()
            val imageUrisJson = if (imageUris.isNotEmpty()) {
                gson.toJson(imageUris.map { it.toString() })
            } else null
            val fileUrisJson = if (fileUris.isNotEmpty()) {
                gson.toJson(fileUris.map { it.toString() })
            } else null

            val userMessage = ChatMessageEntity(
                id = userMsgId,
                sessionId = sessionId,
                role = "user",
                content = userText,
                imageUris = imageUrisJson,
                fileUris = fileUrisJson
            )
            chatDao.insertMessage(userMessage)

            // 自动更新会话标题（如果是第一条消息）
            val msgCount = chatDao.getMessageCount(sessionId)
            if (msgCount <= 1) {
                val title = if (userText.length > 20) userText.take(20) + "..." else userText
                chatDao.updateSessionTitle(sessionId, title)
            }
            chatDao.updateSessionUpdatedAt(sessionId)

            emit(StreamEvent.UserMessageSaved)
        }

        // 2. 构造请求消息列表（含上下文历史）
        val chatModel = settings.geekChatModel.first()
        val systemPrompt = settings.chatSystemPrompt.first()

        // 先创建 AI 回复占位消息，让 UI 立即显示"思考中"
        val assistantMsgId = UUID.randomUUID().toString()
        val assistantMsg = ChatMessageEntity(
            id = assistantMsgId,
            sessionId = sessionId,
            role = "assistant",
            content = "",
            isStreaming = true
        )
        chatDao.insertMessage(assistantMsg)
        emit(StreamEvent.AssistantMessageCreated(assistantMsgId))

        val historyMessages = chatDao.getMessagesBySessionList(sessionId)
            .filter { it.id != assistantMsgId } // 排除刚创建的空占位消息
        val apiMessages = mutableListOf<ChatMessage>()

        // 添加系统提示词
        if (systemPrompt.isNotBlank()) {
            apiMessages.add(ChatMessage(role = "system", content = systemPrompt))
        }

        // 添加历史消息（图片/文件只对最近一条用户消息做编码，历史附件仅发文字描述）
        val lastUserMsgIndex = historyMessages.indexOfLast { it.role == "user" }
        for ((index, msg) in historyMessages.withIndex()) {
            val hasImages = !msg.imageUris.isNullOrBlank()
            val hasFiles = !msg.fileUris.isNullOrBlank()
            val isLatestUserMsg = msg.role == "user" && index == lastUserMsgIndex

            if (msg.role == "user" && (hasImages || hasFiles) && isLatestUserMsg) {
                // 最近一条用户消息携带完整的图片/文件内容
                val contentParts = mutableListOf<Map<String, Any>>()
                contentParts.add(mapOf("type" to "text", "text" to msg.content))

                // 处理图片
                if (hasImages) {
                    val uris: List<String> = try {
                        gson.fromJson(msg.imageUris, object : TypeToken<List<String>>() {}.type)
                    } catch (_: Exception) { emptyList() }

                    for (uriStr in uris) {
                        val b64 = FileUtils.imageUriToBase64(context, Uri.parse(uriStr))
                        if (b64 != null) {
                            contentParts.add(mapOf(
                                "type" to "image_url",
                                "image_url" to mapOf("url" to b64)
                            ))
                        }
                    }
                }

                // 处理文件
                if (hasFiles) {
                    val fileUriStrs: List<String> = try {
                        gson.fromJson(msg.fileUris, object : TypeToken<List<String>>() {}.type)
                    } catch (_: Exception) { emptyList() }

                    for (uriStr in fileUriStrs) {
                        val uri = Uri.parse(uriStr)
                        val fileName = FileUtils.getFileName(context, uri)
                        val mime = FileUtils.getFileMimeType(context, uri)

                        if (mime.startsWith("image/")) {
                            // 通过文件选择器选中的图片，按图片处理
                            val b64 = FileUtils.imageUriToBase64(context, uri)
                            if (b64 != null) {
                                contentParts.add(mapOf(
                                    "type" to "image_url",
                                    "image_url" to mapOf("url" to b64)
                                ))
                            }
                        } else if (FileUtils.isTextBasedFile(mime)) {
                            // 文本类文件：读取内容
                            val textContent = FileUtils.readFileAsText(context, uri)
                            if (textContent != null) {
                                contentParts.add(mapOf("type" to "text", "text" to "📎 文件「$fileName」内容:\n```\n$textContent\n```"))
                            } else {
                                contentParts.add(mapOf("type" to "text", "text" to "📎 附件: $fileName (无法读取内容)"))
                            }
                        } else {
                            // 二进制文件：标注附件
                            contentParts.add(mapOf("type" to "text", "text" to "📎 附件: $fileName ($mime)"))
                        }
                    }
                }

                apiMessages.add(ChatMessage(role = msg.role, content = contentParts))
            } else if (msg.role == "user" && (hasImages || hasFiles)) {
                // 历史附件消息：只发文字 + 标注
                var note = msg.content
                if (hasImages) note += "\n[用户附带了图片]"
                if (hasFiles) note += "\n[用户附带了文件]"
                apiMessages.add(ChatMessage(role = msg.role, content = note))
            } else {
                apiMessages.add(ChatMessage(role = msg.role, content = msg.content))
            }
        }

        // 2b. 确定使用的模型和是否流式
        val actualModel = if (useImageModel) {
            settings.geekChatImageModel.first()
        } else {
            chatModel
        }
        val isStream = !useImageModel // 生图模型使用非流式

        val request = ChatRequest(
            model = actualModel,
            messages = apiMessages,
            stream = isStream
        )

        // 将 request 手动转为 JSON 以确保 content: Any 正确序列化
        val requestJson = gson.toJson(request)
        Log.d(TAG, "Chat request JSON length: ${requestJson.length}")

        // 3. 调用 API（手动构造 OkHttp 请求以绕过 Gson 反序列化问题）
        val apiKey2 = settings.geekApiKey.first()
        val baseUrl = settings.geekBaseUrl.first()
        val safeBaseUrl = if (baseUrl.endsWith("/")) baseUrl else "$baseUrl/"

        val okHttpRequest = okhttp3.Request.Builder()
            .url("${safeBaseUrl}v1/chat/completions")
            .addHeader("Authorization", "Bearer $apiKey2")
            .addHeader("Content-Type", "application/json")
            .addHeader("Accept", "application/json")
            .post(requestJson.toRequestBody("application/json; charset=utf-8".toMediaTypeOrNull()))
            .build()

        val okClient = com.bltcy.aiart.data.ChatRepository.okHttpClientForStreaming

        try {
            val response = okClient.newCall(okHttpRequest).execute()

            if (!response.isSuccessful) {
                val errorBody = response.body?.string() ?: "HTTP ${response.code}"
                Log.e(TAG, "Chat API error: $errorBody")
                chatDao.updateMessageContent(assistantMsgId, "API 错误 (${response.code}): $errorBody", isStreaming = false)
                emit(StreamEvent.Error("API 错误: ${response.code}"))
                return@flow
            }

            if (!isStream) {
                // ===== 非流式请求（生图模型） =====
                val responseBody = response.body?.string()
                response.close()

                if (responseBody.isNullOrBlank()) {
                    chatDao.updateMessageContent(assistantMsgId, "响应体为空", isStreaming = false)
                    emit(StreamEvent.Error("响应体为空"))
                    return@flow
                }

                Log.d(TAG, "Non-stream response length: ${responseBody.length}")

                try {
                    val jsonObj = gson.fromJson(responseBody, com.google.gson.JsonObject::class.java)
                    val choices = jsonObj.getAsJsonArray("choices")
                    val messageObj = choices?.get(0)?.asJsonObject?.getAsJsonObject("message")
                    val content = messageObj?.get("content")?.asString ?: ""

                    if (content.isNotEmpty()) {
                        chatDao.updateMessageContent(assistantMsgId, content, isStreaming = false)
                        chatDao.updateSessionUpdatedAt(sessionId)
                        emit(StreamEvent.Delta(content))
                        emit(StreamEvent.Done(content))
                    } else {
                        chatDao.updateMessageContent(assistantMsgId, "未收到有效回复", isStreaming = false)
                        emit(StreamEvent.Error("未收到有效回复"))
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Non-stream response parse error", e)
                    chatDao.updateMessageContent(assistantMsgId, "解析响应失败: ${e.message}", isStreaming = false)
                    emit(StreamEvent.Error("解析响应失败: ${e.message}"))
                }
            } else {
                // ===== 流式请求（普通聊天） =====

            val inputStream = response.body?.byteStream()
            if (inputStream == null) {
                chatDao.updateMessageContent(assistantMsgId, "响应体为空", isStreaming = false)
                emit(StreamEvent.Error("响应体为空"))
                return@flow
            }

            val reader = BufferedReader(InputStreamReader(inputStream, "UTF-8"))
            val fullContent = StringBuilder()

            try {
                var line: String?
                while (reader.readLine().also { line = it } != null) {
                    val currentLine = line ?: continue

                    // 跳过空行和SSE注释行
                    if (currentLine.isBlank()) continue
                    if (currentLine.startsWith(":")) continue
                    if (!currentLine.startsWith("data:")) continue

                    val data = currentLine.removePrefix("data:").trim()
                    if (data == "[DONE]") break
                    if (data.isEmpty()) continue

                    try {
                        val chunk = gson.fromJson(data, ChatCompletionChunk::class.java)
                        val deltaContent = chunk?.choices?.firstOrNull()?.delta?.content
                        if (deltaContent != null) {
                            fullContent.append(deltaContent)
                            emit(StreamEvent.Delta(fullContent.toString()))
                        }

                        val finishReason = chunk?.choices?.firstOrNull()?.finishReason
                        if (finishReason != null) break
                    } catch (e: Exception) {
                        Log.w(TAG, "SSE chunk parse error: $data", e)
                    }
                }
            } catch (e: java.net.SocketException) {
                Log.w(TAG, "流式读取中连接中断，已累积 ${fullContent.length} 字符", e)
                // 不在此处终止，跳出循环后统一处理已累积的内容
            } catch (e: java.io.IOException) {
                Log.w(TAG, "流式读取中IO异常，已累积 ${fullContent.length} 字符", e)
            } finally {
                try { reader.close() } catch (_: Exception) {}
                try { response.close() } catch (_: Exception) {}
            }

            if (fullContent.isNotEmpty()) {
                // 有已累积内容 — 保存已获取的部分（即使连接中途断开）
                chatDao.updateMessageContent(assistantMsgId, fullContent.toString(), isStreaming = false)
                chatDao.updateSessionUpdatedAt(sessionId)
                emit(StreamEvent.Done(fullContent.toString()))
            } else {
                // 完全没有内容 — 尝试重试一次
                Log.d(TAG, "流式读取无内容，尝试重试...")
                try {
                    kotlinx.coroutines.delay(1500)

                    val retryResponse = okClient.newCall(okHttpRequest).execute()
                    if (retryResponse.isSuccessful) {
                        val retryStream = retryResponse.body?.byteStream()
                        if (retryStream != null) {
                            val retryReader = BufferedReader(InputStreamReader(retryStream, "UTF-8"))
                            val retryContent = StringBuilder()
                            try {
                                var retryLine: String?
                                while (retryReader.readLine().also { retryLine = it } != null) {
                                    val cur = retryLine ?: continue
                                    if (cur.isBlank() || cur.startsWith(":") || !cur.startsWith("data:")) continue
                                    val d = cur.removePrefix("data:").trim()
                                    if (d == "[DONE]") break
                                    if (d.isEmpty()) continue
                                    try {
                                        val chunk = gson.fromJson(d, ChatCompletionChunk::class.java)
                                        val dc = chunk?.choices?.firstOrNull()?.delta?.content
                                        if (dc != null) {
                                            retryContent.append(dc)
                                            emit(StreamEvent.Delta(retryContent.toString()))
                                        }
                                        if (chunk?.choices?.firstOrNull()?.finishReason != null) break
                                    } catch (_: Exception) {}
                                }
                            } finally {
                                try { retryReader.close() } catch (_: Exception) {}
                                try { retryResponse.close() } catch (_: Exception) {}
                            }

                            if (retryContent.isNotEmpty()) {
                                chatDao.updateMessageContent(assistantMsgId, retryContent.toString(), isStreaming = false)
                                chatDao.updateSessionUpdatedAt(sessionId)
                                emit(StreamEvent.Done(retryContent.toString()))
                            } else {
                                chatDao.updateMessageContent(assistantMsgId, "连接中断，未收到回复，请重试", isStreaming = false)
                                emit(StreamEvent.Error("连接中断，未收到回复"))
                            }
                        } else {
                            retryResponse.close()
                            chatDao.updateMessageContent(assistantMsgId, "重试失败：响应体为空", isStreaming = false)
                            emit(StreamEvent.Error("重试失败"))
                        }
                    } else {
                        val errorBody = retryResponse.body?.string() ?: ""
                        retryResponse.close()
                        chatDao.updateMessageContent(assistantMsgId, "重试失败 (${retryResponse.code})", isStreaming = false)
                        emit(StreamEvent.Error("重试失败: ${retryResponse.code}"))
                    }
                } catch (retryEx: Exception) {
                    Log.e(TAG, "重试也失败", retryEx)
                    chatDao.updateMessageContent(assistantMsgId, "网络连接中断，请检查网络后重试", isStreaming = false)
                    emit(StreamEvent.Error("网络连接中断"))
                }
            }

            } // end else (stream)
        } catch (e: java.net.SocketException) {
            Log.w(TAG, "请求阶段连接中断，尝试重试", e)
            try {
                kotlinx.coroutines.delay(2000)
                val retryResponse = okClient.newCall(okHttpRequest).execute()
                if (retryResponse.isSuccessful) {
                    val retryStream = retryResponse.body?.byteStream()
                    if (retryStream != null) {
                        val retryReader = BufferedReader(InputStreamReader(retryStream, "UTF-8"))
                        val retryContent = StringBuilder()
                        try {
                            var retryLine: String?
                            while (retryReader.readLine().also { retryLine = it } != null) {
                                val cur = retryLine ?: continue
                                if (cur.isBlank() || cur.startsWith(":") || !cur.startsWith("data:")) continue
                                val d = cur.removePrefix("data:").trim()
                                if (d == "[DONE]") break
                                if (d.isEmpty()) continue
                                try {
                                    val chunk = gson.fromJson(d, ChatCompletionChunk::class.java)
                                    val dc = chunk?.choices?.firstOrNull()?.delta?.content
                                    if (dc != null) { retryContent.append(dc); emit(StreamEvent.Delta(retryContent.toString())) }
                                    if (chunk?.choices?.firstOrNull()?.finishReason != null) break
                                } catch (_: Exception) {}
                            }
                        } finally {
                            try { retryReader.close() } catch (_: Exception) {}
                            try { retryResponse.close() } catch (_: Exception) {}
                        }
                        if (retryContent.isNotEmpty()) {
                            chatDao.updateMessageContent(assistantMsgId, retryContent.toString(), isStreaming = false)
                            chatDao.updateSessionUpdatedAt(sessionId)
                            emit(StreamEvent.Done(retryContent.toString()))
                        } else {
                            chatDao.updateMessageContent(assistantMsgId, "网络连接中断，请重试", isStreaming = false)
                            emit(StreamEvent.Error("网络连接中断"))
                        }
                    } else {
                        retryResponse.close()
                        chatDao.updateMessageContent(assistantMsgId, "网络连接中断，请重试", isStreaming = false)
                        emit(StreamEvent.Error("网络连接中断"))
                    }
                } else {
                    retryResponse.close()
                    chatDao.updateMessageContent(assistantMsgId, "网络连接中断，重试失败", isStreaming = false)
                    emit(StreamEvent.Error("网络连接中断"))
                }
            } catch (retryEx: Exception) {
                Log.e(TAG, "重试也失败", retryEx)
                chatDao.updateMessageContent(assistantMsgId, "网络连接中断，请检查网络后重试", isStreaming = false)
                emit(StreamEvent.Error("网络连接中断"))
            }
        } catch (e: java.io.IOException) {
            Log.w(TAG, "网络异常", e)
            val errorMsg = "网络异常: ${e.message ?: "请检查网络连接"}"
            chatDao.updateMessageContent(assistantMsgId, errorMsg, isStreaming = false)
            emit(StreamEvent.Error(errorMsg))
        } catch (e: Exception) {
            Log.e(TAG, "Chat stream error", e)
            val errorMsg = "请求失败: ${e.message ?: "未知错误"}"
            chatDao.updateMessageContent(assistantMsgId, errorMsg, isStreaming = false)
            emit(StreamEvent.Error(errorMsg))
        }
    }.flowOn(Dispatchers.IO)

    // ========== Message Management ==========

    suspend fun deleteMessage(messageId: String) {
        chatDao.deleteMessageById(messageId)
    }

    suspend fun deleteMessagesFrom(sessionId: String, fromTimestamp: Long) {
        chatDao.deleteMessagesAfter(sessionId, fromTimestamp)
    }
}

/**
 * 流式事件
 */
sealed class StreamEvent {
    object UserMessageSaved : StreamEvent()
    data class AssistantMessageCreated(val messageId: String) : StreamEvent()
    data class Delta(val accumulatedText: String) : StreamEvent()
    data class Done(val fullText: String) : StreamEvent()
    data class Error(val message: String) : StreamEvent()
}
