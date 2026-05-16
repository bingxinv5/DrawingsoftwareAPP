package com.bltcy.aiart.di

import android.content.Context
import androidx.room.Room
import com.bltcy.aiart.api.AiApi
import com.bltcy.aiart.api.GeekApi
import com.bltcy.aiart.data.ChatDao
import com.bltcy.aiart.data.HistoryDao
import com.bltcy.aiart.data.HistoryDatabase
import com.bltcy.aiart.data.SettingsRepository
import com.bltcy.aiart.data.VideoDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit
import javax.inject.Named
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideSettingsRepository(@ApplicationContext context: Context): SettingsRepository {
        return SettingsRepository(context)
    }

    @Provides
    @Singleton
    fun provideHistoryDatabase(@ApplicationContext context: Context): HistoryDatabase {
        return Room.databaseBuilder(
            context,
            HistoryDatabase::class.java,
            "history_db"
        )
            .addMigrations(HistoryDatabase.MIGRATION_1_2, HistoryDatabase.MIGRATION_2_3)
            .build()
    }

    @Provides
    fun provideHistoryDao(database: HistoryDatabase): HistoryDao {
        return database.historyDao()
    }

    @Provides
    fun provideChatDao(database: HistoryDatabase): ChatDao {
        return database.chatDao()
    }

    @Provides
    fun provideVideoDao(database: HistoryDatabase): VideoDao {
        return database.videoDao()
    }

    @Provides
    @Singleton
    @Named("api")
    fun provideHttpClient(settingsRepository: SettingsRepository): OkHttpClient {
        val logging = HttpLoggingInterceptor().apply { level = HttpLoggingInterceptor.Level.HEADERS }
        
        // This is a dynamic base URL interceptor since base URL could change.
        // But for simplicity with Retrofit, we often prefer a fixed base in Builder and dynamic via @Url,
        // OR an interceptor that changes the host.
        val dynamicHostInterceptor = Interceptor { chain ->
            val request = chain.request()
            val baseUrlConfig = runBlocking { settingsRepository.baseUrl.first() }
            
            // Ensure trailing slash
            val safeBaseUrl = if (baseUrlConfig.endsWith("/")) baseUrlConfig else "$baseUrlConfig/"
            val newHttpUrl = safeBaseUrl.toHttpUrlOrNull()
            
            if (newHttpUrl != null) {
                val newUrl = request.url.newBuilder()
                    .scheme(newHttpUrl.scheme)
                    .host(newHttpUrl.host)
                    .port(newHttpUrl.port)
                    .build()
                
                val newRequest = request.newBuilder().url(newUrl).build()
                chain.proceed(newRequest)
            } else {
                chain.proceed(request)
            }
        }

        return OkHttpClient.Builder()
            .addInterceptor(logging)
            .addInterceptor(dynamicHostInterceptor)
            .retryOnConnectionFailure(true)
            .connectTimeout(120, TimeUnit.SECONDS)
            .readTimeout(300, TimeUnit.SECONDS)
            .writeTimeout(120, TimeUnit.SECONDS)
            .build()
    }

    /**
     * 下载专用 OkHttpClient，不带动态 Host 拦截器，
     * 用于从 CDN 下载视频/图片等资源
     */
    @Provides
    @Singleton
    @Named("download")
    fun provideDownloadHttpClient(): OkHttpClient {
        return OkHttpClient.Builder()
            .connectTimeout(60, TimeUnit.SECONDS)
            .readTimeout(300, TimeUnit.SECONDS)
            .writeTimeout(120, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    @Provides
    @Singleton
    fun provideAiApi(@Named("api") client: OkHttpClient): AiApi {
        return Retrofit.Builder()
            .baseUrl("https://api.bltcy.ai/") // Will be dynamically replaced by interceptor
            .client(client)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(AiApi::class.java)
    }

    @Provides
    @Singleton
    @Named("geek")
    fun provideGeekHttpClient(settingsRepository: SettingsRepository): OkHttpClient {
        val logging = HttpLoggingInterceptor().apply { level = HttpLoggingInterceptor.Level.HEADERS }
        val dynamicHostInterceptor = Interceptor { chain ->
            val request = chain.request()
            val baseUrlConfig = runBlocking { settingsRepository.geekBaseUrl.first() }
            val safeBaseUrl = if (baseUrlConfig.endsWith("/")) baseUrlConfig else "$baseUrlConfig/"
            val newHttpUrl = safeBaseUrl.toHttpUrlOrNull()

            if (newHttpUrl != null) {
                val newUrl = request.url.newBuilder()
                    .scheme(newHttpUrl.scheme)
                    .host(newHttpUrl.host)
                    .port(newHttpUrl.port)
                    .build()
                chain.proceed(request.newBuilder().url(newUrl).build())
            } else {
                chain.proceed(request)
            }
        }

        return OkHttpClient.Builder()
            .addInterceptor(logging)
            .addInterceptor(dynamicHostInterceptor)
            .retryOnConnectionFailure(true)
            .connectTimeout(120, TimeUnit.SECONDS)
            .readTimeout(600, TimeUnit.SECONDS)
            .writeTimeout(120, TimeUnit.SECONDS)
            .build()
    }

    @Provides
    @Singleton
    fun provideGeekApi(@Named("geek") client: OkHttpClient): GeekApi {
        return Retrofit.Builder()
            .baseUrl("https://api.openai.com/")
            .client(client)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(GeekApi::class.java)
    }
}
