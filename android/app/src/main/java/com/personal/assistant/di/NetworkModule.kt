package com.personal.assistant.di

import com.personal.assistant.BuildConfig
import com.personal.assistant.data.remote.ApiService
import com.personal.assistant.data.repository.AuthRepository
import dagger.Lazy
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.runBlocking
import okhttp3.Authenticator
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.Route
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    private val BASE_URL: String
        get() = BuildConfig.BASE_URL

    /**
     * Auth interceptor using dagger.Lazy<AuthRepository> to break the
     * Hilt dependency cycle:
     * ApiService -> AuthRepository -> Interceptor -> OkHttpClient -> ApiService
     */
    @Provides
    @Singleton
    fun provideAuthInterceptor(authRepositoryLazy: Lazy<AuthRepository>): Interceptor {
        return Interceptor { chain ->
            val token = authRepositoryLazy.get().getAccessToken()
            val isAuthEndpoint = chain.request().url.encodedPath.contains("auth/login") ||
                    chain.request().url.encodedPath.contains("auth/register") ||
                    chain.request().url.encodedPath.contains("auth/otp") ||
                    chain.request().url.encodedPath.contains("auth/google") ||
                    chain.request().url.encodedPath.contains("auth/refresh")
            val request = if (token != null && !isAuthEndpoint) {
                chain.request().newBuilder()
                    .addHeader("Authorization", "Bearer $token")
                    .build()
            } else {
                chain.request()
            }
            chain.proceed(request)
        }
    }

    /**
     * Authenticator to intercept 401 Unauthorized, automatically refresh tokens
     * via AuthRepository, and replay the original request with the new access token.
     */
    @Provides
    @Singleton
    fun provideTokenAuthenticator(authRepositoryLazy: Lazy<AuthRepository>): Authenticator {
        return object : Authenticator {
            override fun authenticate(route: Route?, response: Response): Request? {
                // Avoid infinite retry loops
                if (responseCount(response) >= 2) {
                    return null
                }

                val authRepo = authRepositoryLazy.get()
                val currentToken = authRepo.getAccessToken()
                val requestHeader = response.request.header("Authorization")
                val requestToken = requestHeader?.removePrefix("Bearer ")

                // If another request already refreshed the token, retry with that
                if (currentToken != null && currentToken != requestToken) {
                    return response.request.newBuilder()
                        .header("Authorization", "Bearer ")
                        .build()
                }

                // Synchronously refresh
                synchronized(this) {
                    val freshToken = authRepo.getAccessToken()
                    if (freshToken != null && freshToken != requestToken) {
                        return response.request.newBuilder()
                            .header("Authorization", "Bearer ")
                            .build()
                    }

                    val refreshResult = runBlocking { authRepo.refreshToken() }
                    return if (refreshResult.isSuccess) {
                        val newToken = refreshResult.getOrThrow()
                        response.request.newBuilder()
                            .header("Authorization", "Bearer ")
                            .build()
                    } else {
                        null
                    }
                }
            }

            private fun responseCount(response: Response): Int {
                var result = 1
                var prior = response.priorResponse
                while (prior != null) {
                    result++
                    prior = prior.priorResponse
                }
                return result
            }
        }
    }

    @Provides
    @Singleton
    fun provideOkHttpClient(
        authInterceptor: Interceptor,
        tokenAuthenticator: Authenticator
    ): OkHttpClient {
        val logging = HttpLoggingInterceptor().apply {
            level = HttpLoggingInterceptor.Level.BODY
        }
        return OkHttpClient.Builder()
            .addInterceptor(authInterceptor)
            .authenticator(tokenAuthenticator)
            .addInterceptor(logging)
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .build()
    }

    @Provides
    @Singleton
    fun provideApiService(okHttpClient: OkHttpClient): ApiService {
        return Retrofit.Builder()
            .baseUrl(BASE_URL)
            .client(okHttpClient)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(ApiService::class.java)
    }
}
