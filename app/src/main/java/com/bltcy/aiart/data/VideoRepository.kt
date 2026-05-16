package com.bltcy.aiart.data

import android.content.Context
import android.net.Uri
import androidx.work.*
import com.bltcy.aiart.api.GeekApi
import com.bltcy.aiart.api.GeekVideoGenerateRequest
import com.bltcy.aiart.worker.SyncVideoWorker
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class VideoRepository @Inject constructor(
    private val geekApi: GeekApi,
    private val settings: SettingsRepository,
    private val videoDao: VideoDao,
    @ApplicationContext private val context: Context
) {

    /**
     * 提交视频生成请求 (统一格式接口 v2)
     * @param prompt 文本提示词
     * @param duration 视频时长(秒)
     * @param size 分辨率尺寸 如 "1280x720", "1920x1080"
     * @param aspectRatio 宽高比 如 "16:9", "9:16", "1:1"
     * @param firstFrameUri 首帧图片 (可选, 单张)
     * @param lastFrameUri 尾帧图片 (可选, 单张)
     * @param referenceImageUris 参考图片 (可选, 最多8张)
     * @return taskId
     */
    suspend fun generateVideo(
        prompt: String,
        duration: Int,
        size: String,
        aspectRatio: String? = null,
        firstFrameUri: Uri? = null,
        lastFrameUri: Uri? = null,
        referenceImageUris: List<Uri> = emptyList()
    ): Result<String> = withContext(Dispatchers.IO) {
        val maxRetries = 3
        var lastException: Exception? = null

        for (attempt in 1..maxRetries) {
            try {
                return@withContext doGenerateVideo(prompt, duration, size, aspectRatio, firstFrameUri, lastFrameUri, referenceImageUris)
            } catch (e: java.net.SocketException) {
                lastException = e
                android.util.Log.w("VideoRepository", "连接中断，第${attempt}次重试", e)
                if (attempt < maxRetries) delay(1500L * attempt)
            } catch (e: java.io.IOException) {
                lastException = e
                android.util.Log.w("VideoRepository", "网络异常，第${attempt}次重试", e)
                if (attempt < maxRetries) delay(1500L * attempt)
            } catch (e: Exception) {
                return@withContext Result.failure(e)
            }
        }
        Result.failure(lastException ?: Exception("视频生成失败"))
    }

    private suspend fun doGenerateVideo(
        prompt: String,
        duration: Int,
        size: String,
        aspectRatio: String?,
        firstFrameUri: Uri?,
        lastFrameUri: Uri?,
        referenceImageUris: List<Uri>
    ): Result<String> {
        try {
            val apiKey = settings.geekApiKey.first()
            val videoModel = settings.geekVideoModel.first()
            val authHeader = "Bearer $apiKey"

            // 将首帧、尾帧、参考图编码后合并到 images 数组
            val allImages = mutableListOf<String>()

            // 首帧图片 → images[0]
            if (firstFrameUri != null) {
                FileUtils.imageUriToBase64(context, firstFrameUri)?.let { allImages.add(it) }
            }
            // 尾帧图片 → images[1]
            if (lastFrameUri != null) {
                FileUtils.imageUriToBase64(context, lastFrameUri)?.let { allImages.add(it) }
            }
            // 参考图片 (多张)
            for (refUri in referenceImageUris) {
                FileUtils.imageUriToBase64(context, refUri)?.let { allImages.add(it) }
            }

            val base64Images: List<String>? = allImages.takeIf { it.isNotEmpty() }

            val mode = if (!base64Images.isNullOrEmpty()) "image2video" else "text2video"

            val request = GeekVideoGenerateRequest(
                model = videoModel,
                prompt = prompt,
                duration = duration,
                seconds = duration,
                size = size,
                ratio = aspectRatio,
                resolution = resolveGeekResolution(size),
                watermark = false,
                firstFrameUrl = base64Images?.getOrNull(0),
                lastFrameUrl = base64Images?.getOrNull(1),
                referenceImageUrls = base64Images?.drop(2)?.takeIf { it.isNotEmpty() }
            )

            val response = geekApi.createVideo(authHeader, request)
            android.util.Log.d("VideoRepository_API", "Raw JSON Response: $response")

            var generatedTaskId: String? = null
            var directVideoUrl: String? = null

            if (response.isJsonObject) {
                val obj = response.asJsonObject

                // 检查错误
                val isError = obj.get("error")?.isJsonObject == true
                if (isError) {
                    val errorMsg = obj.getAsJsonObject("error").get("message")?.asString ?: "Unknown Error"
                    return Result.failure(Exception("API 响应错误: $errorMsg"))
                }

                generatedTaskId = obj.get("id")?.asString
                    ?: obj.get("task_id")?.asString

                // 尝试从 data 字段解析
                val dataObj = obj.get("data")
                if (generatedTaskId == null && dataObj != null) {
                    if (dataObj.isJsonObject) {
                        generatedTaskId = dataObj.asJsonObject.get("task_id")?.asString
                        // 检查是否有直接视频 URL
                        directVideoUrl = dataObj.asJsonObject.get("url")?.asString
                            ?: dataObj.asJsonObject.get("video_url")?.asString
                    } else if (dataObj.isJsonArray) {
                        val array = dataObj.asJsonArray
                        if (array.size() > 0) {
                            val firstItem = array[0].asJsonObject
                            directVideoUrl = firstItem.get("url")?.asString
                            if (generatedTaskId == null) generatedTaskId = firstItem.get("task_id")?.asString
                        }
                    }
                }

                // 检查顶级有无直接 video url
                if (directVideoUrl == null) {
                    directVideoUrl = obj.get("video_url")?.asString
                        ?: obj.get("url")?.asString
                }
            } else if (response.isJsonArray) {
                val array = response.asJsonArray
                if (array.size() > 0) {
                    val obj = array[0].asJsonObject
                    directVideoUrl = obj.get("url")?.asString ?: obj.get("video_url")?.asString
                }
            }

            if (generatedTaskId == null && directVideoUrl == null) {
                return Result.failure(Exception("接口报错或未返回有效载荷。\n原始返回: $response"))
            }

            if (generatedTaskId == null) {
                generatedTaskId = "local_video_${System.currentTimeMillis()}"
            }
            val finalTaskId = generatedTaskId

            // 插入 PENDING 记录
            val entity = VideoHistoryEntity(
                taskId = finalTaskId,
                prompt = prompt,
                model = videoModel,
                mode = mode,
                duration = duration,
                resolution = size,
                status = "PENDING"
            )
            videoDao.insertVideo(entity)

            // 启动后台 Worker
            startSyncVideoWorker(finalTaskId, directVideoUrl)
            return Result.success(finalTaskId)
        } catch (e: java.net.SocketException) {
            throw e
        } catch (e: java.io.IOException) {
            throw e
        } catch (e: Exception) {
            e.printStackTrace()
            return Result.failure(e)
        }
    }

    private fun startSyncVideoWorker(taskId: String, directVideoUrl: String? = null) {
        val inputDataBuilder = Data.Builder().putString("taskId", taskId)

        if (directVideoUrl != null) {
            inputDataBuilder.putString("directVideoUrl", directVideoUrl)
        }

        val inputData = inputDataBuilder.build()
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val workRequest = OneTimeWorkRequestBuilder<SyncVideoWorker>()
            .setInputData(inputData)
            .setConstraints(constraints)
            .build()

        WorkManager.getInstance(context).enqueueUniqueWork(
            "VideoSync_$taskId",
            ExistingWorkPolicy.REPLACE,
            workRequest
        )
    }

    private fun resolveGeekResolution(size: String): String {
        return if (size.contains("480")) "480p" else "720p"
    }
}
