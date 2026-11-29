package app.mymenu.di

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import app.mymenu.data.db.AppDatabase
import app.mymenu.data.db.LogDao
import app.mymenu.data.db.ProductDao
import app.mymenu.data.db.BodyDao
import app.mymenu.data.db.BackupDao
import app.mymenu.data.products.OffClient
import app.mymenu.data.products.ProductSourceClient
import app.mymenu.data.products.VkusVillClient
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun database(@ApplicationContext context: Context): AppDatabase =
        Room.databaseBuilder(context, AppDatabase::class.java, "mymenu.db")
            .addCallback(object : RoomDatabase.Callback() {
                override fun onCreate(db: SupportSQLiteDatabase) = AppDatabase.insertDefaultProfile(db)
            })
            .build()

    @Provides fun productDao(db: AppDatabase): ProductDao = db.productDao()
    @Provides fun logDao(db: AppDatabase): LogDao = db.logDao()
    @Provides fun bodyDao(db: AppDatabase): BodyDao = db.bodyDao()
    @Provides fun backupDao(db: AppDatabase): BackupDao = db.backupDao()

    @Provides
    @Singleton
    fun json(): Json = Json { ignoreUnknownKeys = true; explicitNulls = false }

    @Provides
    @Singleton
    fun okHttp(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        // Vision calls on large photos can take a while.
        .readTimeout(120, TimeUnit.SECONDS)
        .build()

    /** Lookup order after the local cache: VkusVill first (accurate for its own products), then OFF. */
    @Provides
    fun productSources(vkusVill: VkusVillClient, off: OffClient): List<@JvmSuppressWildcards ProductSourceClient> =
        listOf(vkusVill, off)
}
