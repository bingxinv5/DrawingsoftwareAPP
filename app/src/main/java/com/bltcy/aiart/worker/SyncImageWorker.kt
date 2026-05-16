package com.bltcy.aiart.worker

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.util.Log
import androidx.core.app.ActivityCompat
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.bltcy.aiart.api.AiApi
import com.bltcy.aiart.api.GeekApi
import com.bltcy.aiart.api.GeekImageGenerationRequest
import com.bltcy.aiart.data.FileUtils
import com.bltcy.aiart.data.HistoryDao
import com.bltcy.aiart.data.ImageSaver
import com.bltcy.aiart.data.SettingsRepository
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

@HiltWorker
class SyncImageWorker @AssistedInject constructor(
    @Assisted private val context: Context,
    @Assisted params: WorkerParameters,
    private val aiApi: AiApi,
    private val geekApi: GeekApi,
    private val historyDao: HistoryDao,
    private val settingsRepository: SettingsRepository,
    private val imageSaver: ImageSaver
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val taskId = inputData.getString("taskId") ?: return Result.failure()
        val prompt = inputData.getString("prompt")
        if (!prompt.isNullOrBlank()) {
            return runGeekImageTask(taskId, prompt)
        }

        val directImageUrl = inputData.getString("directImageUrl")
        
        if (directImageUrl != null) {
            // Direct download bypasses polling altogether
            try {
                val localUri = imageSaver.saveImageFromUrl(context, directImageUrl, "AI_Art_$taskId")
                if (localUri != null) {
                    historyDao.updateTaskSuccess(taskId, localUri.toString())
                } else {
                    // Fallback: If device storage fails (permissions etc), just save the web URL!
                    // Coil AsyncImage can handle http urls perfectly in the HistoryScreen.
                    historyDao.updateTaskSuccess(taskId, directImageUrl)
                }
                
                if (ActivityCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) 
                    == PackageManager.PERMISSION_GRANTED) {
                    NotificationUtils.showSuccessNotification(context, taskId, directImageUrl) 
                }
                return Result.success()

            } catch (e: Exception) {
                e.printStackTrace()
                // Total failure fallback to web url just in case
                historyDao.updateTaskSuccess(taskId, directImageUrl)
                return Result.failure()
            }
        }
        
        val apiKey = settingsRepository.apiKey.first()
        val authHeader = "Bearer $apiKey"
        
        var attempts = 0
        val maxAttempts = 60 // Poll for up to 10 minutes (10s intervals)
        
        while (attempts < maxAttempts) {
            try {
                // Return generic JsonElement to avoid crashes on unknown fields
                val responseOpt = aiApi.getTaskStatus(authHeader, taskId)
                android.util.Log.d("SyncImageWorker", "Task Status Response: $responseOpt")
                
                if (responseOpt.isJsonObject) {
                    val rootObj = responseOpt.asJsonObject
                    val status = rootObj.get("status")?.asString?.lowercase() ?: ""
                    val isSuccess = status == "success" || status == "completed"
                    val isFailed = status == "failed"
                    
                    var imageUrl: String? = null
                    
                    // Try to parse standard OpenAI wrapper
                    if (rootObj.has("data") && rootObj.get("data").isJsonObject) {
                        val innerData = rootObj.getAsJsonObject("data")
                        if (innerData.has("data") && innerData.get("data").isJsonArray) {
                            val dataArr = innerData.getAsJsonArray("data")
                            if (dataArr.size() > 0) {
                                val firstItem = dataArr[0].asJsonObject
                                imageUrl = firstItem.get("url")?.asString
                            }
                        }
                    }
                    
                    // Try to parse flat array structure inside 'data' or top level 'images'
                    if (imageUrl == null && rootObj.has("data") && rootObj.get("data").isJsonArray) {
                         val dataArr = rootObj.getAsJsonArray("data")
                         if (dataArr.size() > 0) {
                              imageUrl = dataArr[0].asJsonObject.get("url")?.asString
                         }
                    }
                    
                    if (imageUrl == null) {
                         val imagesArr = rootObj.getAsJsonArray("images")
                         if (imagesArr != null && imagesArr.size() > 0) {
                             imageUrl = imagesArr[0].asJsonObject.get("url")?.asString
                         }
                    }

                    if (isSuccess || (imageUrl != null && imageUrl.startsWith("http"))) {
                        if (imageUrl != null) {
                            // Download & Save
                            val localUri = imageSaver.saveImageFromUrl(context, imageUrl, "AI_Art_$taskId")
                            if (localUri != null) {
                                historyDao.updateTaskSuccess(taskId, localUri.toString())
                            } else {
                                historyDao.updateTaskSuccess(taskId, imageUrl)
                            }
                            
                            if (ActivityCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) 
                                == PackageManager.PERMISSION_GRANTED) {
                                NotificationUtils.showSuccessNotification(context, taskId, imageUrl)
                            }
                            return Result.success()
                        } else {
                            historyDao.updateTaskStatus(taskId, "FAILED")
                            return Result.failure()
                        }
                    } else if (isFailed || rootObj.has("error")) {
                        historyDao.updateTaskStatus(taskId, "FAILED")
                        return Result.failure()
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
            
            attempts++
            delay(10000) // 10 seconds polling interval
        }
        
        historyDao.updateTaskStatus(taskId, "FAILED")
        return Result.failure()
    }

    private suspend fun runGeekImageTask(taskId: String, prompt: String): Result {
        return try {
            val apiKey = settingsRepository.geekApiKey.first()
            if (apiKey.isBlank()) {
                historyDao.updateTaskStatus(taskId, "FAILED")
                return Result.failure()
            }

            val model = settingsRepository.geekImageModel.first()
            val isI2I = inputData.getBoolean("isI2I", false)
            val imageUris = inputData.getStringArray("imageUris")?.toList().orEmpty()
            val base64Images = if (isI2I && imageUris.isNotEmpty()) {
                imageUris.mapNotNull { uriString ->
                    FileUtils.imageUriToBase64(context, Uri.parse(uriString))
                }.ifEmpty { null }
            } else {
                null
            }

            val request = GeekImageGenerationRequest(
                model = model,
                prompt = prompt,
                count = 1,
                size = inputData.getString("imageSize")?.takeIf { it.isNotBlank() },
                responseFormat = "url",
                image = base64Images
            )

            val response = geekApi.createImageGeneration("Bearer $apiKey", request)
            Log.d("SyncImageWorker", "Geek image response: $response")

            val imagePayload = extractImagePayload(response)
            if (imagePayload.isNullOrBlank()) {
                historyDao.updateTaskStatus(taskId, "FAILED")
                return Result.failure()
            }

            val localUri = if (imagePayload.startsWith("http", ignoreCase = true)) {
                imageSaver.saveImageFromUrl(context, imagePayload, "AI_Art_$taskId")
            } else {
                imageSaver.saveImageFromBase64(context, imagePayload, "AI_Art_$taskId")
            }
            val savedValue = localUri?.toString() ?: imagePayload
            historyDao.updateTaskSuccess(taskId, savedValue)

            if (ActivityCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                == PackageManager.PERMISSION_GRANTED
            ) {
                NotificationUtils.showSuccessNotification(context, taskId, savedValue)
            }
            Result.success()
        } catch (e: Exception) {
            Log.e("SyncImageWorker", "Geek image task failed", e)
            historyDao.updateTaskStatus(taskId, "FAILED")
            Result.failure()
        }
    }

    private fun extractImagePayload(response: JsonElement): String? {
        return when {
            response.isJsonArray -> response.asJsonArray.firstOrNull()?.takeIf { it.isJsonObject }?.let {
                extractImagePayload(it.asJsonObject)
            }
            response.isJsonObject -> extractImagePayload(response.asJsonObject)
            else -> null
        }
    }

    private fun extractImagePayload(obj: JsonObject): String? {
        if (obj.get("error")?.isJsonObject == true) return null

        firstString(obj, "url", "image_url", "b64_json", "image", "output")?.let { return it }

        obj.get("data")?.let { data ->
            if (data.isJsonArray && data.asJsonArray.size() > 0) {
                data.asJsonArray.firstOrNull()?.takeIf { it.isJsonObject }?.let { item ->
                    extractImagePayload(item.asJsonObject)?.let { return it }
                }
            } else if (data.isJsonObject) {
                extractImagePayload(data.asJsonObject)?.let { return it }
            }
        }

        obj.get("images")?.takeIf { it.isJsonArray }?.asJsonArray?.firstOrNull()?.takeIf { it.isJsonObject }?.let {
            extractImagePayload(it.asJsonObject)?.let { image -> return image }
        }

        obj.get("outputs")?.takeIf { it.isJsonArray }?.asJsonArray?.firstOrNull()?.let { output ->
            if (output.isJsonPrimitive) return output.asString
            if (output.isJsonObject) extractImagePayload(output.asJsonObject)?.let { return it }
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
