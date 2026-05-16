package com.bltcy.aiart.api

import com.google.gson.annotations.SerializedName

data class GeekImageGenerationRequest(
    @SerializedName("model") val model: String,
    @SerializedName("prompt") val prompt: String,
    @SerializedName("n") val count: Int = 1,
    @SerializedName("size") val size: String? = null,
    @SerializedName("quality") val quality: String? = null,
    @SerializedName("response_format") val responseFormat: String = "url",
    @SerializedName("image") val image: List<String>? = null
)

data class GeekVideoGenerateRequest(
    @SerializedName("model") val model: String,
    @SerializedName("prompt") val prompt: String,
    @SerializedName("duration") val duration: Int? = null,
    @SerializedName("seconds") val seconds: Int? = null,
    @SerializedName("size") val size: String? = null,
    @SerializedName("ratio") val ratio: String? = null,
    @SerializedName("resolution") val resolution: String? = null,
    @SerializedName("watermark") val watermark: Boolean? = null,
    @SerializedName("generate_audio") val generateAudio: Boolean? = null,
    @SerializedName("input_reference") val inputReference: String? = null,
    @SerializedName("image") val image: String? = null,
    @SerializedName("image_url") val imageUrl: String? = null,
    @SerializedName("input_reference_role") val inputReferenceRole: String? = null,
    @SerializedName("first_frame_url") val firstFrameUrl: String? = null,
    @SerializedName("last_frame_url") val lastFrameUrl: String? = null,
    @SerializedName("reference_image_urls") val referenceImageUrls: List<String>? = null,
    @SerializedName("reference_video_url") val referenceVideoUrl: String? = null,
    @SerializedName("reference_video_urls") val referenceVideoUrls: List<String>? = null,
    @SerializedName("audio_url") val audioUrl: String? = null,
    @SerializedName("tools") val tools: List<GeekTool>? = null,
    @SerializedName("web_search") val webSearch: Boolean? = null
)

data class GeekTool(
    @SerializedName("type") val type: String
)