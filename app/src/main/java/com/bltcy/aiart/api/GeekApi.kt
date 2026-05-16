package com.bltcy.aiart.api

import com.google.gson.JsonElement
import okhttp3.ResponseBody
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Streaming

interface GeekApi {
    @POST("v1/images/generations")
    suspend fun createImageGeneration(
        @Header("Authorization") authHeader: String,
        @Body request: GeekImageGenerationRequest
    ): JsonElement

    @Streaming
    @POST("v1/chat/completions")
    suspend fun chatCompletionsStream(
        @Header("Authorization") authHeader: String,
        @Body request: ChatRequest
    ): ResponseBody

    @POST("v1/chat/completions")
    suspend fun chatCompletions(
        @Header("Authorization") authHeader: String,
        @Body request: ChatRequest
    ): JsonElement

    @POST("v1/videos")
    suspend fun createVideo(
        @Header("Authorization") authHeader: String,
        @Body request: GeekVideoGenerateRequest
    ): JsonElement

    @GET("v1/videos/{id}")
    suspend fun getVideo(
        @Header("Authorization") authHeader: String,
        @Path("id") id: String
    ): JsonElement
}