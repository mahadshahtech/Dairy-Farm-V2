package com.dairyfarm.app.di

import android.content.Context
import com.dairyfarm.app.BuildConfig
import com.dairyfarm.app.data.auth.AuthApi
import com.dairyfarm.app.data.auth.AuthRepository
import com.dairyfarm.app.data.auth.SecureTokenStore
import com.dairyfarm.app.data.sync.CareApi
import com.dairyfarm.app.data.sync.ReportsApi
import com.dairyfarm.app.data.sync.CattleApi
import com.dairyfarm.app.data.sync.ExpenseApi
import com.dairyfarm.app.data.sync.FarmActivityApi
import com.dairyfarm.app.data.sync.InventoryApi
import com.dairyfarm.app.data.sync.FinanceApi
import com.dairyfarm.app.data.sync.SyncApi
import com.dairyfarm.app.data.sync.DeviceIdentity
import com.dairyfarm.app.data.sync.FarmSettingsApi
import com.dairyfarm.app.data.sync.MonthClosingApi
import com.dairyfarm.app.data.sync.TeamApi
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.util.concurrent.TimeUnit
import javax.inject.Singleton
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.Authenticator
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideMoshi(): Moshi =
        Moshi.Builder().add(KotlinJsonAdapterFactory()).build()

    @Provides
    @Singleton
    fun provideTokenStore(
        @ApplicationContext context: Context,
        moshi: Moshi,
    ): SecureTokenStore = SecureTokenStore(context, moshi)

    @Provides
    @Singleton
    fun provideOkHttp(
        authRepository: dagger.Lazy<AuthRepository>,
        deviceIdentity: DeviceIdentity,
    ): OkHttpClient {
        val refreshMutex = Mutex()
        val authInterceptor = Interceptor { chain ->
            val original = chain.request()
            if (original.header("Authorization") != null ||
                original.url.encodedPath.contains("/v1/auth/")
            ) {
                val withDevice = original.newBuilder()
                    .header("X-Device-Id", deviceIdentity.deviceId)
                    .header("X-Device-Label", deviceIdentity.label)
                    .build()
                return@Interceptor chain.proceed(withDevice)
            }
            val token = authRepository.get().currentAccessToken()
            val req = original.newBuilder()
                .header("X-Device-Id", deviceIdentity.deviceId)
                .header("X-Device-Label", deviceIdentity.label)
                .apply {
                    if (token != null) header("Authorization", "Bearer $token")
                }
                .build()
            chain.proceed(req)
        }
        val authenticator = Authenticator { _, response ->
            if (responseCount(response) >= 2) return@Authenticator null
            if (response.request.url.encodedPath.contains("/v1/auth/")) return@Authenticator null
            val repo = authRepository.get()
            val refresh = repo.session.value?.refreshToken ?: return@Authenticator null
            val newAccess = runBlocking {
                refreshMutex.withLock {
                    val latest = repo.session.value
                    val failed = response.request.header("Authorization")
                    if (latest != null && failed != null && failed != "Bearer ${latest.accessToken}") {
                        return@withLock latest.accessToken
                    }
                    try {
                        val dto = repo.refreshWithToken(refresh)
                        repo.applyRefreshedSession(dto)
                        dto.accessToken
                    } catch (_: Exception) {
                        repo.clearLocalSession()
                        null
                    }
                }
            } ?: return@Authenticator null
            response.request.newBuilder().header("Authorization", "Bearer $newAccess").build()
        }
        val logging = HttpLoggingInterceptor().apply {
            level = if (BuildConfig.DEBUG) {
                HttpLoggingInterceptor.Level.BASIC
            } else {
                HttpLoggingInterceptor.Level.NONE
            }
            redactHeader("Authorization")
        }
        return OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .addInterceptor(authInterceptor)
            .authenticator(authenticator)
            .addInterceptor(logging)
            .build()
    }

    @Provides
    @Singleton
    fun provideRetrofit(okHttp: OkHttpClient, moshi: Moshi): Retrofit =
        Retrofit.Builder()
            .baseUrl(BuildConfig.API_BASE_URL)
            .client(okHttp)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()

    @Provides
    @Singleton
    fun provideAuthApi(retrofit: Retrofit): AuthApi = retrofit.create(AuthApi::class.java)

    @Provides
    @Singleton
    fun provideSyncApi(retrofit: Retrofit): SyncApi = retrofit.create(SyncApi::class.java)

    @Provides
    @Singleton
    fun provideExpenseApi(retrofit: Retrofit): ExpenseApi = retrofit.create(ExpenseApi::class.java)

    @Provides
    @Singleton
    fun provideInventoryApi(retrofit: Retrofit): InventoryApi =
        retrofit.create(InventoryApi::class.java)

    @Provides
    @Singleton
    fun provideFinanceApi(retrofit: Retrofit): FinanceApi = retrofit.create(FinanceApi::class.java)

    @Provides
    @Singleton
    fun provideCattleApi(retrofit: Retrofit): CattleApi = retrofit.create(CattleApi::class.java)

    @Provides
    @Singleton
    fun provideCareApi(retrofit: Retrofit): CareApi = retrofit.create(CareApi::class.java)

    @Provides
    @Singleton
    fun provideFarmActivityApi(retrofit: Retrofit): FarmActivityApi =
        retrofit.create(FarmActivityApi::class.java)

    @Provides
    @Singleton
    fun provideReportsApi(retrofit: Retrofit): ReportsApi = retrofit.create(ReportsApi::class.java)

    @Provides
    @Singleton
    fun provideTeamApi(retrofit: Retrofit): TeamApi = retrofit.create(TeamApi::class.java)

    @Provides
    @Singleton
    fun provideMonthClosingApi(retrofit: Retrofit): MonthClosingApi =
        retrofit.create(MonthClosingApi::class.java)

    @Provides
    @Singleton
    fun provideFarmSettingsApi(retrofit: Retrofit): FarmSettingsApi =
        retrofit.create(FarmSettingsApi::class.java)

    private fun responseCount(response: okhttp3.Response): Int {
        var result = 1
        var prior = response.priorResponse
        while (prior != null) {
            result += 1
            prior = prior.priorResponse
        }
        return result
    }
}
