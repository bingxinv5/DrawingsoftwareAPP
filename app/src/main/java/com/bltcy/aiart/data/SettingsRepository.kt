package com.bltcy.aiart.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

val Context.dataStore by preferencesDataStore(name = "settings")

@Singleton
class SettingsRepository @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val BASE_URL_KEY = stringPreferencesKey("base_url")
    private val API_KEY = stringPreferencesKey("api_key")
    private val MODEL = stringPreferencesKey("model")
    private val CHAT_MODEL = stringPreferencesKey("chat_model")
    private val CHAT_SYSTEM_PROMPT = stringPreferencesKey("chat_system_prompt")
    private val VIDEO_MODEL = stringPreferencesKey("video_model")
    private val CHAT_IMAGE_MODEL = stringPreferencesKey("chat_image_model")
    private val GEEK_BASE_URL_KEY = stringPreferencesKey("geek_base_url")
    private val GEEK_API_KEY = stringPreferencesKey("geek_api_key")
    private val GEEK_IMAGE_MODEL = stringPreferencesKey("geek_image_model")
    private val GEEK_CHAT_MODEL = stringPreferencesKey("geek_chat_model")
    private val GEEK_CHAT_IMAGE_MODEL = stringPreferencesKey("geek_chat_image_model")
    private val GEEK_VIDEO_MODEL = stringPreferencesKey("geek_video_model")

    val baseUrl: Flow<String> = context.dataStore.data.map { it[BASE_URL_KEY] ?: "https://api.bltcy.ai/" }
    val apiKey: Flow<String> = context.dataStore.data.map { it[API_KEY] ?: "" }
    val model: Flow<String> = context.dataStore.data.map { it[MODEL] ?: "nano-banana-2-4k" }
    val chatModel: Flow<String> = context.dataStore.data.map { it[CHAT_MODEL] ?: "gemini-3.1-pro-preview" }
    val chatSystemPrompt: Flow<String> = context.dataStore.data.map { it[CHAT_SYSTEM_PROMPT] ?: "你是一个有用的AI助手。" }
    val videoModel: Flow<String> = context.dataStore.data.map { it[VIDEO_MODEL] ?: "veo3.1" }
    val chatImageModel: Flow<String> = context.dataStore.data.map { it[CHAT_IMAGE_MODEL] ?: "nano-banana-2-4k" }
    val geekBaseUrl: Flow<String> = context.dataStore.data.map { it[GEEK_BASE_URL_KEY] ?: "https://api.openai.com/" }
    val geekApiKey: Flow<String> = context.dataStore.data.map { it[GEEK_API_KEY] ?: "" }
    val geekImageModel: Flow<String> = context.dataStore.data.map { it[GEEK_IMAGE_MODEL] ?: "gpt-image-2-pro" }
    val geekChatModel: Flow<String> = context.dataStore.data.map { it[GEEK_CHAT_MODEL] ?: "gpt-4o" }
    val geekChatImageModel: Flow<String> = context.dataStore.data.map { it[GEEK_CHAT_IMAGE_MODEL] ?: "gpt-image-2" }
    val geekVideoModel: Flow<String> = context.dataStore.data.map { it[GEEK_VIDEO_MODEL] ?: "doubao-seedance-2-0-260128" }

    suspend fun saveSettings(baseUrl: String, apiKey: String, model: String) {
        context.dataStore.edit { prefs ->
            prefs[BASE_URL_KEY] = baseUrl
            prefs[API_KEY] = apiKey
            prefs[MODEL] = model
        }
    }

    suspend fun saveChatModel(chatModel: String) {
        context.dataStore.edit { prefs ->
            prefs[CHAT_MODEL] = chatModel
        }
    }

    suspend fun saveChatSystemPrompt(prompt: String) {
        context.dataStore.edit { prefs ->
            prefs[CHAT_SYSTEM_PROMPT] = prompt
        }
    }

    suspend fun saveVideoModel(videoModel: String) {
        context.dataStore.edit { prefs ->
            prefs[VIDEO_MODEL] = videoModel
        }
    }

    suspend fun saveChatImageModel(chatImageModel: String) {
        context.dataStore.edit { prefs ->
            prefs[CHAT_IMAGE_MODEL] = chatImageModel
        }
    }

    suspend fun saveGeekSettings(
        baseUrl: String,
        apiKey: String,
        imageModel: String,
        chatModel: String,
        chatImageModel: String,
        videoModel: String
    ) {
        context.dataStore.edit { prefs ->
            prefs[GEEK_BASE_URL_KEY] = baseUrl
            prefs[GEEK_API_KEY] = apiKey
            prefs[GEEK_IMAGE_MODEL] = imageModel
            prefs[GEEK_CHAT_MODEL] = chatModel
            prefs[GEEK_CHAT_IMAGE_MODEL] = chatImageModel
            prefs[GEEK_VIDEO_MODEL] = videoModel
        }
    }
}
