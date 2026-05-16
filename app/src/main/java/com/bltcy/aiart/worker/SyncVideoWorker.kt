package com.bltcy.aiart.worker

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.app.ActivityCompat
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.bltcy.aiart.api.AiApi
import com.bltcy.aiart.api.GeekApi
import com.bltcy.aiart.data.SettingsRepository
import com.bltcy.aiart.data.VideoDao
import com.bltcy.aiart.data.VideoSaver
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

@HiltWorker
class SyncVideoWorker @AssistedInject constructor(
    @Assisted private val context: Context,
    @Assisted params: WorkerParameters,
    private val aiApi: AiApi,
    private val geekApi: GeekApi,
    private val videoDao: VideoDao,
    private val settingsRepository: SettingsRepository,
    private val videoSaver: VideoSaver
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val taskId = inputData.getString("taskId") ?: return Result.failure()
        val directVideoUrl = inputData.getString("directVideoUrl")

        // 直接下载模式（有直接 URL）
        if (directVideoUrl != null) {
            return handleDirectDownload(taskId, directVideoUrl)
        }

        // 轮询模式
        val apiKey = settingsRepository.geekApiKey.first()
        val authHeader = "Bearer $apiKey"

        var attempts = 0
        val maxAttempts = 120 // 15s × 120 = 30分钟超时

        while (attempts < maxAttempts) {
            try {
                val responseOpt = geekApi.getVideo(authHeader, taskId)
                android.util.Log.d("SyncVideoWorker", "Task Status Response: $responseOpt")

                if (responseOpt.isJsonObject) {
                    val rootObj = responseOpt.asJsonObject

                    // 统一格式接口状态: NOT_START, SUBMITTED, QUEUED, IN_PROGRESS, SUCCESS, FAILURE
                    val status = rootObj.get("status")?.asString?.uppercase() ?: ""
                    val isSuccess = status == "SUCCESS" || status == "COMPLETED"
                    val isFailed = status == "FAILURE" || status == "FAILED" || status == "CANCELLED"

                    var videoUrl: String? = null
                    var coverUrl: String? = null

                    // 统一格式接口: 视频URL在 data.output 或 data.outputs
                    if (rootObj.has("data") && rootObj.get("data").isJsonObject) {
                        val dataObj = rootObj.getAsJsonObject("data")
                        // 优先 output (单个)
                        videoUrl = dataObj.get("output")?.let {
                            if (it.isJsonPrimitive) it.asString else null
                        }
                        // outputs 数组 (多个)
                        if (videoUrl == null && dataObj.has("outputs") && dataObj.get("outputs").isJsonArray) {
                            val outputs = dataObj.getAsJsonArray("outputs")
                            if (outputs.size() > 0) {
                                val firstOutput = outputs[0]
                                videoUrl = if (firstOutput.isJsonPrimitive) firstOutput.asString
                                else if (firstOutput.isJsonObject) firstOutput.asJsonObject.get("url")?.asString
                                else null
                            }
                        }
                        // 兼容: data.url / data.video_url
                        if (videoUrl == null) {
                            videoUrl = dataObj.get("url")?.asString
                                ?: dataObj.get("video_url")?.asString
                        }
                        coverUrl = dataObj.get("cover_url")?.asString
                            ?: dataObj.get("cover_image_url")?.asString
                    }

                    // 兼容其他格式: video 对象
                    if (videoUrl == null && rootObj.has("video") && rootObj.get("video").isJsonObject) {
                        val videoObj = rootObj.getAsJsonObject("video")
                        videoUrl = videoObj.get("url")?.asString
                            ?: videoObj.get("download_url")?.asString
                        coverUrl = videoObj.get("cover_url")?.asString ?: coverUrl
                    }

                    // 顶级直接 URL
                    if (videoUrl == null) {
                        videoUrl = rootObj.get("video_url")?.asString
                            ?: rootObj.get("url")?.asString
                    }

                    // 检查错误信息
                    val failReason = rootObj.get("fail_reason")?.asString

                    if (isSuccess || (videoUrl != null && videoUrl.startsWith("http"))) {
                        if (videoUrl != null) {
                            return downloadAndSave(taskId, videoUrl, coverUrl)
                        } else {
                            videoDao.updateVideoStatus(taskId, "FAILED")
                            return Result.failure()
                        }
                    } else if (isFailed) {
                        android.util.Log.e("SyncVideoWorker", "Task failed: $failReason")
                        videoDao.updateVideoStatus(taskId, "FAILED")
                        return Result.failure()
                    } else if (rootObj.has("error") && rootObj.get("error").isJsonObject) {
                        val errorMsg = rootObj.getAsJsonObject("error").get("message")?.asString
                        android.util.Log.e("SyncVideoWorker", "API error: $errorMsg")
                        videoDao.updateVideoStatus(taskId, "FAILED")
                        return Result.failure()
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }

            attempts++
            delay(15000) // 15秒轮询间隔
        }

        videoDao.updateVideoStatus(taskId, "FAILED")
        return Result.failure()
    }

    private suspend fun handleDirectDownload(taskId: String, directVideoUrl: String): Result {
        return try {
            val localUri = videoSaver.saveVideoFromUrl(context, directVideoUrl, "AI_Video_$taskId")
            if (localUri != null) {
                videoDao.updateVideoSuccess(taskId, localUri.toString())
            } else {
                // 回退: 保存远程 URL
                videoDao.updateVideoSuccess(taskId, directVideoUrl)
            }

            sendNotification(taskId)
            Result.success()
        } catch (e: Exception) {
            e.printStackTrace()
            videoDao.updateVideoSuccess(taskId, directVideoUrl)
            Result.failure()
        }
    }

    private suspend fun downloadAndSave(taskId: String, videoUrl: String, coverUrl: String?): Result {
        return try {
            // 下载视频
            val localUri = videoSaver.saveVideoFromUrl(context, videoUrl, "AI_Video_$taskId")
            val videoLocalPath = localUri?.toString() ?: videoUrl

            // 下载封面图(如果有)
            var coverLocalPath: String? = null
            if (!coverUrl.isNullOrEmpty()) {
                val coverUri = videoSaver.saveCoverFromUrl(context, coverUrl, "AI_Video_Cover_$taskId")
                coverLocalPath = coverUri?.toString()
            }

            videoDao.updateVideoSuccess(taskId, videoLocalPath, coverLocalPath)
            sendNotification(taskId)
            Result.success()
        } catch (e: Exception) {
            e.printStackTrace()
            videoDao.updateVideoStatus(taskId, "FAILED")
            Result.failure()
        }
    }

    private fun sendNotification(taskId: String) {
        if (ActivityCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            == PackageManager.PERMISSION_GRANTED
        ) {
            NotificationUtils.showVideoNotification(context, taskId)
        }
    }
}
