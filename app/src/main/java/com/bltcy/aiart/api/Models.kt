package com.bltcy.aiart.api

import com.google.gson.annotations.SerializedName

data class GenerateRequest(
    @SerializedName("model") val model: String,
    @SerializedName("prompt") val prompt: String,
    @SerializedName("aspect_ratio") val aspectRatio: String? = null,
    @SerializedName("response_format") val responseFormat: String = "url",
    @SerializedName("image") val image: List<String>? = null,
    @SerializedName("image_size") val imageSize: String? = null
)

data class GenerateResponse(
    @SerializedName("task_id") val taskId: String?,
    @SerializedName("status") val status: String?,
    @SerializedName("id") val id: String? = null // Some APIs use "id" instead of "task_id"
)

data class TaskResponse(
    @SerializedName("status") val status: String,
    @SerializedName("images") val images: List<TaskImage>? = null,
    @SerializedName("image") val image: String? = null,
    @SerializedName("error") val error: String? = null
)

data class TaskImage(
    @SerializedName("url") val url: String,
    @SerializedName("b64_json") val b64Json: String?
)

// ========== Chat Models (OpenAI Compatible) ==========

/**
 * 聊天消息内容部分 — 支持多模态 (文本 + 图片)
 */
sealed class ContentPart {
    data class Text(val type: String = "text", val text: String) : ContentPart()
    data class ImageUrl(
        val type: String = "image_url",
        @SerializedName("image_url") val imageUrl: ImageUrlDetail
    ) : ContentPart()
    data class InputAudio(
        val type: String = "input_audio",
        @SerializedName("input_audio") val inputAudio: InputAudioDetail
    ) : ContentPart()
    data class File(
        val type: String = "file",
        val file: FileDetail
    ) : ContentPart()
    data class VideoUrl(
        val type: String = "video_url",
        @SerializedName("video_url") val videoUrl: VideoUrlDetail
    ) : ContentPart()
}

data class ImageUrlDetail(
    val url: String,
    val detail: String = "auto"
)

data class InputAudioDetail(
    val data: String,
    val format: String
)

data class FileDetail(
    val filename: String? = null,
    @SerializedName("file_data") val fileData: String? = null,
    @SerializedName("file_id") val fileId: String? = null
)

data class VideoUrlDetail(
    val url: String
)

/**
 * 聊天消息 — role + content
 * content 可以是纯文本 String 或 List<ContentPart>（多模态）
 */
data class ChatMessage(
    val role: String,  // "system", "user", "assistant"
    val content: Any   // String or List<ContentPart>
)

/**
 * 聊天请求体 — OpenAI /v1/chat/completions 兼容
 */
data class ChatRequest(
    val model: String,
    val messages: List<ChatMessage>,
    val stream: Boolean = true,
    @SerializedName("max_tokens") val maxTokens: Int? = null,
    val temperature: Double? = null,
    @SerializedName("top_p") val topP: Double? = null,
    @SerializedName("n") val count: Int? = null,
    @SerializedName("stream_options") val streamOptions: ChatStreamOptions? = null,
    val stop: Any? = null,
    @SerializedName("max_completion_tokens") val maxCompletionTokens: Int? = null,
    @SerializedName("presence_penalty") val presencePenalty: Double? = null,
    @SerializedName("frequency_penalty") val frequencyPenalty: Double? = null,
    @SerializedName("logit_bias") val logitBias: Map<String, Double>? = null,
    val user: String? = null,
    val tools: List<ChatTool>? = null,
    @SerializedName("tool_choice") val toolChoice: Any? = null,
    @SerializedName("response_format") val responseFormat: ChatResponseFormat? = null,
    val seed: Int? = null,
    @SerializedName("reasoning_effort") val reasoningEffort: String? = null,
    val modalities: List<String>? = null,
    val audio: ChatAudio? = null
)

data class ChatStreamOptions(
    @SerializedName("include_usage") val includeUsage: Boolean? = null
)

data class ChatResponseFormat(
    val type: String,
    @SerializedName("json_schema") val jsonSchema: Map<String, Any>? = null
)

data class ChatTool(
    val type: String,
    val function: ChatToolFunction? = null
)

data class ChatToolFunction(
    val name: String,
    val description: String? = null,
    val parameters: Map<String, Any>? = null
)

data class ChatAudio(
    val voice: String? = null,
    val format: String? = null
)

/**
 * 非流式响应
 */
data class ChatCompletionResponse(
    val id: String?,
    val choices: List<ChatChoice>?,
    val usage: ChatUsage?
)

data class ChatChoice(
    val index: Int,
    val message: ChatMessageResponse?,
    @SerializedName("finish_reason") val finishReason: String?
)

data class ChatMessageResponse(
    val role: String?,
    val content: String?
)

data class ChatUsage(
    @SerializedName("prompt_tokens") val promptTokens: Int?,
    @SerializedName("completion_tokens") val completionTokens: Int?,
    @SerializedName("total_tokens") val totalTokens: Int?
)

/**
 * 流式响应 chunk
 */
data class ChatCompletionChunk(
    val id: String?,
    val choices: List<ChatChunkChoice>?
)

data class ChatChunkChoice(
    val index: Int,
    val delta: ChatDelta?,
    @SerializedName("finish_reason") val finishReason: String?
)

data class ChatDelta(
    val role: String?,
    val content: String?
)

// ========== Video Generation Models (统一格式接口 v2) ==========

/**
 * 统一格式接口请求体
 * POST /v2/videos/generations
 * 文档: 接口会根据传参里是否有 images 字段判断为图生视频
 */
data class VideoGenerateRequest(
    @SerializedName("model") val model: String,
    @SerializedName("prompt") val prompt: String,
    @SerializedName("duration") val duration: Int? = null,             // 视频时长(秒), 如 5
    @SerializedName("size") val size: String? = null,                  // 如 "1280x720", "1920x1080"
    @SerializedName("aspect_ratio") val aspectRatio: String? = null,   // 如 "16:9", "9:16", "1:1"
    @SerializedName("images") val images: List<String>? = null,        // 图生视频: 首帧/尾帧/参考图 URL 或 Base64 列表
    @SerializedName("negative_prompt") val negativePrompt: String? = null,
    @SerializedName("prompt_extend") val promptExtend: Boolean? = null, // 是否启用提示重写
    @SerializedName("watermark") val watermark: Boolean? = null,
    @SerializedName("seed") val seed: Int? = null
)
