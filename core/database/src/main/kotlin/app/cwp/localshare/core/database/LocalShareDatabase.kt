package app.cwp.localshare.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import app.cwp.localshare.core.database.dao.AppSettingsDao
import app.cwp.localshare.core.database.dao.DeviceDao
import app.cwp.localshare.core.database.dao.TransferDao
import app.cwp.localshare.core.database.dao.TransferQueueDao
import app.cwp.localshare.core.database.dao.TrustedDeviceDao
import app.cwp.localshare.core.database.entity.AppSettingsEntity
import app.cwp.localshare.core.database.entity.DeviceEntity
import app.cwp.localshare.core.database.entity.FileTransferEntity
import app.cwp.localshare.core.database.entity.TransferEntity
import app.cwp.localshare.core.database.entity.TransferQueueEntity
import app.cwp.localshare.core.database.entity.TrustedDeviceEntity
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Database(
    entities = [
        TransferEntity::class,
        FileTransferEntity::class,
        DeviceEntity::class,
        TrustedDeviceEntity::class,
        TransferQueueEntity::class,
        AppSettingsEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class LocalShareDatabase : RoomDatabase() {
    abstract fun transferDao(): TransferDao
    abstract fun deviceDao(): DeviceDao
    abstract fun trustedDeviceDao(): TrustedDeviceDao
    abstract fun transferQueueDao(): TransferQueueDao
    abstract fun appSettingsDao(): AppSettingsDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Reserved for future schema evolution without destructive fallback.
            }
        }
    }
}

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): LocalShareDatabase =
        Room.databaseBuilder(
            context,
            LocalShareDatabase::class.java,
            "localshare.db"
        )
            .addMigrations(LocalShareDatabase.MIGRATION_1_2)
            .build()

    @Provides
    fun provideTransferDao(db: LocalShareDatabase): TransferDao = db.transferDao()

    @Provides
    fun provideDeviceDao(db: LocalShareDatabase): DeviceDao = db.deviceDao()

    @Provides
    fun provideTrustedDeviceDao(db: LocalShareDatabase): TrustedDeviceDao = db.trustedDeviceDao()

    @Provides
    fun provideTransferQueueDao(db: LocalShareDatabase): TransferQueueDao = db.transferQueueDao()

    @Provides
    fun provideAppSettingsDao(db: LocalShareDatabase): AppSettingsDao = db.appSettingsDao()
}
