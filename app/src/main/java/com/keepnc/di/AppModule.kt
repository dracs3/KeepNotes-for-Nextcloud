package com.keepnc.di

import android.content.Context
import androidx.work.WorkManager
import com.google.gson.Gson
import com.keepnc.BuildConfig
import com.keepnc.data.auth.TokenStorage
import com.keepnc.data.local.AppDatabase
import com.keepnc.data.local.NoteDao
import com.keepnc.data.remote.AuthInterceptor
import com.keepnc.data.remote.NotesApi
import com.keepnc.data.settings.SettingsStorage
import com.keepnc.data.tls.AndroidKeyChainSource
import com.keepnc.data.tls.ClientCertDiagnostics
import com.keepnc.data.tls.ClientCertKeyManager
import com.keepnc.data.tls.ClientCertManager
import com.keepnc.data.tls.ClientCertTls
import com.keepnc.data.tls.KeyChainSource
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit
import javax.inject.Named
import javax.inject.Singleton

/**
 * Main Hilt dependency injection module.
 *
 * BEGINNER NOTE: @InstallIn(SingletonComponent::class) means these bindings
 * live as long as the Application does — they are created once and shared everywhere.
 *
 * IMPORTANT — Dynamic base URL:
 * Retrofit requires a base URL at construction time, while the Nextcloud server URL
 * is only known after Login Flow v2 succeeds (or changes on account switch).
 * We initialize Retrofit with the stored URL (or a placeholder URL when logged out)
 * and rely on [AuthInterceptor] to dynamically rewrite the scheme, host, port, and
 * base path on every request using the latest credentials from [TokenStorage].
 */
@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideGson(): Gson = Gson()

    /**
     * One connection pool shared by both OkHttp clients, so a single
     * [ConnectionPool.evictAll] drops every connection after the client certificate changed.
     */
    @Provides
    @Singleton
    fun provideConnectionPool(): ConnectionPool = ConnectionPool()

    @Provides
    @Singleton
    fun provideKeyChainSource(source: AndroidKeyChainSource): KeyChainSource = source

    @Provides
    fun provideClientCertDiagnostics(manager: ClientCertManager): ClientCertDiagnostics = manager

    /**
     * TLS configuration shared by both OkHttp clients: platform trust manager (honours
     * network_security_config.xml, i.e. system + user-installed CAs) plus the optional
     * client certificate selected by the user (mTLS).
     */
    @Provides
    @Singleton
    fun provideClientCertTls(
        settingsStorage: SettingsStorage,
        keyChainSource: KeyChainSource
    ): ClientCertTls = ClientCertTls(
        ClientCertKeyManager(
            aliasProvider = { settingsStorage.getClientCertAlias() },
            keyChain = keyChainSource
        )
    )

    /**
     * Unauthenticated OkHttpClient — used by LoginFlowService, which runs before credentials exist.
     * Still presents the client certificate: mTLS-protected servers reject Login Flow v2 without it.
     */
    @Provides
    @Singleton
    @Named("unauthenticated")
    fun provideUnauthenticatedOkHttpClient(
        clientCertTls: ClientCertTls,
        connectionPool: ConnectionPool
    ): OkHttpClient =
        OkHttpClient.Builder()
            .connectionPool(connectionPool)
            .sslSocketFactory(clientCertTls.socketFactory, clientCertTls.trustManager)
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .addInterceptor(
                HttpLoggingInterceptor().apply {
                    level = if (BuildConfig.DEBUG) {
                        HttpLoggingInterceptor.Level.BASIC
                    } else {
                        HttpLoggingInterceptor.Level.NONE
                    }
                }
            )
            .build()

    /**
     * Authenticated OkHttpClient — used by Retrofit to call Notes API.
     * Uses the same TLS configuration (trust + client certificate) as the unauthenticated client.
     */
    @Provides
    @Singleton
    fun provideOkHttpClient(
        authInterceptor: AuthInterceptor,
        clientCertTls: ClientCertTls,
        connectionPool: ConnectionPool
    ): OkHttpClient =
        OkHttpClient.Builder()
            .connectionPool(connectionPool)
            .sslSocketFactory(clientCertTls.socketFactory, clientCertTls.trustManager)
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .addInterceptor(authInterceptor)
            .addInterceptor(
                HttpLoggingInterceptor().apply {
                    level = if (BuildConfig.DEBUG) {
                        HttpLoggingInterceptor.Level.BODY
                    } else {
                        HttpLoggingInterceptor.Level.NONE
                    }
                    redactHeader("Authorization")
                }
            )
            .build()

    @Provides
    @Singleton
    fun provideRetrofit(
        okHttpClient: OkHttpClient,
        gson: Gson,
        tokenStorage: TokenStorage
    ): Retrofit {
        // Build the Notes API base URL from stored server URL, or use a placeholder.
        // AuthInterceptor rewrites outbound requests dynamically using TokenStorage.
        val baseUrl = tokenStorage.getServerUrl()
            ?.let { com.keepnc.data.remote.ServerUrlUtils.normalizeServerUrl(it) }
            ?.let { "$it/index.php/apps/notes/api/v1/" }
            ?: "https://placeholder.invalid/index.php/apps/notes/api/v1/"

        return Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(okHttpClient)
            .addConverterFactory(GsonConverterFactory.create(gson))
            .build()
    }

    @Provides
    @Singleton
    fun provideNotesApi(retrofit: Retrofit): NotesApi =
        retrofit.create(NotesApi::class.java)

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): AppDatabase =
        androidx.room.Room.databaseBuilder(
            context,
            AppDatabase::class.java,
            AppDatabase.DATABASE_NAME
        ).build()

    @Provides
    @Singleton
    fun provideNoteDao(database: AppDatabase): NoteDao = database.noteDao()

    /**
     * Provide WorkManager so Hilt can inject it.
     *
     * We use WorkManager.getInstance() rather than letting Hilt construct it,
     * because WorkManager is already initialised by [KeepNcApp] via
     * [Configuration.Provider] with our custom HiltWorkerFactory.
     * Creating a second instance would break SyncWorker injection.
     */
    @Provides
    @Singleton
    fun provideWorkManager(@ApplicationContext context: Context): WorkManager =
        WorkManager.getInstance(context)
}
