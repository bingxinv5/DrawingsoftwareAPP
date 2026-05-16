package com.bltcy.aiart.data

import android.content.Context
import android.net.Uri
import androidx.work.*
import com.bltcy.aiart.worker.SyncImageWorker
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlin.coroutines.cancellation.CancellationException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AiRepository @Inject constructor(
    private val settings: SettingsRepository,
    private val historyDao: HistoryDao,
    @ApplicationContext private val context: Context
) {

    suspend fun generateImage(
        prompt: String,
        isI2I: Boolean,
        imageUris: List<Uri>,
        aspectRatio: String?,
        imageSize: String
    ): Result<String> = withContext(Dispatchers.IO) {
        val maxRetries = 3
        var lastException: Exception? = null

        for (attempt in 1..maxRetries) {
            try {
                val taskId = "geek_image_${UUID.randomUUID()}"
                val model = settings.geekImageModel.first()

                historyDao.insertTask(
                    HistoryEntity(
                        taskId = taskId,
                        prompt = prompt,
                        model = model,
                        status = "PENDING"
                    )
                )

                startSyncWorker(
                    taskId = taskId,
                    prompt = prompt,
                    isI2I = isI2I,
                    imageUris = imageUris,
                    aspectRatio = aspectRatio,
                    imageSize = imageSize
                )

                return@withContext Result.success(taskId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: java.net.SocketException) {
                lastException = e
                android.util.Log.w("AiRepository", "连接中断，第${attempt}次重试", e)
                if (attempt < maxRetries) delay(1500L * attempt)
            } catch (e: java.io.IOException) {
                lastException = e
                android.util.Log.w("AiRepository", "网络异常，第${attempt}次重试", e)
                if (attempt < maxRetries) delay(1500L * attempt)
            } catch (e: Exception) {
                return@withContext Result.failure(e)
            }
        }
        Result.failure(lastException ?: Exception("生成失败"))
    }

    fun startSyncWorker(
        taskId: String,
        prompt: String,
        isI2I: Boolean,
        imageUris: List<Uri>,
        aspectRatio: String?,
        imageSize: String
    ) {
        val inputDataBuilder = Data.Builder()
            .putString("taskId", taskId)
            .putString("prompt", prompt)
            .putBoolean("isI2I", isI2I)
            .putStringArray("imageUris", imageUris.map { it.toString() }.toTypedArray())
            .putString("imageSize", imageSize)

        if (!aspectRatio.isNullOrBlank()) {
            inputDataBuilder.putString("aspectRatio", aspectRatio)
        }

        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val workRequest = OneTimeWorkRequestBuilder<SyncImageWorker>()
            .setInputData(inputDataBuilder.build())
            .setConstraints(constraints)
            .build()

        WorkManager.getInstance(context).enqueueUniqueWork(
            "Sync_$taskId",
            ExistingWorkPolicy.REPLACE,
            workRequest
        )
    }
}
