package com.stashoptimizer.data.di

import android.content.Context
import androidx.room.Room
import androidx.work.WorkManager
import com.stashoptimizer.data.db.MIGRATION_1_2
import com.stashoptimizer.data.db.StashDatabase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import java.util.concurrent.TimeUnit
import javax.inject.Named
import javax.inject.Qualifier
import javax.inject.Singleton

/** A scope that lives as long as the app process, for shared flows and fire-and-forget saves. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ApplicationScope

@Module
@InstallIn(SingletonComponent::class)
object DataModule {
    @Provides @Singleton @ApplicationScope
    fun appScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Provides @Singleton
    fun database(@ApplicationContext context: Context): StashDatabase =
        Room.databaseBuilder(context, StashDatabase::class.java, StashDatabase.NAME).addMigrations(MIGRATION_1_2).build()

    /** No logging interceptor on purpose: requests carry the ARC Tracker keys and the MetaForge key. */
    @Provides @Singleton @Named("plain")
    fun okHttp(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    @Provides @Singleton
    fun retrofit(@Named("plain") client: OkHttpClient): Retrofit = Retrofit.Builder()
        .baseUrl("https://arctracker.io/")
        .client(client)
        .build()

    @Provides
    fun workManager(@ApplicationContext context: Context): WorkManager = WorkManager.getInstance(context)
}
