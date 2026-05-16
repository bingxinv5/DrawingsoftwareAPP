package com.bltcy.aiart.api

import com.google.gson.JsonObject
import com.google.gson.JsonElement
import okhttp3.ResponseBody
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Streaming

interface AiApi {

    @POST("v1/images/generations")
    suspend fun createGeneration(
        @Header("Authorization") authHeader: String,
        @Body request: GenerateRequest
    ): JsonElement

    @GET("v1/images/tasks/{taskId}")
    suspend fun getTaskStatus(
        @Header("Authorization") authHeader: String,
        @Path("taskId") taskId: String
    ): JsonElement

    /**
     * 流式聊天接口 — SSE (Server-Sent Events)
     * 使用 @Streaming 避免 OkHttp 缓冲整个响应体
     */
    @Streaming
    @POST("v1/chat/completions")
    suspend fun chatCompletionsStream(
        @Header("Authorization") authHeader: String,
        @Body request: ChatRequest
    ): ResponseBody

    /**
     * 非流式聊天接口
     */
    @POST("v1/chat/completions")
    suspend fun chatCompletions(
        @Header("Authorization") authHeader: String,
        @Body request: ChatRequest
    ): JsonElement

    // ========== Video Generation (统一格式接口 v2) ==========

    /** 提交视频生成任务 POST /v2/videos/generations */
    @POST("v2/videos/generations")
    suspend fun createVideoGeneration(
        @Header("Authorization") authHeader: String,
        @Body request: VideoGenerateRequest
    ): JsonElement

    /** 查询视频任务状态 GET /v2/videos/generations/{task_id} */
    @GET("v2/videos/generations/{task_id}")
    suspend fun getVideoTaskStatus(
        @Header("Authorization") authHeader: String,
        @Path("task_id") taskId: String
    ): JsonElement
}
